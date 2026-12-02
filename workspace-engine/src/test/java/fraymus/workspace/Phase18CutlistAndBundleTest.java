package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

/**
 * Phase 18 regression suite:
 *  - Persistent previs.update blocking & prop edits round-tripping to disk
 *  - Offline NLE Animatic & Multi-Track Cutlist Studio (cutlist.compile) with 24fps SMPTE + CMX 3600 EDL
 *  - SHA-256 signed Multi-Studio & Project NOMAD offline production bundle packager (studio.exportBundle, studio.listBundles)
 */
public class Phase18CutlistAndBundleTest {

    @Test
    public void previsUpdatePersistsEditsAndCutlistBundleExportWorksOffline() throws Exception {
        Path temp = Files.createTempDirectory("fraynix-phase18-");
        Path project = temp.resolve("project");
        Files.createDirectories(project);

        EventStreamBus bus = new EventStreamBus();
        AgencyPermissionPolicy policy = new AgencyPermissionPolicy(project);
        ToolRegistryV2 reg = new ToolRegistryV2(policy, bus);

        List<String> publishedHtml = new ArrayList<>();
        PrevisStudioV2.ArtifactPublisher publisher = (title, html) -> {
            publishedHtml.add(html);
            return new JSONObject().put("id", "art-" + publishedHtml.size()).put("version", 1).put("title", title);
        };

        PrevisStudioV2 previs = new PrevisStudioV2(project, bus, publisher);
        CutlistStudioV2 cutlist = new CutlistStudioV2(project, previs, publisher, bus);
        previs.registerTools(reg);
        cutlist.registerTools(reg);

        // 1. Create previs via ToolRegistryV2 & verify Export JSON button exists in live HTML
        JSONObject pvCall = reg.execute("previs.create", new JSONObject()
            .put("title", "Orbital Harbor Heist")
            .put("genre", "film")
            .put("aspect", "16:9")
            .put("renderTier", "480p_proxy"), false, null);
        assertEquals("ok", pvCall.getString("status"));
        JSONObject created = pvCall.getJSONObject("result");
        String pid = created.getJSONObject("project").getString("projectId");
        assertTrue(publishedHtml.get(0).contains("btn-export-json"));

        // 2. Persist updated blocking via previs.update (simulating dragged S/E waypoints & extra prop)
        JSONObject proj = created.getJSONObject("project");
        JSONObject env = new JSONObject(proj.getJSONObject("environment").toString());
        env.getJSONArray("props").put(new JSONObject()
            .put("name", "Laser Gate").put("x", 6.0).put("z", 4.0).put("w", 1.0).put("h", 2.2).put("d", 0.4).put("color", "#f43f5e"));
        JSONArray shots = new JSONArray(proj.getJSONArray("shots").toString());
        shots.getJSONObject(0).put("durationSec", 4.5);
        JSONObject updCall = reg.execute("previs.update", new JSONObject()
            .put("projectId", pid)
            .put("environment", env)
            .put("shots", shots), false, null);
        assertEquals("ok", updCall.getString("status"));
        JSONObject updated = updCall.getJSONObject("result");
        assertTrue(updated.getBoolean("ok"));
        JSONObject reloaded = previs.read(pid).getJSONObject("project");
        assertEquals(4, reloaded.getJSONObject("environment").getJSONArray("props").length());
        assertEquals(4.5, reloaded.getJSONArray("shots").getJSONObject(0).getDouble("durationSec"), 0.01);

        // 3. Compile 24fps NLE Cutlist via ToolRegistryV2 & verify CMX 3600 EDL + HTML animatic studio
        JSONObject compCall = reg.execute("cutlist.compile", new JSONObject()
            .put("projectId", pid)
            .put("recipe", "story-short")
            .put("fps", 24), false, null);
        assertEquals("ok", compCall.getString("status"));
        JSONObject compiled = compCall.getJSONObject("result");
        assertTrue(compiled.getBoolean("ok"));
        assertEquals(24, compiled.getInt("fps"));
        assertEquals(3, compiled.getInt("shotCount"));
        assertEquals(15.5, compiled.getDouble("totalSec"), 0.01);
        String edl = compiled.getString("edl");
        assertTrue(edl.contains("TITLE: ORBITAL HARBOR HEIST"));
        assertTrue(edl.contains("FCM: NON-DROP FRAME"));
        assertTrue(edl.contains("01:00:00:00"));
        assertTrue(edl.contains("01:00:04:12")); // 4.5s at 24fps = 04:12
        String cutHtml = publishedHtml.get(publishedHtml.size() - 1);
        assertTrue(cutHtml.contains("Offline NLE Animatic"));
        assertTrue(cutHtml.contains("Export CMX 3600 .edl"));
        assertTrue(cutHtml.contains("triggerFoley"));

        // 4. Export SHA-256 signed Multi-Studio & Project NOMAD bundle via ToolRegistryV2
        JSONObject expCall = reg.execute("studio.exportBundle", new JSONObject()
            .put("projectId", pid)
            .put("recipe", "story-short"), true, null);
        assertEquals("ok", expCall.getString("status"));
        JSONObject exported = expCall.getJSONObject("result");
        assertTrue(exported.getBoolean("ok"));
        JSONObject bundle = exported.getJSONObject("bundle");
        assertEquals(CutlistStudioV2.BUNDLE_FORMAT, bundle.getString("format"));
        assertEquals(64, bundle.getString("bundleSha256").length());
        Path bundleDir = Path.of(bundle.getString("bundleDir"));
        for (String fname : List.of("previs.json", "storyboard.html", "cutlist.html", "timeline.edl", "video-studio-recipe.json", "nomad-production-bible.md", "manifest.json")) {
            assertTrue("Missing bundle file: " + fname, Files.isRegularFile(bundleDir.resolve(fname)));
        }
        String bible = Files.readString(bundleDir.resolve("nomad-production-bible.md"));
        assertTrue(bible.contains("# Production Bible — Orbital Harbor Heist"));
        assertTrue(bible.contains("CMX 3600"));

        // 5. Verify bundle appears in studio.listBundles via ToolRegistryV2
        JSONObject listCall = reg.execute("studio.listBundles", new JSONObject(), false, null);
        assertEquals("ok", listCall.getString("status"));
        JSONObject listed = listCall.getJSONObject("result");
        assertEquals(1, listed.getInt("count"));
        assertEquals(bundle.getString("bundleId"), listed.getJSONArray("bundles").getJSONObject(0).getString("bundleId"));
    }
}
