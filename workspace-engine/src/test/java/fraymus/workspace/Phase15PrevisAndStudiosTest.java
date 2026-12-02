package fraymus.workspace;

import com.sun.net.httpserver.HttpServer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.*;

public class Phase15PrevisAndStudiosTest {

    @Test
    public void previsStudioCreatesPillarDashboardReanglesPovAndExportsBrief() throws Exception {
        Path temp = Files.createTempDirectory("fraynix-phase15-previs-");
        EventStreamBus bus = new EventStreamBus();
        AtomicReference<String> publishedHtml = new AtomicReference<>("");
        PrevisStudioV2 previs = new PrevisStudioV2(temp, bus, (title, html) -> {
            publishedHtml.set(html);
            return new JSONObject().put("id", "art-previs-1").put("version", 1).put("title", title);
        });

        // 1. Create previs (Tip 3: duration > 12s automatically clamped to <= 12s)
        JSONObject created = previs.create(new JSONObject()
            .put("title", "Harbor Heist")
            .put("genre", "film")
            .put("aspect", "16:9")
            .put("renderTier", "480p_proxy")
            .put("shots", new JSONArray().put(new JSONObject()
                .put("title", "Dock Sprint")
                .put("durationSec", 30.0)
                .put("camera", "director")
                .put("notes", "Test clamp"))));
        assertTrue(created.getBoolean("ok"));
        JSONObject proj = created.getJSONObject("project");
        String id = proj.getString("projectId");
        assertEquals(12.0, proj.getJSONArray("shots").getJSONObject(0).getDouble("durationSec"), 0.001);
        assertTrue("Interactive 2x2 quad previs HTML must be published", publishedHtml.get().contains("quad_2x2"));
        assertTrue("Dashboard must render pillar cast sheet", publishedHtml.get().contains("Pillar Cast Sheet"));

        // 2. Tip 5: Re-angle shot 0 to actor_b_pov
        JSONObject reangled = previs.reangleShot(new JSONObject()
            .put("projectId", id)
            .put("shotIndex", 0)
            .put("camera", "actor_b_pov"));
        assertTrue(reangled.getBoolean("ok"));
        assertEquals(1, reangled.getInt("newShotIndex"));
        assertEquals("actor_b_pov", reangled.getString("camera"));

        // 3. Export brief for fraymus-video-studio + env.createRoom
        JSONObject brief = previs.exportBrief(new JSONObject()
            .put("projectId", id)
            .put("recipe", "cartoon-director"));
        assertTrue(brief.getBoolean("ok"));
        assertEquals("854x480", brief.getString("proxyResolution"));
        assertTrue(brief.getString("videoStudioMarkdown").contains("recipe: cartoon-director"));
        assertTrue(brief.getJSONObject("roomGlbSpec").getDouble("widthM") > 0);
    }

    @Test
    public void creativeStudioBridgeDispatchesLoopbackVideoNodularAndChandraAndBlocksRemote() throws Exception {
        HttpServer mock = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        int port = mock.getAddress().getPort();
        mock.createContext("/health", ex -> {
            byte[] b = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        mock.createContext("/nexus/episode", ex -> {
            byte[] b = "{\"jobId\":\"ep-1\",\"proxy\":\"480p\",\"status\":\"queued\"}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        mock.createContext("/api/workflows/upscale-4k/run", ex -> {
            byte[] b = "{\"runId\":\"wf-9\",\"output\":\"master-4k.mp4\"}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        mock.createContext("/api/library", ex -> {
            byte[] b = "[{\"id\":\"clip-1\",\"kind\":\"video\"}]".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        mock.createContext("/api/pipelines/run", ex -> {
            byte[] b = "{\"pipeline\":\"creative-director\",\"ok\":true}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        mock.start();

        try {
            Path temp = Files.createTempDirectory("fraynix-phase15-studios-");
            CreativeStudioBridgeV2 bridge = new CreativeStudioBridgeV2(temp);
            String base = "http://127.0.0.1:" + port;
            bridge.updateConfig(new JSONObject()
                .put("videoStudioUrl", base)
                .put("nodularUrl", base)
                .put("chandraUrl", base));

            // Block non-loopback
            try {
                bridge.updateConfig(new JSONObject().put("videoStudioUrl", "https://remote.example.com"));
                fail("Non-loopback studio URL must be rejected");
            } catch (SecurityException expected) {}

            JSONObject st = bridge.status();
            assertTrue(st.getJSONObject("studios").getBoolean("videoStudio"));
            assertTrue(st.getJSONObject("studios").getBoolean("nodular"));
            assertTrue(st.getJSONObject("studios").getBoolean("chandra"));

            JSONObject vr = bridge.renderVideoStudio(new JSONObject()
                .put("recipe", "cartoon-director").put("script", "# Test Episode").put("proxyFirst", true));
            assertEquals("ep-1", vr.getJSONObject("response").getString("jobId"));

            JSONObject nr = bridge.runNodularWorkflow(new JSONObject()
                .put("workflowId", "upscale-4k").put("inputs", new JSONObject().put("clip", "proxy.mp4")));
            assertEquals("wf-9", nr.getJSONObject("response").getString("runId"));

            JSONObject lib = bridge.readNodularLibrary();
            assertEquals(1, lib.getJSONArray("items").length());

            JSONObject ch = bridge.dispatchChandra(new JSONObject()
                .put("payload", new JSONObject().put("task", "expand beats")));
            assertTrue(ch.getJSONObject("response").getBoolean("ok"));
        } finally {
            mock.stop(0);
        }
    }
}
