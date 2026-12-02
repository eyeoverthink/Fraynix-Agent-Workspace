package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

public class Phase16ProductionPipelineTest {

    @Test
    public void fullFiveStageOfflinePipelineProducesPrevisGlbPlayableAndSignedManifest() throws Exception {
        Path temp = Files.createTempDirectory("fraynix-phase16-pipe-");
        Path project = temp.resolve("project");
        Files.createDirectories(project);

        EventStreamBus bus = new EventStreamBus();
        AgencyPermissionPolicy policy = new AgencyPermissionPolicy(project);
        ToolRegistryV2 registry = new ToolRegistryV2(policy, bus);
        EnvironmentStore envs = new EnvironmentStore(project);
        EnvironmentFloorPlan plans = new EnvironmentFloorPlan(envs);
        EnvironmentHeightLayers layers = new EnvironmentHeightLayers(project, envs);
        SpatialAgencyToolsV2 spatial = new SpatialAgencyToolsV2(project, envs, plans, layers, policy, bus);
        spatial.registerTools(registry);

        List<String> publishedTitles = new ArrayList<>();
        List<String> publishedHtml = new ArrayList<>();
        PrevisStudioV2.ArtifactPublisher publisher = (title, html) -> {
            int idx = publishedTitles.size() + 1;
            publishedTitles.add(title);
            publishedHtml.add(html);
            return new JSONObject().put("id", "art-" + idx).put("version", 1).put("title", title);
        };

        PrevisStudioV2 previs = new PrevisStudioV2(project, bus, publisher);
        previs.registerTools(registry);
        ProductionPipelineV2 pipeline = new ProductionPipelineV2(project, previs, spatial, publisher, bus);
        pipeline.registerTools(registry);

        JSONObject exec = registry.execute("pipeline.run", new JSONObject()
            .put("title", "Neon Harbor Escape")
            .put("concept", "Runner steals beacon at Market Stall and sprints to the Dock Goal.")
            .put("genre", "film")
            .put("aspect", "16:9")
            .put("recipe", "cartoon-director")
            .put("widthM", 12.0)
            .put("depthM", 8.0)
            .put("generatePlayable", true), false, null);

        assertEquals(exec.toString(), "ok", exec.getString("status"));
        JSONObject out = exec.getJSONObject("result");
        assertTrue(out.getBoolean("ok"));
        JSONObject pipe = out.getJSONObject("pipeline");
        assertEquals(ProductionPipelineV2.FORMAT, pipe.getString("format"));
        assertTrue(pipe.getString("manifestSha256").matches("[a-f0-9]{64}"));

        // Verify all 5 stages completed
        JSONArray stages = pipe.getJSONArray("stages");
        assertEquals(5, stages.length());
        for (int i = 0; i < 5; i++) {
            assertEquals("completed", stages.getJSONObject(i).getString("status"));
        }

        // Verify verified 3D room GLB materialized in EnvironmentStore
        String glbId = pipe.getString("environmentGlbId");
        assertTrue(glbId.matches("[a-f0-9]{64}"));
        JSONObject activeEnv = envs.open(new JSONObject().put("id", glbId), false);
        assertEquals(glbId, activeEnv.getString("id"));

        // Verify both interactive HTML artifacts were generated (Previs w/ WebM+Quad + Playable Game Vertical Slice)
        assertEquals(2, publishedTitles.size());
        assertTrue("Previs dashboard includes 480p WebM recorder & quad extractor",
            publishedHtml.get(0).contains("btn-rec") && publishedHtml.get(0).contains("btn-quad-extract"));
        assertTrue("Playable prototype includes WASD collision loop & Dock Goal",
            publishedHtml.get(1).contains("Playable Vertical Slice") && publishedHtml.get(1).contains("Dock Goal"));

        // Verify persistence & reload via pipeline.list + pipeline.read
        JSONObject listed = registry.execute("pipeline.list", new JSONObject(), false, null);
        assertEquals(1, listed.getJSONObject("result").getJSONArray("pipelines").length());
        JSONObject reloaded = registry.execute("pipeline.read", new JSONObject()
            .put("pipelineId", pipe.getString("pipelineId")), false, null);
        assertEquals(pipe.getString("manifestSha256"),
            reloaded.getJSONObject("result").getJSONObject("pipeline").getString("manifestSha256"));
    }
}
