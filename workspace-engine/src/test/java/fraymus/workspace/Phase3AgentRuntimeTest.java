package fraymus.workspace;

import fraymus.factory.models.AgentChatProtocol;
import org.json.JSONObject;
import org.junit.Test;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;

public class Phase3AgentRuntimeTest {

    @Test
    public void reactLoopRunsParallelReadsPausesForWriteApprovalAndResumes() throws Exception {
        Path project = Files.createTempDirectory("fraynix-phase3-react-");
        var policy = new AgencyPermissionPolicy(project);
        var bus = new EventStreamBus();
        var registry = new ToolRegistryV2(policy, bus);
        WorkspaceFsTools.registerAll(registry, policy);

        Files.writeString(policy.primaryRoot().resolve("alpha.txt"), "ALPHA_VALUE=42\n");
        Files.writeString(policy.primaryRoot().resolve("beta.txt"), "BETA_VALUE=58\n");

        AtomicInteger turn = new AtomicInteger();
        AgentRuntimeV2.ModelInvoker mockModel = (model, messages, tools, override, control, stream) -> {
            int t = turn.incrementAndGet();
            if (t == 1) {
                // Turn 1: emit TWO parallel read-only tool calls
                return new AgentChatProtocol.AgentChatReply(
                    "",
                    "Reading both files in parallel",
                    List.of(
                        new AgentChatProtocol.ToolCall("c1", "fs.read", new JSONObject().put("path", "alpha.txt")),
                        new AgentChatProtocol.ToolCall("c2", "fs.read", new JSONObject().put("path", "beta.txt"))
                    ),
                    Map.of()
                );
            } else if (t == 2) {
                // Verify both parallel tool results arrived in messages
                long toolMsgs = messages.stream().filter(m -> "tool".equals(m.role())).count();
                assertEquals("Both parallel tool results must be present", 2, toolMsgs);
                // Turn 2: propose a write (requires approval under default writeMode = approve)
                return new AgentChatProtocol.AgentChatReply(
                    "",
                    "Writing sum report",
                    List.of(new AgentChatProtocol.ToolCall("c3", "fs.write", new JSONObject()
                        .put("path", "sum.txt")
                        .put("content", "TOTAL=100\n"))),
                    Map.of()
                );
            } else {
                // Turn 3 (after approval resume): return final prose answer
                return new AgentChatProtocol.AgentChatReply(
                    "Read alpha (42) and beta (58), then wrote TOTAL=100 to sum.txt.",
                    "Done",
                    List.of(),
                    Map.of()
                );
            }
        };

        try (var runtime = new AgentRuntimeV2(project, registry, policy, bus, mockModel, JSONObject::new)) {
            JSONObject started = runtime.start(new JSONObject()
                .put("model", "mock-local:8b")
                .put("goal", "Sum alpha.txt and beta.txt into sum.txt"));
            String sessionId = started.getString("sessionId");

            // Wait until paused at waiting_approval
            JSONObject state = waitForStatus(runtime, sessionId, "waiting_approval", 5000);
            assertEquals("waiting_approval", state.getString("status"));
            JSONObject pending = state.getJSONObject("pendingApproval");
            assertEquals("fs.write", pending.getString("tool"));
            assertTrue(runtime.ownsApproval(pending.getString("approvalId")));

            // Approve with exact SHA-256 and confirm automatic resume to completion
            JSONObject approved = runtime.resolveApprovalAndResume(
                pending.getString("approvalId"),
                pending.getString("approvalSha256"),
                "approve"
            );
            assertTrue(approved.getBoolean("resumed"));

            JSONObject done = waitForStatus(runtime, sessionId, "completed", 5000);
            assertEquals("completed", done.getString("status"));
            assertTrue(done.getString("finalAnswer").contains("TOTAL=100"));
            assertEquals(3, done.getJSONArray("steps").length());
            assertEquals("TOTAL=100\n", Files.readString(policy.primaryRoot().resolve("sum.txt")));

            // Verify persisted session file exists and reloads cleanly after restart
            assertTrue(Files.isRegularFile(project.resolve("runtime-v2").resolve("sessions").resolve(sessionId + ".json")));
            try (var reloaded = new AgentRuntimeV2(project, registry, policy, null, mockModel, JSONObject::new)) {
                JSONObject recovered = reloaded.read(sessionId);
                assertEquals("completed", recovered.getString("status"));
                assertTrue(recovered.getString("finalAnswer").contains("TOTAL=100"));
                assertEquals(3, recovered.getJSONArray("steps").length());
            }
        } finally {
            bus.close();
        }
    }

    @Test
    public void parentAgentDelegatesBoundedReadOnlySubagent() throws Exception {
        Path project = Files.createTempDirectory("fraynix-phase3-sub-");
        var policy = new AgencyPermissionPolicy(project);
        var registry = new ToolRegistryV2(policy, null);
        WorkspaceFsTools.registerAll(registry, policy);
        Files.writeString(policy.primaryRoot().resolve("spec.md"), "SECRET_CODE=FRAYNIX-9000\n");

        AgentRuntimeV2.ModelInvoker mockModel = (model, messages, tools, override, control, stream) -> {
            String sys = messages.get(0).content();
            boolean isSubagent = sys.contains("read-only helper subagent");
            long toolCount = messages.stream().filter(m -> "tool".equals(m.role())).count();
            if (isSubagent) {
                if (toolCount == 0) {
                    return new AgentChatProtocol.AgentChatReply("", "",
                        List.of(new AgentChatProtocol.ToolCall("s1", "fs.search", new JSONObject().put("query", "SECRET_CODE"))), Map.of());
                }
                return new AgentChatProtocol.AgentChatReply("Found SECRET_CODE=FRAYNIX-9000 in spec.md", "", List.of(), Map.of());
            } else {
                if (toolCount == 0) {
                    return new AgentChatProtocol.AgentChatReply("", "",
                        List.of(new AgentChatProtocol.ToolCall("p1", "agent.delegate", new JSONObject().put("goal", "Find SECRET_CODE"))), Map.of());
                }
                return new AgentChatProtocol.AgentChatReply("Subagent confirmed code is FRAYNIX-9000.", "", List.of(), Map.of());
            }
        };

        try (var runtime = new AgentRuntimeV2(project, registry, policy, null, mockModel, JSONObject::new)) {
            JSONObject started = runtime.start(new JSONObject()
                .put("model", "mock-local:8b")
                .put("goal", "Delegate search for SECRET_CODE"));
            JSONObject done = waitForStatus(runtime, started.getString("sessionId"), "completed", 5000);
            assertEquals("completed", done.getString("status"));
            assertTrue(done.getString("finalAnswer").contains("FRAYNIX-9000"));
        }
    }

    private static JSONObject waitForStatus(AgentRuntimeV2 runtime, String sessionId, String expected, long timeoutMs) throws Exception {
        long deadline = System.currentTimeMillis() + timeoutMs;
        JSONObject last = null;
        while (System.currentTimeMillis() < deadline) {
            last = runtime.read(sessionId);
            String st = last.getString("status");
            if (expected.equals(st) || "failed".equals(st) || "cancelled".equals(st)) return last;
            Thread.sleep(25);
        }
        fail("Timed out waiting for " + expected + ", last state: " + last);
        return last;
    }
}
