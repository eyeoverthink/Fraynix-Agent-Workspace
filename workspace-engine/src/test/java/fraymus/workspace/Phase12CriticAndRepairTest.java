package fraymus.workspace;

import fraymus.factory.models.AgentChatProtocol;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;

public class Phase12CriticAndRepairTest {

    @Test
    public void schemaRepairCoerces8BModelPrimitivesAndStripsExtraKeys() {
        JSONObject schema = new JSONObject("""
            {"type":"object","properties":{"query":{"type":"string"},"regex":{"type":"boolean"},"limit":{"type":"integer"}},"required":["query"],"additionalProperties":false}
            """);
        JSONObject sloppy = new JSONObject()
            .put("query", "hello")
            .put("regex", "true")
            .put("limit", "15")
            .put("hallucinatedExtra", "drop-me");
        JSONObject fixed = AgentRuntimeV2.coerceArgsToSchema(schema, sloppy);
        assertEquals("hello", fixed.getString("query"));
        assertTrue(fixed.getBoolean("regex"));
        assertEquals(15, fixed.getInt("limit"));
        assertFalse(fixed.has("hallucinatedExtra"));
    }

    @Test
    public void agentTeamRunsParallelWorkersAndCriticRevisionLoop() throws Exception {
        Path temp = Files.createTempDirectory("fraynix-phase12-team-");
        Path project = temp.resolve("project");
        Files.createDirectories(project);
        EventStreamBus bus = new EventStreamBus();
        AgencyPermissionPolicy policy = new AgencyPermissionPolicy(project);
        ToolRegistryV2 registry = new ToolRegistryV2(policy, bus);
        WorkspaceFsTools.registerAll(registry, policy);

        AtomicInteger criticCalls = new AtomicInteger(0);
        AtomicInteger workerCalls = new AtomicInteger(0);
        AgentRuntimeV2.ModelInvoker fakeLlm = (model, messages, tools, overrides, control, onDelta) -> {
            String userText = messages.get(messages.size() - 1).content();
            if (userText.contains("Critic/Verifier")) {
                int c = criticCalls.incrementAndGet();
                if (c == 1) {
                    return new AgentChatProtocol.AgentChatReply("VERDICT: REVISE\nMissing verification metric.", "", List.of(), Map.of());
                }
                return new AgentChatProtocol.AgentChatReply("VERDICT: PASS\nAll workers verified cleanly.", "", List.of(), Map.of());
            }
            int w = workerCalls.incrementAndGet();
            return new AgentChatProtocol.AgentChatReply("Worker #" + w + " findings for: " + userText.substring(0, Math.min(40, userText.length())), "", List.of(), Map.of());
        };

        try (AgentRuntimeV2 runtime = new AgentRuntimeV2(project, registry, policy, bus, fakeLlm, JSONObject::new)) {
            JSONObject res = registry.execute("agent.team", new JSONObject()
                .put("goal", "Analyze offline architecture")
                .put("criticModel", "qwen3:32b")
                .put("maxRevisions", 1)
                .put("tasks", new JSONArray()
                    .put(new JSONObject().put("goal", "Inspect Java modules").put("role", "coder").put("model", "qwen3:14b"))
                    .put(new JSONObject().put("goal", "Inspect security policy").put("role", "reviewer").put("model", "llama3.1:8b"))),
                false, null);
            assertEquals("ok", res.getString("status"));
            JSONObject out = res.getJSONObject("result");
            assertEquals("pass", out.getString("verdict"));
            assertEquals(1, out.getInt("revisions"));
            assertEquals(2, criticCalls.get());
            assertEquals(4, workerCalls.get()); // 2 workers x (initial + 1 revision)
            assertTrue(out.getString("synthesis").contains("VERDICT: PASS"));
        }
    }
}
