package fraymus.workspace;

import com.sun.net.httpserver.HttpServer;
import fraymus.factory.models.AgentChatProtocol;
import fraymus.factory.models.FactoryModelService;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;

public class Phase6To9EngineTest {
    private static final String TOKEN = "c".repeat(64);

    @Test
    public void phase6DesktopBridgeDispatchesOverSseAndMultimodalSerializes() throws Exception {
        // Multimodal message serialization for both Ollama & OpenAI-compatible servers
        var mm = AgentChatProtocol.ChatMessage.userWithImages("Describe this UI", List.of("iVBORw0KGgo="));
        assertEquals(1, mm.toOllamaJson().getJSONArray("images").length());
        assertEquals("image_url", mm.toOpenAiJson().getJSONArray("content").getJSONObject(1).getString("type"));

        Path project = Files.createTempDirectory("fraynix-phase6-bridge-");
        try (WorkspaceServer server = new WorkspaceServer(project, TOKEN)) {
            HttpServer http = server.start();
            String origin = "http://127.0.0.1:" + http.getAddress().getPort();

            // Simulate Electron desktop SSE listener answering desktop.v2.request
            CountDownLatch connected = new CountDownLatch(1);
            HttpURLConnection sse = (HttpURLConnection) URI.create(origin + "/api/v2/events").toURL().openConnection();
            sse.setRequestProperty("Authorization", "Bearer " + TOKEN);
            Thread t = new Thread(() -> {
                try (var br = new BufferedReader(new InputStreamReader(sse.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    String lastEvent = "";
                    while ((line = br.readLine()) != null) {
                        if (line.startsWith("event:")) lastEvent = line.substring(6).trim();
                        else if (line.startsWith("data:")) {
                            String payload = line.substring(5).trim();
                            if ("connected".equals(lastEvent)) connected.countDown();
                            else if ("desktop.v2.request".equals(lastEvent)) {
                                JSONObject req = new JSONObject(payload);
                                post(origin + "/api/v2/bridge/respond", new JSONObject()
                                    .put("requestId", req.getString("requestId"))
                                    .put("ok", true)
                                    .put("result", new JSONObject().put("title", "Mock Browser Page").put("url", "http://127.0.0.1/welcome")));
                            }
                        }
                    }
                } catch (Exception ignored) {}
            }, "mock-electron-bridge");
            t.setDaemon(true);
            t.start();
            assertTrue(connected.await(5, TimeUnit.SECONDS));

            // Execute browser.v2.observe via ToolRegistryV2 -> SSE -> mock Electron -> response
            JSONObject obs = post(origin + "/api/v2/tools/execute", new JSONObject()
                .put("tool", "browser.v2.observe")
                .put("args", new JSONObject()));
            assertEquals("ok", obs.getString("status"));
            assertEquals("Mock Browser Page", obs.getJSONObject("result").getString("title"));
            sse.disconnect();
        }
    }

    @Test
    public void phase7MemoryVaultAndOfflinePdfRagWorkAcrossRestart() throws Exception {
        Path project = Files.createTempDirectory("fraynix-phase7-mem-");
        var policy = new AgencyPermissionPolicy(project);

        // Minimal uncompressed PDF with literal Tj text for pure-Java fallback verification
        byte[] fakePdf = "%PDF-1.4\n1 0 obj << /Length 50 >> stream\nBT (Fraynix Offline Quantum Spec 777) Tj ET\nendstream endobj\n%%EOF\n"
            .getBytes(StandardCharsets.ISO_8859_1);
        Files.write(policy.primaryRoot().resolve("spec.pdf"), fakePdf);

        var rag = new LocalRagStore(project, policy, null);
        JSONObject idx = rag.indexPath(new JSONObject());
        assertEquals(1, idx.getInt("indexedFiles"));
        JSONObject found = rag.query(new JSONObject().put("query", "Quantum Spec 777").put("topK", 2));
        assertTrue(found.getJSONArray("hits").length() >= 1);
        assertTrue(found.getJSONArray("hits").getJSONObject(0).getString("text").contains("Quantum Spec 777"));

        // MemoryVaultV2 remember, recall, pin, reload, forget
        var vault = new MemoryVaultV2(project, null, null);
        JSONObject m1 = vault.remember(new JSONObject()
            .put("title", "Preferred model")
            .put("content", "Use qwen3:32b for offline architecture planning")
            .put("tags", new JSONArray(List.of("prefs", "models")))
            .put("pinned", true), "user");
        assertTrue(m1.getBoolean("pinned"));

        JSONObject recalled = vault.recall(new JSONObject().put("query", "architecture planning model").put("topK", 3));
        assertEquals(1, recalled.getJSONArray("hits").length());
        assertTrue(recalled.getJSONArray("hits").getJSONObject(0).getString("content").contains("qwen3:32b"));

        var reloaded = new MemoryVaultV2(project, null, null);
        assertEquals(1, reloaded.list(new JSONObject()).getInt("count"));
        reloaded.forget(m1.getString("id"));
        assertEquals(0, reloaded.list(new JSONObject()).getInt("count"));
    }

    @Test
    public void phase8AutomationsRunWorkflowAndRecordReceipts() throws Exception {
        Path project = Files.createTempDirectory("fraynix-phase8-auto-");
        var policy = new AgencyPermissionPolicy(project);
        var registry = new ToolRegistryV2(policy, null);
        WorkspaceFsTools.registerAll(registry, policy);
        var rag = new LocalRagStore(project, policy, null);
        rag.registerTools(registry);
        Files.writeString(policy.primaryRoot().resolve("doc.md"), "Automation test document.\n");

        try (var sched = new AutomationSchedulerV2(project, policy, null, auto -> rag.indexPath(new JSONObject()))) {
            JSONObject saved = sched.save(new JSONObject()
                .put("name", "Watch Workspace RAG")
                .put("trigger", "folder_watch")
                .put("watchPath", ".")
                .put("action", "rag_index")
                .put("enabled", true));
            JSONObject receipt = sched.runNow(saved.getString("id"));
            assertFalse(receipt.getString("outputSha256").isEmpty());
            assertEquals(1, receipt.getJSONObject("output").getInt("indexedFiles"));
            assertEquals(1, sched.list().getJSONArray("automations").getJSONObject(0).getInt("runCount"));
            assertTrue(Files.isRegularFile(project.resolve("runtime-v2").resolve("automation-runs.jsonl")));
        }
    }

    @Test
    public void phase9ModelRouterAndParallelSpecialistSubagentsWork() throws Exception {
        Path project = Files.createTempDirectory("fraynix-phase9-router-");
        var router = new ModelRouterV2(project);
        var snap = new FactoryModelService.Snapshot(Instant.now(), List.of(), List.of(
            new FactoryModelService.Model("qwen3:32b", "http://127.0.0.1:11434", "qwen3", "32B", "Q4", 20_000_000_000L, 0, 32768, true, false, "", Set.of("completion", "tools"), "ok", 0),
            new FactoryModelService.Model("qwen3:8b", "http://127.0.0.1:11434", "qwen3", "8B", "Q4", 5_000_000_000L, 0, 32768, true, false, "", Set.of("completion", "tools"), "ok", 0),
            new FactoryModelService.Model("nomic-embed-text:v1.5", "http://127.0.0.1:11434", "nomic", "137M", "F16", 274_000_000L, 0, 8192, false, false, "", Set.of("embedding"), "embed", 0)
        ), "");

        // Smart default resolution
        assertEquals("qwen3:32b", router.resolve("planner", "", snap));
        assertEquals("qwen3:8b", router.resolve("worker", "", snap));
        assertEquals("nomic-embed-text:v1.5", router.resolve("embedding", "", snap));

        // Explicit override persists across reload
        router.update(new JSONObject().put("coder", "qwen3:32b"), snap);
        assertEquals("qwen3:32b", new ModelRouterV2(project).resolve("coder", "", snap));

        // Parallel specialist fan-out via agent.parallel
        var policy = new AgencyPermissionPolicy(project);
        var registry = new ToolRegistryV2(policy, null);
        WorkspaceFsTools.registerAll(registry, policy);
        AtomicInteger workerCalls = new AtomicInteger();

        AgentRuntimeV2.ModelInvoker mockModel = (model, messages, tools, override, control, stream) -> {
            String sys = messages.get(0).content();
            if (sys.contains("helper subagent")) {
                workerCalls.incrementAndGet();
                return new AgentChatProtocol.AgentChatReply("Worker(" + model + ") completed: " + messages.get(1).content(), "", List.of(), Map.of());
            }
            long toolMsgs = messages.stream().filter(m -> "tool".equals(m.role())).count();
            if (toolMsgs == 0) {
                return new AgentChatProtocol.AgentChatReply("", "", List.of(
                    new AgentChatProtocol.ToolCall("fan1", "agent.parallel", new JSONObject().put("tasks", new JSONArray()
                        .put(new JSONObject().put("role", "worker").put("goal", "Check A"))
                        .put(new JSONObject().put("role", "coder").put("goal", "Check B"))))
                ), Map.of());
            }
            return new AgentChatProtocol.AgentChatReply("Both specialist workers reported back.", "", List.of(), Map.of());
        };

        try (var runtime = new AgentRuntimeV2(project, registry, policy, null, mockModel, JSONObject::new)) {
            runtime.attachRoleResolver((role, fb) -> router.resolve(role, fb, snap));
            JSONObject started = runtime.start(new JSONObject().put("model", "qwen3:32b").put("goal", "Run parallel specialists"));
            String sid = started.getString("sessionId");
            long deadline = System.currentTimeMillis() + 5000;
            while (System.currentTimeMillis() < deadline) {
                if ("completed".equals(runtime.read(sid).getString("status"))) break;
                Thread.sleep(20);
            }
            JSONObject done = runtime.read(sid);
            assertEquals("completed", done.getString("status"));
            assertEquals(2, workerCalls.get());
        }
    }

    private static JSONObject post(String url, JSONObject body) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) URI.create(url).toURL().openConnection();
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setRequestProperty("Authorization", "Bearer " + TOKEN);
        conn.setRequestProperty("Content-Type", "application/json");
        try (var out = conn.getOutputStream()) { out.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
        int code = conn.getResponseCode();
        byte[] bytes;
        try (var in = code == 200 ? conn.getInputStream() : conn.getErrorStream()) { bytes = in.readAllBytes(); }
        if (code != 200) throw new AssertionError("HTTP " + code + ": " + new String(bytes, StandardCharsets.UTF_8));
        return new JSONObject(new String(bytes, StandardCharsets.UTF_8));
    }
}
