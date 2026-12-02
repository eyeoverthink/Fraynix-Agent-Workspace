package fraymus.workspace;

import com.sun.net.httpserver.HttpServer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

/**
 * Phase 20 regression suite:
 *  - 5 built-in offline creative scene templates (market-chase, sci-fi-corridor, dialogue-two-shot, game-arena, explainer-stage)
 *  - previs.delete lifecycle
 *  - Zero-trust #fraynix-live-state DOM state mirror in both PrevisStudioV2 and CutlistStudioV2 HTML
 *  - Closed-loop Cutlist dialogue/foley edit -> previs.update -> OfflineAudioRendererV2 produces distinct WAV SHA-256
 *  - /artifact/ CSP header permits offline media-src 'self' data: blob:; so HTML5 <audio> WAV playback works natively
 */
public class Phase20ClosedLoopStudioTest {

    @Test
    public void templatesDeleteLiveStateMirrorAndClosedLoopFoleySyncWork() throws Exception {
        Path temp = Files.createTempDirectory("fraynix-phase20-");
        Path project = temp.resolve("project");
        Files.createDirectories(project);

        EventStreamBus bus = new EventStreamBus();
        AgencyPermissionPolicy policy = new AgencyPermissionPolicy(project);
        ToolRegistryV2 reg = new ToolRegistryV2(policy, bus);

        List<String> published = new ArrayList<>();
        PrevisStudioV2.ArtifactPublisher publisher = (title, html) -> {
            published.add(html);
            return new JSONObject().put("id", "art-" + published.size()).put("version", 1).put("title", title);
        };

        PrevisStudioV2 previs = new PrevisStudioV2(project, bus, publisher);
        CutlistStudioV2 cutlist = new CutlistStudioV2(project, previs, publisher, bus);
        OfflineAudioRendererV2 audio = new OfflineAudioRendererV2(project, previs, publisher, bus);
        previs.registerTools(reg);
        cutlist.registerTools(reg);
        audio.registerTools(reg);

        // 1. Verify all 5 templates listed and sci-fi-corridor creates tailored props/cast/shots
        JSONObject tplList = previs.listTemplates();
        assertEquals(5, tplList.getInt("count"));

        JSONObject createdCall = reg.execute("previs.create", new JSONObject()
            .put("title", "Airlock Zero")
            .put("template", "sci-fi-corridor")
            .put("aspect", "2.39:1"), false, null);
        assertEquals("ok", createdCall.getString("status"));
        JSONObject proj = createdCall.getJSONObject("result").getJSONObject("project");
        String pid = proj.getString("projectId");
        assertEquals("Orbital Airlock Corridor", proj.getJSONObject("environment").getString("label"));
        assertTrue(published.get(published.size() - 1).contains("id=\"fraynix-live-state\""));

        // 2. Compile Cutlist and verify #fraynix-live-state + dynamic rebuildLiveEdl
        JSONObject cutCall = reg.execute("cutlist.compile", new JSONObject().put("projectId", pid).put("recipe", "story-short"), false, null);
        assertEquals("ok", cutCall.getString("status"));
        String cutHtml = published.get(published.size() - 1);
        assertTrue(cutHtml.contains("id=\"fraynix-live-state\""));
        assertTrue(cutHtml.contains("rebuildLiveEdl"));

        // 3. Render baseline WAV stem, then update shot 0 foley + dialogue via previs.update, and verify WAV SHA-256 changes!
        JSONObject wav1 = reg.execute("audio.renderWav", new JSONObject().put("projectId", pid), true, null).getJSONObject("result");
        String sha1 = wav1.getString("wavSha256");

        JSONArray shots = new JSONArray(proj.getJSONArray("shots").toString());
        shots.getJSONObject(0).put("dialogue", "Seal the outer hatch now!");
        shots.getJSONObject(0).put("foley", "whoosh_pass");
        JSONObject upd = reg.execute("previs.update", new JSONObject().put("projectId", pid).put("shots", shots), false, null);
        assertEquals("ok", upd.getString("status"));

        JSONObject wav2 = reg.execute("audio.renderWav", new JSONObject().put("projectId", pid), true, null).getJSONObject("result");
        assertNotEquals("Updated foley cue should synthesize a distinct WAV stem", sha1, wav2.getString("wavSha256"));

        // 4. Verify previs.delete removes project cleanly
        JSONObject delCall = reg.execute("previs.delete", new JSONObject().put("projectId", pid), true, null);
        assertEquals("ok", delCall.getString("status"));
        assertTrue(delCall.getJSONObject("result").getBoolean("deleted"));
        assertEquals(0, previs.list().getJSONArray("projects").length());
    }

    @Test
    public void artifactRouteCspAllowsOfflineMediaPlayback() throws Exception {
        Path temp = Files.createTempDirectory("fraynix-phase20-csp-");
        String tok = "0123456789abcdef0123456789abcdef";
        WorkspaceServer ws = new WorkspaceServer(temp, tok);
        HttpServer http = ws.start();
        try {
            int port = http.getAddress().getPort();
            HttpClient client = HttpClient.newHttpClient();
            // Create a minimal artifact through /api/artifact/write
            HttpRequest writeReq = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/artifact/write"))
                .header("Authorization", "Bearer " + tok)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(new JSONObject()
                    .put("title", "Audio CSP Probe")
                    .put("files", new JSONObject().put("index.html", "<!doctype html><audio src='data:audio/wav;base64,UklGRg=='></audio>"))
                    .toString()))
                .build();
            HttpResponse<String> wr = client.send(writeReq, HttpResponse.BodyHandlers.ofString());
            assertEquals(200, wr.statusCode());
            JSONObject art = new JSONObject(wr.body());
            String url = "http://127.0.0.1:" + port + "/artifact/" + art.getString("id") + "/" + art.getInt("version") + "/index.html";
            HttpResponse<String> ar = client.send(HttpRequest.newBuilder(URI.create(url)).GET().build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(200, ar.statusCode());
            String csp = ar.headers().firstValue("Content-Security-Policy").orElse("");
            assertTrue("Artifact CSP must allow data: & blob: media-src for offline WAV playback, got: " + csp,
                csp.contains("media-src 'self' data: blob:;"));
        } finally {
            ws.close();
        }
    }
}
