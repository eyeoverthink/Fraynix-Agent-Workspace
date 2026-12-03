package fraymus.workspace;

import org.json.JSONObject;
import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

/**
 * Phase 22 regression suite:
 *  - Unified 8-Stage Master Production Pipeline (Brief -> 3D Previs -> Verified GLB -> Playable Game ->
 *    Studio Manifest -> Storyboard + 24fps NLE Cutlist -> Offline PCM WAV Stem -> 11-File SHA-256 Bundle & Master Hub)
 *  - Interactive Master Production Control Room Dashboard HTML verification (8 stage cards, embedded WAV <audio>,
 *    tabbed Blender .py / CMX 3600 .edl / .srt / .csv / Project NOMAD Bible inspector)
 */
public class Phase22MasterPipelineHubTest {

    @Test
    public void masterEightStagePipelineProducesAllArtifactsBundleAndControlRoomHub() throws Exception {
        Path temp = Files.createTempDirectory("fraynix-phase22-");
        Path project = temp.resolve("project");
        Files.createDirectories(project);

        EventStreamBus bus = new EventStreamBus();
        AgencyPermissionPolicy policy = new AgencyPermissionPolicy(project);
        ToolRegistryV2 reg = new ToolRegistryV2(policy, bus);
        EnvironmentStore envStore = new EnvironmentStore(project);
        EnvironmentFloorPlan plans = new EnvironmentFloorPlan(envStore);
        EnvironmentHeightLayers layers = new EnvironmentHeightLayers(project, envStore);

        List<String> published = new ArrayList<>();
        PrevisStudioV2.ArtifactPublisher publisher = (title, html) -> {
            published.add(html);
            return new JSONObject().put("id", "art-" + published.size()).put("version", 1).put("title", title);
        };

        PrevisStudioV2 previs = new PrevisStudioV2(project, bus, publisher);
        SpatialAgencyToolsV2 spatial = new SpatialAgencyToolsV2(project, envStore, plans, layers, policy, bus);
        StoryboardExporterV2 storyboard = new StoryboardExporterV2(previs, publisher, bus);
        CutlistStudioV2 cutlist = new CutlistStudioV2(project, previs, publisher, bus);
        OfflineAudioRendererV2 audio = new OfflineAudioRendererV2(project, previs, publisher, bus);
        ProductionPipelineV2 pipeline = new ProductionPipelineV2(project, previs, spatial, publisher, bus);
        pipeline.attachMasterStages(storyboard, cutlist, audio);
        pipeline.registerTools(reg);

        JSONObject call = reg.execute("pipeline.run", new JSONObject()
            .put("title", "Orbital Outpost Master")
            .put("template", "sci-fi-corridor")
            .put("genre", "film")
            .put("aspect", "2.39:1")
            .put("recipe", "story-short")
            .put("generatePlayable", true)
            .put("includeFullBundle", true)
            .put("stereoAudio", true)
            .put("openHub", true), false, null);

        assertEquals("ok", call.getString("status"));
        JSONObject out = call.getJSONObject("result");
        assertTrue(out.getBoolean("ok"));
        JSONObject pipe = out.getJSONObject("pipeline");
        assertEquals(8, pipe.getJSONArray("stages").length());
        assertFalse(pipe.getString("storyboardArtifactId").isEmpty());
        assertFalse(pipe.getString("cutlistArtifactId").isEmpty());
        assertFalse(pipe.getString("audioArtifactId").isEmpty());
        assertFalse(pipe.getString("hubArtifactId").isEmpty());
        assertEquals(64, pipe.getString("bundleSha256").length());

        // Verify 11-file bundle exists on disk
        JSONObject bundle = out.getJSONObject("bundle");
        Path bndlDir = Path.of(bundle.getString("bundleDir"));
        for (String f : List.of("previs.json", "storyboard.html", "cutlist.html", "timeline.edl", "subtitles.srt", "shotlist.csv", "assemble-blender.py", "foley-mix.wav", "video-studio-recipe.json", "nomad-production-bible.md", "manifest.json")) {
            assertTrue("Missing file in 8-stage bundle: " + f, Files.isRegularFile(bndlDir.resolve(f)));
        }

        // Verify Master Production Control Room Hub HTML
        String hubHtml = published.get(published.size() - 1);
        assertTrue(hubHtml.contains("Master Production Control Room"));
        assertTrue(hubHtml.contains("8/8 STAGES VERIFIED"));
        assertTrue(hubHtml.contains("Blender assemble-blender.py"));
        assertTrue(hubHtml.contains("Project NOMAD Bible"));
        assertTrue(hubHtml.contains("data:audio/wav;base64,"));
        assertTrue(hubHtml.contains("import bpy"));
    }
}
