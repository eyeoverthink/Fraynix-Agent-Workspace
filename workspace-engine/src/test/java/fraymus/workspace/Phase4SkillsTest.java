package fraymus.workspace;

import fraymus.factory.models.AgentChatProtocol;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.*;

public class Phase4SkillsTest {

    @Test
    public void starterSkillsSeedAndDeclarativeWorkflowInterpolatesStepOutputs() throws Exception {
        Path project = Files.createTempDirectory("fraynix-phase4-wf-");
        var policy = new AgencyPermissionPolicy(project);
        var bus = new EventStreamBus();
        var registry = new ToolRegistryV2(policy, bus);
        WorkspaceFsTools.registerAll(registry, policy);
        var rag = new LocalRagStore(project, policy, null);
        rag.registerTools(registry);
        var skills = new SkillRegistryV2(project, registry, bus);

        // Starter skills seeded automatically (codebase-audit, workspace-snapshot, previs-film-director, game-vertical-slice, nomad-media-producer)
        JSONObject listed = skills.list("");
        assertEquals(5, listed.getInt("count"));

        // Save a custom 2-step workflow: read input.file -> write summary referencing {{steps.r1.result.sha256}}
        Files.writeString(policy.primaryRoot().resolve("data.txt"), "hello skills v2\n");
        JSONObject saved = skills.save(new JSONObject()
            .put("name", "Hash Copy Workflow")
            .put("kind", "workflow")
            .put("description", "Reads a file and writes its SHA-256 to hash.txt")
            .put("instructions", "2-step workflow test")
            .put("steps", new JSONArray()
                .put(new JSONObject().put("id", "r1").put("tool", "fs.read").put("args", new JSONObject().put("path", "{{input.file}}")))
                .put(new JSONObject().put("id", "w1").put("tool", "fs.write").put("args", new JSONObject()
                    .put("path", "hash.txt")
                    .put("content", "SHA={{steps.r1.result.sha256}}")))));
        assertEquals("hash-copy-workflow", saved.getString("slug"));
        assertEquals("draft", saved.getString("status"));
        assertTrue(Files.isRegularFile(project.resolve("runtime-v2/skills/hash-copy-workflow/SKILL.md")));

        // Under default writeMode=approve, step w1 pauses cleanly with approval_required
        JSONObject paused = skills.runWorkflow("hash-copy-workflow", new JSONObject().put("file", "data.txt"));
        assertEquals("approval_required", paused.getString("status"));
        assertEquals("w1", paused.getString("stoppedAtStep"));

        // Under writeMode=auto, workflow completes and writes exact interpolated SHA-256
        policy.update(new JSONObject().put("writeMode", "auto"));
        JSONObject completed = skills.runWorkflow("hash-copy-workflow", new JSONObject().put("file", "data.txt"));
        assertEquals("completed", completed.getString("status"));
        String written = Files.readString(policy.primaryRoot().resolve("hash.txt"));
        assertTrue("Expected interpolated 64-hex SHA-256, got: " + written, written.matches("SHA=[a-f0-9]{64}"));

        // Digest-bound promotion rejects wrong SHA and promotes on exact SHA
        assertThrows(SecurityException.class, () -> skills.promote("hash-copy-workflow", "deadbeef"));
        JSONObject promoted = skills.promote("hash-copy-workflow", saved.getString("sha256"));
        assertTrue(promoted.getBoolean("promoted"));
        assertEquals("promoted", promoted.getString("status"));
        assertEquals(2, promoted.getInt("version"));

        bus.close();
    }

    @Test
    public void agentCanDraftSkillAndRunPlaybookWithInjectedSkillMd() throws Exception {
        Path project = Files.createTempDirectory("fraynix-phase4-agent-");
        var policy = new AgencyPermissionPolicy(project);
        policy.update(new JSONObject().put("writeMode", "auto"));
        var registry = new ToolRegistryV2(policy, null);
        WorkspaceFsTools.registerAll(registry, policy);
        var skills = new SkillRegistryV2(project, registry, null);

        // Agent drafts a playbook via skills.v2.draft
        JSONObject drafted = registry.execute("skills.v2.draft", new JSONObject()
            .put("name", "Security Checklist")
            .put("kind", "playbook")
            .put("description", "Audit local workspace for leaked secrets.")
            .put("tools", new JSONArray(List.of("fs.search", "fs.read")))
            .put("instructions", "1. Search for API_KEY.\n2. Report findings."), false, "");
        assertEquals("ok", drafted.getString("status"));
        assertEquals("draft", drafted.getJSONObject("result").getString("status"));
        assertEquals("agent", drafted.getJSONObject("result").getString("authoredBy"));

        // Launch AgentRuntimeV2 with skillSlug="security-checklist" and verify SKILL.md injection
        AtomicReference<String> capturedSystem = new AtomicReference<>("");
        AgentRuntimeV2.ModelInvoker mockModel = (model, messages, tools, override, control, stream) -> {
            capturedSystem.set(messages.get(0).content());
            return new AgentChatProtocol.AgentChatReply("Audit complete.", "", List.of(), Map.of());
        };
        try (var runtime = new AgentRuntimeV2(project, registry, policy, null, mockModel, JSONObject::new)) {
            runtime.attachSkills(skills);
            JSONObject started = runtime.start(new JSONObject()
                .put("model", "mock-local:8b")
                .put("skillSlug", "security-checklist")
                .put("goal", "Run security checklist"));
            String sid = started.getString("sessionId");
            long deadline = System.currentTimeMillis() + 5000;
            while (System.currentTimeMillis() < deadline) {
                if ("completed".equals(runtime.read(sid).getString("status"))) break;
                Thread.sleep(20);
            }
            assertEquals("completed", runtime.read(sid).getString("status"));
            assertTrue(capturedSystem.get().contains("ACTIVE SKILL PLAYBOOK"));
            assertTrue(capturedSystem.get().contains("Search for API_KEY"));
        }
    }
}
