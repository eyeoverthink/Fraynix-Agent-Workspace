package fraymus.workspace;

import com.sun.net.httpserver.HttpServer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;

public class Phase1EngineTest {
    private static final String TOKEN = "a".repeat(64);

    @Test
    public void computeConfigDefaultsAndPersistsAtomically() throws Exception {
        Path project = Files.createTempDirectory("fraynix-phase1-cfg-");
        LocalComputeConfig cfg = new LocalComputeConfig(project);
        JSONObject initial = cfg.read();
        assertFalse("GPU should be enabled by default unless FRAYNIX_WORKSPACE_PLAN_CPU_ONLY=1", initial.getBoolean("cpuOnly"));
        assertEquals(-1, initial.getInt("gpuLayers"));
        assertEquals(600, initial.getInt("keepAliveSeconds"));
        assertEquals(32768, initial.getInt("contextLength"));
        assertEquals(32_000_000_000L, initial.getLong("visionMaxBytes"));

        cfg.update(new JSONObject()
            .put("contextLength", 65536)
            .put("keepAliveSeconds", 900)
            .put("openAiEndpoints", new JSONArray().put("http://127.0.0.1:8080")));

        LocalComputeConfig reloaded = new LocalComputeConfig(project);
        assertEquals(65536, reloaded.read().getInt("contextLength"));
        assertEquals(900, reloaded.read().getInt("keepAliveSeconds"));
        assertEquals(List.of("http://127.0.0.1:8080"), reloaded.openAiEndpoints());

        assertThrows(IllegalArgumentException.class, () ->
            reloaded.update(new JSONObject().put("openAiEndpoints", new JSONArray().put("https://api.openai.com"))));
    }

    @Test
    public void v2EndpointsStreamSseAndRouteOpenAiCompatibleServer() throws Exception {
        Path project = Files.createTempDirectory("fraynix-phase1-srv-");
        HttpServer mockOai = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        String oaiBase = "http://127.0.0.1:" + mockOai.getAddress().getPort();
        mockOai.createContext("/v1/models", ex -> {
            byte[] b = "{\"object\":\"list\",\"data\":[{\"id\":\"llama-local-32b\",\"owned_by\":\"llama.cpp\",\"context_length\":65536}]}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, b.length); ex.getResponseBody().write(b); ex.close();
        });
        mockOai.createContext("/v1/chat/completions", ex -> {
            ex.sendResponseHeaders(200, 0);
            String sse = ""
                + "data: {\"model\":\"llama-local-32b\",\"choices\":[{\"delta\":{\"reasoning_content\":\"thinking \"}}]}\n\n"
                + "data: {\"model\":\"llama-local-32b\",\"choices\":[{\"delta\":{\"content\":\"All local!\"}}]}\n\n"
                + "data: {\"model\":\"llama-local-32b\",\"choices\":[{\"delta\":{\"tool_calls\":[{\"index\":0,\"id\":\"t1\",\"function\":{\"name\":\"memory_search\",\"arguments\":\"{\\\"query\\\":\\\"test\\\"}\"}},{\"index\":1,\"id\":\"t2\",\"function\":{\"name\":\"artifacts_list\",\"arguments\":\"{}\"}}]},\"finish_reason\":\"tool_calls\"}]}\n\n"
                + "data: [DONE]\n\n";
            ex.getResponseBody().write(sse.getBytes(StandardCharsets.UTF_8));
            ex.close();
        });
        mockOai.createContext("/v1/embeddings", ex -> {
            byte[] b = "{\"data\":[{\"embedding\":[0.5,0.5,-0.5,0.25]}]}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, b.length); ex.getResponseBody().write(b); ex.close();
        });
        mockOai.start();

        try (WorkspaceServer server = new WorkspaceServer(project, TOKEN)) {
            HttpServer http = server.start();
            String origin = "http://127.0.0.1:" + http.getAddress().getPort();

            // Subscribe to GET /api/v2/events SSE stream
            List<String> sseLines = new CopyOnWriteArrayList<>();
            CountDownLatch connectedLatch = new CountDownLatch(1);
            CountDownLatch streamLatch = new CountDownLatch(1);
            HttpURLConnection sseConn = (HttpURLConnection) URI.create(origin + "/api/v2/events").toURL().openConnection();
            sseConn.setRequestProperty("Authorization", "Bearer " + TOKEN);
            Thread readerThread = new Thread(() -> {
                try (var br = new BufferedReader(new InputStreamReader(sseConn.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        sseLines.add(line);
                        if (line.contains("fraynix-sse-v2")) connectedLatch.countDown();
                        if (line.contains("event: model.stream")) streamLatch.countDown();
                    }
                } catch (Exception ignored) {}
            }, "test-sse-reader");
            readerThread.setDaemon(true);
            readerThread.start();
            assertTrue("SSE should connect", connectedLatch.await(5, TimeUnit.SECONDS));

            // Configure loopback OpenAI endpoint & refresh
            JSONObject cfgResp = post(origin + "/api/v2/models/config",
                new JSONObject().put("openAiEndpoints", new JSONArray().put(oaiBase)).put("contextLength", 65536));
            assertEquals(65536, cfgResp.getJSONObject("config").getInt("contextLength"));

            JSONObject listResp = post(origin + "/api/v2/models/refresh", new JSONObject());
            boolean found = false;
            for (Object raw : listResp.getJSONArray("models")) {
                JSONObject m = (JSONObject) raw;
                if ("llama-local-32b".equals(m.getString("name")) && "openai-compatible".equals(m.getString("backend"))) {
                    found = true;
                }
            }
            assertTrue("OpenAI-compatible model should appear in /api/v2/models/refresh", found);

            // Multi-turn streaming chat with parallel tools + prose
            JSONObject chatResp = post(origin + "/api/v2/chat", new JSONObject()
                .put("model", "llama-local-32b")
                .put("messages", new JSONArray()
                    .put(new JSONObject().put("role", "system").put("content", "Be helpful."))
                    .put(new JSONObject().put("role", "user").put("content", "Search memory and list artifacts."))));
            assertEquals("All local!", chatResp.getString("content"));
            assertEquals("thinking ", chatResp.getString("thinking"));
            assertEquals(2, chatResp.getJSONArray("toolCalls").length());
            assertEquals("memory.search", chatResp.getJSONArray("toolCalls").getJSONObject(0).getString("name"));
            assertEquals("artifacts.list", chatResp.getJSONArray("toolCalls").getJSONObject(1).getString("name"));
            assertFalse(chatResp.getJSONObject("compute").getBoolean("cpuOnly"));
            assertTrue("SSE should receive live model.stream events", streamLatch.await(5, TimeUnit.SECONDS));

            // Local embeddings
            JSONObject embResp = post(origin + "/api/v2/embed", new JSONObject()
                .put("model", "llama-local-32b")
                .put("inputs", new JSONArray().put("offline agency")));
            assertEquals(4, embResp.getInt("dimensions"));
            assertEquals(1, embResp.getJSONArray("embeddings").length());

            sseConn.disconnect();
        } finally {
            mockOai.stop(0);
        }
    }

    private static JSONObject post(String url, JSONObject body) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) URI.create(url).toURL().openConnection();
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setRequestProperty("Authorization", "Bearer " + TOKEN);
        conn.setRequestProperty("Content-Type", "application/json");
        try (var out = conn.getOutputStream()) {
            out.write(body.toString().getBytes(StandardCharsets.UTF_8));
        }
        int code = conn.getResponseCode();
        byte[] bytes;
        try (var in = code == 200 ? conn.getInputStream() : conn.getErrorStream()) {
            bytes = in.readAllBytes();
        }
        if (code != 200) throw new AssertionError("HTTP " + code + ": " + new String(bytes, StandardCharsets.UTF_8));
        return new JSONObject(new String(bytes, StandardCharsets.UTF_8));
    }
}
