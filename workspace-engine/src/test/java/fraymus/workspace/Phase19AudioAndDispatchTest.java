package fraymus.workspace;

import com.sun.net.httpserver.HttpServer;
import org.json.JSONObject;
import org.junit.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.*;

/**
 * Phase 19 regression suite:
 *  - Pure-Java offline 16-bit PCM RIFF/WAVE foley stem synthesis & Waveform Audition Deck (audio.renderWav)
 *  - 8-file SHA-256 production bundle including foley-mix.wav
 *  - Loopback-only one-click dispatch to Project NOMAD FlatNotes & fraymus-video-studio (studio.dispatchBundle)
 *  - Strict refusal of non-loopback external URLs
 */
public class Phase19AudioAndDispatchTest {

    @Test
    public void offlineWavSynthesizerAndLoopbackDispatchWorkEndToEnd() throws Exception {
        Path temp = Files.createTempDirectory("fraynix-phase19-");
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

        // 1. Render offline PCM .wav stem via ToolRegistryV2
        JSONObject wavCall = reg.execute("audio.renderWav", new JSONObject().put("recipe", "story-short"), true, null);
        assertEquals("ok", wavCall.getString("status"));
        JSONObject wavRes = wavCall.getJSONObject("result");
        assertTrue(wavRes.getBoolean("ok"));
        assertEquals(22050, wavRes.getInt("sampleRate"));
        assertEquals(16, wavRes.getInt("bitsPerSample"));
        assertEquals(64, wavRes.getString("wavSha256").length());
        Path wavPath = Path.of(wavRes.getString("wavPath"));
        assertTrue(Files.isRegularFile(wavPath));
        byte[] wavBytes = Files.readAllBytes(wavPath);
        assertTrue(wavBytes.length > 44000);
        // Verify valid RIFF....WAVEfmt ....data header
        assertEquals("RIFF", new String(wavBytes, 0, 4, StandardCharsets.US_ASCII));
        assertEquals("WAVE", new String(wavBytes, 8, 4, StandardCharsets.US_ASCII));
        assertEquals("fmt ", new String(wavBytes, 12, 4, StandardCharsets.US_ASCII));
        assertEquals("data", new String(wavBytes, 36, 4, StandardCharsets.US_ASCII));
        String deckHtml = published.get(published.size() - 1);
        assertTrue(deckHtml.contains("Offline PCM WAV Foley Stem"));
        assertTrue(deckHtml.contains("data:audio/wav;base64,"));
        assertTrue(deckHtml.contains("Download .wav Stem"));

        // 2. Verify SHA-256 bundle now includes real foley-mix.wav
        JSONObject bndlCall = reg.execute("studio.exportBundle", new JSONObject().put("recipe", "story-short"), true, null);
        assertEquals("ok", bndlCall.getString("status"));
        JSONObject bundle = bndlCall.getJSONObject("result").getJSONObject("bundle");
        Path bndlDir = Path.of(bundle.getString("bundleDir"));
        Path bndlWav = bndlDir.resolve("foley-mix.wav");
        assertTrue(Files.isRegularFile(bndlWav));
        assertEquals("RIFF", new String(Files.readAllBytes(bndlWav), 0, 4, StandardCharsets.US_ASCII));

        // 3. Spin up ephemeral loopback mock servers for NOMAD FlatNotes & fraymus-video-studio
        AtomicInteger notesHits = new AtomicInteger();
        AtomicInteger videoHits = new AtomicInteger();
        AtomicReference<String> noteBody = new AtomicReference<>("");
        HttpServer mock = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        mock.createContext("/api/notes", ex -> {
            notesHits.incrementAndGet();
            noteBody.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] resp = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(201, resp.length);
            ex.getResponseBody().write(resp);
            ex.close();
        });
        mock.createContext("/api/render", ex -> {
            videoHits.incrementAndGet();
            ex.getRequestBody().readAllBytes();
            byte[] resp = "{\"queued\":true}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, resp.length);
            ex.getResponseBody().write(resp);
            ex.close();
        });
        mock.start();
        try {
            String baseUrl = "http://127.0.0.1:" + mock.getAddress().getPort();
            JSONObject dispCall = reg.execute("studio.dispatchBundle", new JSONObject()
                .put("bundleId", bundle.getString("bundleId"))
                .put("flatNotesUrl", baseUrl)
                .put("videoStudioUrl", baseUrl), true, null);
            assertEquals("ok", dispCall.getString("status"));
            JSONObject disp = dispCall.getJSONObject("result");
            assertEquals("dispatched", disp.getJSONObject("nomadFlatNotes").getString("status"));
            assertEquals("dispatched", disp.getJSONObject("fraymusVideoStudio").getString("status"));
            assertEquals(1, notesHits.get());
            assertEquals(1, videoHits.get());
            assertTrue(noteBody.get().contains("Production Bible"));
        } finally {
            mock.stop(0);
        }

        // 4. Verify non-loopback external dispatch target is strictly refused
        try {
            CutlistStudioV2.sanitizeLoopbackUrl("https://evil.example.com/api", "http://127.0.0.1:8085");
            fail("Expected non-loopback URL to be refused");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("Refused non-loopback"));
        }
    }
}
