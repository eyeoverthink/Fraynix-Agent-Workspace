package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.*;

public class Phase11CheckpointAndVramTest {

    @Test
    public void approvalProducesLineDiffAndCheckpointRevertsCleanly() throws Exception {
        Path temp = Files.createTempDirectory("fraynix-phase11-");
        Path project = temp.resolve("project");
        Path workspace = temp.resolve("work");
        Files.createDirectories(project);
        Files.createDirectories(workspace);
        Path target = workspace.resolve("notes.txt");
        Files.writeString(target, "line1\nline2\nline3\n", StandardCharsets.UTF_8);

        EventStreamBus bus = new EventStreamBus();
        AgencyPermissionPolicy policy = new AgencyPermissionPolicy(project);
        policy.update(new JSONObject().put("addWorkspaceRoot", workspace.toString()));

        ToolRegistryV2 registry = new ToolRegistryV2(policy, bus);
        CheckpointStoreV2 checkpoints = new CheckpointStoreV2(project, policy, bus);
        registry.attachCheckpoints(checkpoints);
        WorkspaceFsTools.registerAll(registry, policy, checkpoints);
        checkpoints.registerTools(registry);

        // 1. fs.patch pauses on approval AND includes green/red line diff preview
        JSONObject pending = registry.execute("fs.patch", new JSONObject()
            .put("path", target.toString())
            .put("target", "line2")
            .put("replacement", "line2-updated\nline2b-added"), false, null);
        assertEquals("approval_required", pending.getString("status"));
        assertTrue("Pending approval must include unified diff", pending.has("diff"));
        JSONObject diff = pending.getJSONObject("diff");
        assertEquals(2, diff.getInt("addedLines"));
        assertEquals(1, diff.getInt("removedLines"));
        assertTrue(diff.getJSONArray("lines").length() >= 3);

        // 2. Approve for session -> executes patch & creates checkpoint
        JSONObject applied = registry.resolveApproval(
            pending.getString("approvalId"),
            pending.getString("approvalSha256"),
            "approve_session");
        assertEquals("ok", applied.getString("status"));
        JSONObject res = applied.getJSONObject("result");
        String cpId = res.getString("checkpointId");
        assertTrue(cpId.startsWith("cp-"));
        assertEquals("line1\nline2-updated\nline2b-added\nline3\n", Files.readString(target, StandardCharsets.UTF_8));

        // 3. Subsequent fs.patch auto-approves within session
        JSONObject second = registry.execute("fs.patch", new JSONObject()
            .put("path", target.toString())
            .put("target", "line3")
            .put("replacement", "line3-updated"), false, null);
        assertEquals("ok", second.getString("status"));
        assertTrue(Files.readString(target, StandardCharsets.UTF_8).contains("line3-updated"));

        // 4. Revert back to first checkpoint -> restores exact original content
        JSONObject reverted = checkpoints.revert(cpId);
        assertTrue(reverted.getBoolean("ok"));
        assertEquals("restored", reverted.getString("action"));
        assertEquals("line1\nline2\nline3\n", Files.readString(target, StandardCharsets.UTF_8));

        // 5. Newly created file checkpoint deletes file on revert
        Path brandNew = workspace.resolve("created.txt");
        JSONObject wRes = registry.execute("fs.write", new JSONObject()
            .put("path", brandNew.toString())
            .put("content", "brand new file"), true, null);
        assertTrue(Files.isRegularFile(brandNew));
        String newCp = wRes.getJSONObject("result").getString("checkpointId");
        JSONObject delRev = checkpoints.revert(newCp);
        assertEquals("deleted_new_file", delRev.getString("action"));
        assertFalse(Files.exists(brandNew));
    }
}
