package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import static org.junit.Assert.*;

/**
 * Phase 23 regression suite:
 *  - Closed-loop pipeline.run(projectId) reusing edited project (no duplicate), syncing Stage 3 GLB room
 *    dimensions (14m x 6m), matching stereo WAV SHA-256 across Stage 7 and Stage 8 bundle, and fixing
 *    Playable Vertical Slice goal matching on sci-fi-corridor ("Airlock Hatch").
 *  - Pure-Java portable ZIP packager (studio.exportZip) + cryptographic bundle integrity verifier
 *    (studio.verifyBundle) detecting clean bundles vs 1-byte tampering and refusing tampered ZIP exports.
 *  - Intent-aware 32-tool routing for zip/verify/integrity goals.
 */
public class Phase23PortableZipAndClosedLoopMasterTest {

    @Test
    public void pipelineReusesEditedProjectSyncsRoomDimensionsMatchesStereoWavAndBuildsZip() throws Exception {
        Path temp = Files.createTempDirectory("fraynix-phase23-master-");
        Path project = temp.resolve("project");
        Files.createDirectories(project);

        EventStreamBus bus = new EventStreamBus();
        AgencyPermissionPolicy policy = new AgencyPermissionPolicy(project);
        ToolRegistryV2 reg = new ToolRegistryV2(policy, bus);
        EnvironmentStore envs = new EnvironmentStore(project);
        EnvironmentFloorPlan plans = new EnvironmentFloorPlan(envs);
        EnvironmentHeightLayers layers = new EnvironmentHeightLayers(project, envs);
        SpatialAgencyToolsV2 spatial = new SpatialAgencyToolsV2(project, envs, plans, layers, policy, bus);

        List<String> published = new ArrayList<>();
        PrevisStudioV2.ArtifactPublisher publisher = (title, html) -> {
            published.add(html);
            return new JSONObject().put("id", "art-" + published.size()).put("version", 1).put("title", title);
        };

        PrevisStudioV2 previs = new PrevisStudioV2(project, bus, publisher);
        StoryboardExporterV2 storyboard = new StoryboardExporterV2(previs, publisher, bus);
        CutlistStudioV2 cutlist = new CutlistStudioV2(project, previs, publisher, bus);
        OfflineAudioRendererV2 audio = new OfflineAudioRendererV2(project, previs, publisher, bus);
        ProductionPipelineV2 pipeline = new ProductionPipelineV2(project, previs, spatial, publisher, bus);
        pipeline.attachMasterStages(storyboard, cutlist, audio);
        previs.registerTools(reg);
        cutlist.registerTools(reg);
        audio.registerTools(reg);
        pipeline.registerTools(reg);

        // 1. Create sci-fi-corridor (14m x 6m) and edit shot 0 dialogue/foley via previs.update
        JSONObject created = previs.create(new JSONObject()
            .put("title", "Edited Corridor Cut")
            .put("template", "sci-fi-corridor")
            .put("aspect", "2.39:1"));
        JSONObject proj = created.getJSONObject("project");
        String pid = proj.getString("projectId");
        JSONArray shots = new JSONArray(proj.getJSONArray("shots").toString());
        shots.getJSONObject(0).put("dialogue", "Custom director line preserved!");
        shots.getJSONObject(0).put("foley", "door_slam");
        previs.update(new JSONObject().put("projectId", pid).put("shots", shots));
        assertEquals(1, previs.list().getJSONArray("projects").length());

        // 2. Run 8-stage pipeline on the existing edited projectId with stereoAudio=true
        JSONObject call = reg.execute("pipeline.run", new JSONObject()
            .put("projectId", pid)
            .put("recipe", "story-short")
            .put("generatePlayable", true)
            .put("includeFullBundle", true)
            .put("stereoAudio", true)
            .put("openHub", true), false, null);
        assertEquals("ok", call.getString("status"));
        JSONObject out = call.getJSONObject("result");
        JSONObject pipe = out.getJSONObject("pipeline");

        // Must NOT create a duplicate project!
        assertEquals(1, previs.list().getJSONArray("projects").length());
        JSONArray stages = pipe.getJSONArray("stages");
        assertEquals(8, stages.length());
        assertTrue(stages.getJSONObject(1).getBoolean("reusedProject"));
        assertEquals(14.0, stages.getJSONObject(2).getDouble("widthM"), 0.01);
        assertEquals(6.0, stages.getJSONObject(2).getDouble("depthM"), 0.01);

        // Stage 7 stereo WAV SHA-256 MUST equal Stage 8 bundle foley-mix.wav SHA-256!
        String stage7Sha = stages.getJSONObject(6).getString("wavSha256");
        assertEquals(2, stages.getJSONObject(6).getInt("channels"));
        JSONObject bundle = out.getJSONObject("bundle");
        assertEquals(2, bundle.getInt("audioChannels"));
        String bundleWavSha = bundle.getJSONObject("files").getJSONObject("foley-mix.wav").getString("sha256");
        assertEquals("Stage 7 stereo WAV and Stage 8 bundle foley-mix.wav must match byte-for-byte", stage7Sha, bundleWavSha);

        // Stage 8 automatically produced a verified portable ZIP
        String zipPathStr = stages.getJSONObject(7).getString("zipPath");
        assertTrue(Files.isRegularFile(Path.of(zipPathStr)));
        assertEquals(64, stages.getJSONObject(7).getString("zipSha256").length());

        // Enriched pipeline.list() preserves hubArtifactId, bundleId, zipSha256, stagesCompleted
        JSONObject listed = pipeline.list().getJSONArray("pipelines").getJSONObject(0);
        assertEquals(8, listed.getInt("stagesCompleted"));
        assertFalse(listed.getString("hubArtifactId").isEmpty());
        assertFalse(listed.getString("bundleId").isEmpty());
        assertEquals(64, listed.getString("zipSha256").length());

        // Master Hub HTML has crisp spacing & Manifest & SHA-256 tab
        String hubHtml = published.get(published.size() - 1);
        assertTrue(hubHtml.contains("SHA-256 verified files"));
        assertTrue(hubHtml.contains("Manifest &amp; SHA-256"));
        assertTrue(hubHtml.contains("Portable .zip Archive"));

        // Playable game HTML matches Airlock Hatch as goal
        boolean foundPlayableGoalFix = published.stream().anyMatch(h -> h.contains("isGoalName") && h.contains("airlock"));
        assertTrue(foundPlayableGoalFix);
    }

    @Test
    public void portableZipAndBundleVerifierDetectCleanAndTamperedBundles() throws Exception {
        Path temp = Files.createTempDirectory("fraynix-phase23-zip-");
        Path project = temp.resolve("project");
        Files.createDirectories(project);

        EventStreamBus bus = new EventStreamBus();
        AgencyPermissionPolicy policy = new AgencyPermissionPolicy(project);
        ToolRegistryV2 reg = new ToolRegistryV2(policy, bus);
        PrevisStudioV2 previs = new PrevisStudioV2(project, bus, null);
        CutlistStudioV2 cutlist = new CutlistStudioV2(project, previs, null, bus);
        previs.registerTools(reg);
        cutlist.registerTools(reg);

        // 1. Export portable ZIP directly via ToolRegistryV2
        JSONObject zipCall = reg.execute("studio.exportZip", new JSONObject().put("recipe", "story-short").put("stereo", true), true, null);
        assertEquals("ok", zipCall.getString("status"));
        JSONObject z = zipCall.getJSONObject("result");
        assertTrue(z.getBoolean("ok"));
        assertTrue(z.getBoolean("verified"));
        assertEquals(11, z.getInt("entryCount"));
        assertEquals(64, z.getString("zipSha256").length());
        String bundleId = z.getString("bundleId");

        // Open ZIP with java.util.zip.ZipFile and verify all 11 entries
        Set<String> entryNames = new HashSet<>();
        try (ZipFile zf = new ZipFile(Path.of(z.getString("zipPath")).toFile())) {
            Enumeration<? extends ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                entryNames.add(e.getName());
                assertTrue("ZIP entry should be non-empty: " + e.getName(), e.getSize() > 0);
            }
        }
        assertEquals(11, entryNames.size());
        assertTrue(entryNames.contains(bundleId + "/manifest.json"));
        assertTrue(entryNames.contains(bundleId + "/assemble-blender.py"));
        assertTrue(entryNames.contains(bundleId + "/foley-mix.wav"));

        // 2. Verify clean bundle passes studio.verifyBundle
        JSONObject vClean = reg.execute("studio.verifyBundle", new JSONObject().put("bundleId", bundleId), false, null).getJSONObject("result");
        assertTrue(vClean.getBoolean("valid"));
        assertEquals(10, vClean.getInt("verifiedFiles"));
        assertEquals(0, vClean.getInt("failedFiles"));
        assertTrue(vClean.getBoolean("manifestDigestValid"));

        // 3. Tamper 1 byte in timeline.edl -> studio.verifyBundle MUST detect hash_mismatch and studio.exportZip MUST refuse!
        Path edlFile = project.resolve("runtime-v2").resolve("bundles").resolve(bundleId).resolve("timeline.edl");
        Files.writeString(edlFile, Files.readString(edlFile, StandardCharsets.UTF_8) + "\n# TAMPERED", StandardCharsets.UTF_8);

        JSONObject vTampered = reg.execute("studio.verifyBundle", new JSONObject().put("bundleId", bundleId), false, null).getJSONObject("result");
        assertFalse(vTampered.getBoolean("valid"));
        assertEquals(1, vTampered.getInt("failedFiles"));
        assertTrue(vTampered.getJSONArray("results").toString().contains("\"hash_mismatch\""));

        try {
            cutlist.exportZip(new JSONObject().put("bundleId", bundleId));
            fail("Expected studio.exportZip to refuse tampered bundle");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("Refused to package tampered"));
        }
    }

    @Test
    public void agentRouterIncludesZipAndVerifyWithin32ToolCap() throws Exception {
        Path temp = Files.createTempDirectory("fraynix-phase23-router-");
        Path project = temp.resolve("project");
        Files.createDirectories(project);
        EventStreamBus bus = new EventStreamBus();
        AgencyPermissionPolicy policy = new AgencyPermissionPolicy(project);
        ToolRegistryV2 reg = new ToolRegistryV2(policy, bus);
        for (String n : List.of(
            "tools.search", "workspace.summary", "agent.delegate", "agent.team",
            "fs.list", "fs.read", "fs.search", "fs.write", "fs.patch",
            "git.status", "git.diff", "shell.exec", "rag.query", "memory.remember", "memory.recall",
            "previs.create", "previs.update", "previs.reangle", "storyboard.generate",
            "cutlist.compile", "audio.renderWav", "pipeline.run", "studio.exportBundle",
            "studio.exportZip", "studio.verifyBundle", "studio.dispatchBundle",
            "env.inspect", "env.createRoom", "env.floorplanCut", "nomad.status", "nomad.kiwixSearch",
            "nomad.qdrantSearch", "browser.v2.navigate", "canvas.v2.write", "vision.v2.capture"
        )) {
            reg.register(new ToolRegistryV2.ToolSpec(n, "test", "stub " + n,
                AgencyPermissionPolicy.RiskTier.READ_ONLY, new JSONObject("{\"type\":\"object\",\"properties\":{}}"), a -> new JSONObject().put("ok", true)));
        }
        AgentRuntimeV2 rt = new AgentRuntimeV2(project, reg, policy, bus, null, () -> new JSONObject());
        JSONArray tools = rt.selectModelToolsForGoal("verify bundle integrity and export portable zip archive", Set.of());
        assertTrue("Expected <= 32 tools, got " + tools.length(), tools.length() <= 32);
        String s = tools.toString();
        assertTrue(s.contains("\"studio_exportZip\""));
        assertTrue(s.contains("\"studio_verifyBundle\""));
    }
}
