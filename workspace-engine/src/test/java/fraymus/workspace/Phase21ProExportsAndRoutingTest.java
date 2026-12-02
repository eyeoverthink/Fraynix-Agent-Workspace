package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.*;

/**
 * Phase 21 regression suite:
 *  - Pro offline multi-format exports in CutlistStudioV2: subtitles.srt, shotlist.csv, assemble-blender.py (24fps bpy keyframes + VSE wav)
 *  - Muxed Audio+Video WebM recorder (createMediaStreamDestination) + .srt button in NLE Cutlist HTML
 *  - Expanded 8-palette WAV synthesizer + stereo spatial panning option in OfflineAudioRendererV2
 *  - Intent-aware MAX_DIRECT_TOOLS (<= 32) routing in AgentRuntimeV2 preventing 63-tool prompt bloat on 8B-14B models
 */
public class Phase21ProExportsAndRoutingTest {

    @Test
    public void proBundleExportsSrtCsvBlenderAndMuxedCutlistRecorder() throws Exception {
        Path temp = Files.createTempDirectory("fraynix-phase21-");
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

        JSONObject created = previs.create(new JSONObject()
            .put("title", "Station Alpha Escape")
            .put("template", "sci-fi-corridor")
            .put("aspect", "2.39:1"));
        String pid = created.getJSONObject("project").getString("projectId");

        // 1. Cutlist HTML includes muxed WebM recorder & .srt export + all 8 foley palettes
        JSONObject cut = cutlist.compileCutlist(new JSONObject().put("projectId", pid).put("fps", 24));
        assertTrue(cut.getBoolean("ok"));
        String cutHtml = published.get(published.size() - 1);
        assertTrue(cutHtml.contains("createMediaStreamDestination"));
        assertTrue(cutHtml.contains("btn-rec-mux"));
        assertTrue(cutHtml.contains("btn-srt"));
        assertTrue(cutHtml.contains("alarm_klaxon"));
        assertTrue(cutHtml.contains("door_slam"));
        assertTrue(cutHtml.contains("rain_ambience"));
        assertTrue(cutHtml.contains("crowd_murmur"));

        // 2. Export SHA-256 bundle and verify subtitles.srt, shotlist.csv, and assemble-blender.py
        JSONObject exp = cutlist.exportBundle(new JSONObject().put("projectId", pid).put("recipe", "story-short"));
        JSONObject bundle = exp.getJSONObject("bundle");
        Path dir = Path.of(bundle.getString("bundleDir"));
        for (String f : List.of("previs.json", "storyboard.html", "cutlist.html", "timeline.edl", "subtitles.srt", "shotlist.csv", "assemble-blender.py", "foley-mix.wav", "video-studio-recipe.json", "nomad-production-bible.md", "manifest.json")) {
            assertTrue("Missing pro bundle file: " + f, Files.isRegularFile(dir.resolve(f)));
        }
        String srt = Files.readString(dir.resolve("subtitles.srt"), StandardCharsets.UTF_8);
        assertTrue(srt.contains("00:00:00,000 --> 00:00:05,000"));
        String csv = Files.readString(dir.resolve("shotlist.csv"), StandardCharsets.UTF_8);
        assertTrue(csv.startsWith("Beat,Title,Camera,StartSec,EndSec,DurationSec,RecIn,RecOut,Foley,Dialogue,Notes\n"));
        assertTrue(csv.contains("alarm_klaxon"));
        String bpy = Files.readString(dir.resolve("assemble-blender.py"), StandardCharsets.UTF_8);
        assertTrue(bpy.contains("import bpy"));
        assertTrue(bpy.contains("scene.render.fps = 24"));
        assertTrue(bpy.contains("keyframe_insert('location'"));
        assertTrue(bpy.contains("foley-mix.wav"));

        // 3. Stereo WAV stem option produces valid 2-channel RIFF/WAVE
        JSONObject stereoRes = audio.renderWav(new JSONObject().put("projectId", pid).put("stereo", true));
        assertTrue(stereoRes.getBoolean("ok"));
        assertEquals(2, stereoRes.getInt("channels"));
        byte[] wav = Files.readAllBytes(Path.of(stereoRes.getString("wavPath")));
        assertEquals("RIFF", new String(wav, 0, 4, StandardCharsets.US_ASCII));
        assertEquals(2, wav[22]); // NumChannels = 2 little-endian
    }

    @Test
    public void agentToolRouterEnforces32ToolCapAndRoutesCreativeAndNomadIntents() throws Exception {
        Path temp = Files.createTempDirectory("fraynix-phase21-router-");
        Path project = temp.resolve("project");
        Files.createDirectories(project);

        EventStreamBus bus = new EventStreamBus();
        AgencyPermissionPolicy policy = new AgencyPermissionPolicy(project);
        ToolRegistryV2 reg = new ToolRegistryV2(policy, bus);

        // Register 45 synthetic tools spanning core, creative, spatial, and nomad families
        List<String> names = List.of(
            "tools.search", "workspace.summary", "agent.delegate", "agent.parallel", "agent.team",
            "fs.list", "fs.read", "fs.search", "fs.write", "fs.patch", "fs.checkpoints", "fs.revert",
            "git.status", "git.diff", "shell.exec", "rag.status", "rag.index", "rag.query",
            "memory.remember", "memory.recall", "memory.list",
            "env.inspect", "env.createRoom", "env.floorplanCut", "env.samplesList",
            "previs.create", "previs.update", "previs.reangle", "storyboard.generate",
            "cutlist.compile", "audio.renderWav", "pipeline.run", "studio.exportBundle", "studio.dispatchBundle",
            "nomad.status", "nomad.kiwixSearch", "nomad.qdrantSearch", "studio.status", "videoStudio.render",
            "browser.v2.navigate", "browser.v2.observe", "canvas.v2.write", "canvas.v2.test", "vision.v2.capture",
            "skills.v2.list", "skills.v2.run"
        );
        for (String n : names) {
            reg.register(new ToolRegistryV2.ToolSpec(n, "test", "stub " + n,
                AgencyPermissionPolicy.RiskTier.READ_ONLY, new JSONObject("{\"type\":\"object\",\"properties\":{}}"), a -> new JSONObject().put("ok", true)));
        }

        AgentRuntimeV2 runtime = new AgentRuntimeV2(project, reg, policy, bus, null, () -> new JSONObject());

        // Default general goal stays <= 32 tools
        JSONArray generalTools = runtime.selectModelToolsForGoal("refactor the parser and run tests", Set.of());
        assertTrue("Expected <= 32 direct tools, got " + generalTools.length(), generalTools.length() <= 32);

        // Creative film goal stays <= 32 tools AND includes previs.create, cutlist.compile, audio.renderWav
        JSONArray filmTools = runtime.selectModelToolsForGoal("make a 3-shot previs movie with foley wav and blender script", Set.of());
        assertTrue("Expected <= 32 direct tools, got " + filmTools.length(), filmTools.length() <= 32);
        String filmStr = filmTools.toString();
        assertTrue(filmStr.contains("\"previs_create\""));
        assertTrue(filmStr.contains("\"cutlist_compile\""));
        assertTrue(filmStr.contains("\"audio_renderWav\""));

        // NOMAD research goal stays <= 32 tools AND includes nomad_kiwixSearch & nomad_qdrantSearch
        JSONArray nomadTools = runtime.selectModelToolsForGoal("search offline nomad kiwix articles and dispatch to video studio", Set.of());
        assertTrue("Expected <= 32 direct tools, got " + nomadTools.length(), nomadTools.length() <= 32);
        String nomadStr = nomadTools.toString();
        assertTrue(nomadStr.contains("\"nomad_kiwixSearch\""));
        assertTrue(nomadStr.contains("\"nomad_qdrantSearch\""));
    }
}
