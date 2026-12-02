package fraymus.workspace;

import org.json.JSONObject;
import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.*;

public class Phase17StoryboardAndCommandCenterTest {

    @Test
    public void previsIncludesLiveWaypointDraggingAndStoryboardGeneratesVerifiedSheet() throws Exception {
        Path temp = Files.createTempDirectory("fraynix-phase17-");
        Path project = temp.resolve("project");
        Files.createDirectories(project);

        EventStreamBus bus = new EventStreamBus();
        AgencyPermissionPolicy policy = new AgencyPermissionPolicy(project);
        ToolRegistryV2 registry = new ToolRegistryV2(policy, bus);

        AtomicReference<String> lastHtml = new AtomicReference<>("");
        PrevisStudioV2.ArtifactPublisher publisher = (title, html) -> {
            lastHtml.set(html);
            return new JSONObject().put("id", "art-17").put("version", 1).put("title", title);
        };

        PrevisStudioV2 previs = new PrevisStudioV2(project, bus, publisher);
        previs.registerTools(registry);
        StoryboardExporterV2 storyboard = new StoryboardExporterV2(previs, publisher, bus);
        storyboard.registerTools(registry);

        // 1. Previs HTML includes interactive pointer dragging + inline Add Prop / Add Beat controls
        JSONObject pvRes = registry.execute("previs.create", new JSONObject()
            .put("title", "Solar Outpost Chase")
            .put("genre", "film")
            .put("aspect", "16:9"), false, null);
        assertEquals("ok", pvRes.getString("status"));
        assertTrue(lastHtml.get().contains("pointerdown"));
        assertTrue(lastHtml.get().contains("btn-add-prop"));
        assertTrue(lastHtml.get().contains("btn-add-beat"));

        // 2. Storyboard generates self-contained HTML+SVG beat sheet from latest previs project
        JSONObject sbRes = registry.execute("storyboard.generate", new JSONObject()
            .put("recipe", "cartoon-director"), false, null);
        assertEquals(sbRes.toString(), "ok", sbRes.getString("status"));
        JSONObject out = sbRes.getJSONObject("result");
        assertTrue(out.getBoolean("ok"));
        assertEquals("Solar Outpost Chase", out.getString("title"));
        assertEquals(3, out.getInt("shotCount"));
        assertTrue(out.getString("storyboardSha256").matches("[a-f0-9]{64}"));
        assertTrue(lastHtml.get().contains("<svg "));
        assertTrue(lastHtml.get().contains("Visual Storyboard"));
        assertTrue(lastHtml.get().contains("BEAT 1"));
        assertTrue(lastHtml.get().contains("BEAT 3"));
    }
}
