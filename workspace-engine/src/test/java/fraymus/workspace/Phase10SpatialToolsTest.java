package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.*;

public class Phase10SpatialToolsTest {

    @Test
    public void parametricRoomCreatesVerifiedGlbAndSlicesCleanly() throws Exception {
        Path temp = Files.createTempDirectory("fraynix-phase10-room-");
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

        JSONObject createRes = registry.execute("env.createRoom", new JSONObject()
            .put("name", "nomad-studio")
            .put("widthM", 6.0)
            .put("depthM", 4.0)
            .put("wallHeightM", 2.6)
            .put("cellM", 0.10)
            .put("doorways", new JSONArray().put(new JSONObject()
                .put("wall", "north").put("offsetM", 3.0).put("widthM", 1.2)))
            .put("partitions", new JSONArray().put(new JSONObject()
                .put("axis", "z").put("posM", 2.8).put("startM", 0.2).put("endM", 3.8)
                .put("doorwayOffsetM", 2.0).put("doorwayWidthM", 1.0))),
            false, null);
        assertEquals(createRes.toString(), "ok", createRes.optString("status"));
        JSONObject out = createRes.getJSONObject("result");
        assertTrue(out.getString("id").matches("[a-f0-9]{64}"));
        assertEquals(1, out.getInt("doorwaysCarved"));
        assertEquals(1, out.getInt("partitionsAdded"));
        assertTrue(out.getInt("wallMeshes") >= 4);
        assertEquals(2400, out.getInt("verifiedCells"));

        JSONObject inspect = registry.execute("env.inspect", new JSONObject(), false, null);
        assertEquals("ok", inspect.optString("status"));
        assertTrue(inspect.getJSONObject("result").getBoolean("loaded"));
        assertEquals(out.getString("id"), inspect.getJSONObject("result").getJSONObject("environment").getString("id"));

        JSONObject cut = registry.execute("env.floorplanCut", new JSONObject()
            .put("heightM", 1.2).put("cellM", 0.10), false, null);
        assertEquals(cut.toString(), "ok", cut.optString("status"));
        JSONObject cutRes = cut.getJSONObject("result");
        assertEquals(0, cutRes.getInt("openEdges"));
        assertEquals(out.getInt("occupiedCells"), cutRes.getInt("occupiedCells"));
        assertTrue(cutRes.getInt("svgBytes") > 100);

        JSONObject hl = registry.execute("env.heightLayers", new JSONObject()
            .put("boundsM", new JSONArray().put(0.2).put(1.2).put(2.4))
            .put("cellM", 0.10), false, null);
        assertEquals(hl.toString(), "ok", hl.optString("status"));
        assertTrue(hl.getJSONObject("result").getJSONObject("audit").has("auditId"));
    }

    @Test
    public void sampleCatalogListsAndLoadsBundledGlb() throws Exception {
        Path temp = Files.createTempDirectory("fraynix-phase10-samples-");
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

        JSONObject list = spatial.listSamples();
        assertTrue(list.getBoolean("ok"));
        JSONArray samples = list.getJSONArray("samples");
        assertTrue("Should discover bundled repo samples", samples.length() >= 4);

        JSONObject loaded = spatial.loadSample(new JSONObject().put("sampleId", "two-room-pavilion"));
        assertTrue(loaded.getBoolean("ok"));
        assertEquals("glb", loaded.getString("kind"));
        assertTrue(loaded.getJSONObject("environment").getString("id").matches("[a-f0-9]{64}"));
    }
}
