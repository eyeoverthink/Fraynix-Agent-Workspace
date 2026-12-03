package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.Assert.*;

/**
 * Phase 24 regression suite:
 *  - Portable ZIP round-trip: exportZip on workspace A -> importZip on fresh workspace B ->
 *    verifies all 10 files + canonical manifest SHA-256 and restores editable Previs project on Canvas.
 *  - Security guards: importZip strictly refuses tampered ZIP entries AND zip-slip ("../evil.txt") entries.
 *  - Offline Visual Scene & Cutlist Diff Comparator (studio.compareProjects): computes prop additions,
 *    duration/camera/foley/blocking waypoint deltas, canonical diffSha256, and Dual-Layer HTML overlay.
 *  - Agent intent routing stays <= 32 tools and includes studio_importZip & studio_compareProjects.
 */
public class Phase24ImportZipAndDiffTest {

    @Test
    public void portableZipRoundTripAcrossFreshWorkspaceAndRejectsTamperingAndZipSlip() throws Exception {
        // Workspace A: create & export verified portable ZIP
        Path dirA = Files.createTempDirectory("fraynix-phase24-wsA-");
        PrevisStudioV2 previsA = new PrevisStudioV2(dirA, null, null);
        CutlistStudioV2 cutlistA = new CutlistStudioV2(dirA, previsA, null, null);
        JSONObject created = previsA.create(new JSONObject()
            .put("title", "Cross-Machine Heist")
            .put("template", "sci-fi-corridor")
            .put("aspect", "2.39:1"));
        String pidA = created.getJSONObject("project").getString("projectId");
        JSONObject exportedZip = cutlistA.exportZip(new JSONObject()
            .put("projectId", pidA)
            .put("recipe", "story-short")
            .put("stereo", true));
        Path zipPath = Path.of(exportedZip.getString("zipPath"));
        assertTrue(Files.isRegularFile(zipPath));

        // Workspace B (brand-new clean machine): import the portable ZIP via ToolRegistryV2
        Path dirB = Files.createTempDirectory("fraynix-phase24-wsB-");
        EventStreamBus busB = new EventStreamBus();
        AgencyPermissionPolicy polB = new AgencyPermissionPolicy(dirB);
        ToolRegistryV2 regB = new ToolRegistryV2(polB, busB);
        List<String> publishedB = new ArrayList<>();
        PrevisStudioV2.ArtifactPublisher pubB = (title, html) -> {
            publishedB.add(html);
            return new JSONObject().put("id", "artB-" + publishedB.size()).put("version", 1).put("title", title);
        };
        PrevisStudioV2 previsB = new PrevisStudioV2(dirB, busB, pubB);
        CutlistStudioV2 cutlistB = new CutlistStudioV2(dirB, previsB, pubB, busB);
        previsB.registerTools(regB);
        cutlistB.registerTools(regB);

        JSONObject impCall = regB.execute("studio.importZip", new JSONObject()
            .put("zipPath", zipPath.toAbsolutePath().toString())
            .put("restorePrevis", true), true, null);
        assertEquals("ok", impCall.getString("status"));
        JSONObject imp = impCall.getJSONObject("result");
        assertTrue(imp.getBoolean("verified"));
        assertEquals("Cross-Machine Heist", imp.getString("title"));
        assertEquals(10, imp.getInt("verifiedFiles"));
        assertEquals(1, previsB.list().getJSONArray("projects").length());
        assertEquals("Cross-Machine Heist", imp.getJSONObject("project").getString("title"));
        assertEquals(1, publishedB.size());

        // Imported bundle passes studio.verifyBundle on Workspace B!
        JSONObject verB = cutlistB.verifyBundle(new JSONObject().put("bundleId", imp.getString("bundleId")));
        assertTrue(verB.getBoolean("valid"));
        assertEquals(0, verB.getInt("failedFiles"));

        // Security Test 1: Craft a zip-slip archive and verify importZip refuses it
        Path zipSlipPath = dirB.resolve("evil-slip.zip");
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(zipSlipPath), StandardCharsets.UTF_8)) {
            zos.putNextEntry(new ZipEntry("../escape.txt"));
            zos.write("pwned".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        try {
            cutlistB.importZip(new JSONObject().put("zipPath", zipSlipPath.toString()));
            fail("Expected zip-slip archive to be refused");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("zip-slip"));
        }

        // Security Test 2: Craft a tampered archive (modify 1 byte in timeline.edl inside ZIP) and verify importZip refuses it
        Path tamperedZip = dirB.resolve("tampered.zip");
        try (var zf = new java.util.zip.ZipFile(zipPath.toFile());
             ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(tamperedZip), StandardCharsets.UTF_8)) {
            var en = zf.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                byte[] data = zf.getInputStream(e).readAllBytes();
                if (e.getName().endsWith("/timeline.edl")) {
                    data = (new String(data, StandardCharsets.UTF_8) + "\nTAMPER").getBytes(StandardCharsets.UTF_8);
                }
                zos.putNextEntry(new ZipEntry(e.getName()));
                zos.write(data);
                zos.closeEntry();
            }
        }
        try {
            cutlistB.importZip(new JSONObject().put("zipPath", tamperedZip.toString()));
            fail("Expected tampered ZIP archive to be refused");
        } catch (IllegalStateException expected) {
            assertTrue(expected.getMessage().contains("Tampered ZIP"));
        }
    }

    @Test
    public void visualSceneDiffComputesExactDeltasAndPublishesOverlayDashboard() throws Exception {
        Path temp = Files.createTempDirectory("fraynix-phase24-diff-");
        EventStreamBus bus = new EventStreamBus();
        AgencyPermissionPolicy pol = new AgencyPermissionPolicy(temp);
        ToolRegistryV2 reg = new ToolRegistryV2(pol, bus);
        List<String> published = new ArrayList<>();
        PrevisStudioV2.ArtifactPublisher pub = (title, html) -> {
            published.add(html);
            return new JSONObject().put("id", "diff-" + published.size()).put("version", 1).put("title", title);
        };
        PrevisStudioV2 previs = new PrevisStudioV2(temp, bus, pub);
        ProductionDiffV2 diffSvc = new ProductionDiffV2(previs, pub, bus);
        previs.registerTools(reg);
        diffSvc.registerTools(reg);

        // Baseline A
        JSONObject resA = previs.create(new JSONObject()
            .put("title", "Harbor Chase v1")
            .put("template", "market-chase"));
        JSONObject projA = resA.getJSONObject("project");
        String idA = projA.getString("projectId");

        // Revision B: add prop, change Shot 1 duration + camera + foley + waypoint coordinates
        JSONObject envB = new JSONObject(projA.getJSONObject("environment").toString());
        envB.getJSONArray("props").put(new JSONObject()
            .put("name", "Laser Gate").put("x", 5.8).put("z", 4.0).put("w", 1.2).put("h", 2.0).put("d", 0.5).put("color", "#f43f5e"));
        JSONArray shotsB = new JSONArray(projA.getJSONArray("shots").toString());
        shotsB.getJSONObject(0)
            .put("durationSec", 7.5)
            .put("camera", "actor_a_pov")
            .put("foley", "door_slam");
        shotsB.getJSONObject(0).getJSONArray("actorMoves").getJSONObject(0)
            .put("to", new JSONArray().put(6.2).put(2.8)); // shifted +2.0m on X

        JSONObject resB = previs.create(new JSONObject()
            .put("title", "Harbor Chase v2 (Director Cut)")
            .put("environment", envB)
            .put("cast", projA.getJSONArray("cast"))
            .put("shots", shotsB));
        String idB = resB.getJSONObject("project").getString("projectId");

        JSONObject call = reg.execute("studio.compareProjects", new JSONObject()
            .put("projectIdA", idA)
            .put("projectIdB", idB), false, null);
        assertEquals("ok", call.getString("status"));
        JSONObject diff = call.getJSONObject("result").getJSONObject("diff");
        assertEquals(64, diff.getString("diffSha256").length());
        assertEquals(1, diff.getJSONObject("props").getJSONArray("added").length());
        assertEquals("Laser Gate", diff.getJSONObject("props").getJSONArray("added").getString(0));
        assertEquals(1.5, diff.getJSONObject("summary").getDouble("durationDeltaSec"), 0.01);
        JSONObject beat1 = diff.getJSONArray("beats").getJSONObject(0);
        assertEquals(2.0, beat1.getDouble("maxWaypointShiftM"), 0.05);
        String flags = beat1.getJSONArray("changes").toString();
        assertTrue(flags.contains("duration"));
        assertTrue(flags.contains("camera"));
        assertTrue(flags.contains("foley"));
        assertTrue(flags.contains("blocking"));

        String html = published.get(published.size() - 1);
        assertTrue(html.contains("Visual Production Diff"));
        assertTrue(html.contains("Dual-Layer Overhead Overlay"));
        assertTrue(html.contains("Laser Gate"));
        assertTrue(html.contains("Edition 317"));
    }

    @Test
    public void agentRouterIncludesImportZipAndCompareUnder32ToolCap() throws Exception {
        Path temp = Files.createTempDirectory("fraynix-phase24-router-");
        EventStreamBus bus = new EventStreamBus();
        AgencyPermissionPolicy pol = new AgencyPermissionPolicy(temp);
        ToolRegistryV2 reg = new ToolRegistryV2(pol, bus);
        for (String n : List.of(
            "tools.search", "workspace.summary", "agent.delegate", "agent.team",
            "fs.list", "fs.read", "fs.search", "fs.write", "fs.patch",
            "git.status", "git.diff", "shell.exec", "rag.query", "memory.remember", "memory.recall",
            "previs.create", "previs.update", "previs.reangle", "storyboard.generate",
            "cutlist.compile", "audio.renderWav", "pipeline.run", "studio.exportBundle",
            "studio.exportZip", "studio.importZip", "studio.verifyBundle", "studio.compareProjects", "studio.dispatchBundle",
            "env.inspect", "env.createRoom", "env.floorplanCut", "nomad.status", "nomad.kiwixSearch",
            "browser.v2.navigate", "canvas.v2.write", "vision.v2.capture"
        )) {
            reg.register(new ToolRegistryV2.ToolSpec(n, "test", "stub " + n,
                AgencyPermissionPolicy.RiskTier.READ_ONLY, new JSONObject("{\"type\":\"object\",\"properties\":{}}"), a -> new JSONObject().put("ok", true)));
        }
        AgentRuntimeV2 rt = new AgentRuntimeV2(temp, reg, pol, bus, null, () -> new JSONObject());
        JSONArray tools = rt.selectModelToolsForGoal("import zip archive and diff compare two movie scenes", Set.of());
        assertTrue("Expected <= 32 tools, got " + tools.length(), tools.length() <= 32);
        String s = tools.toString();
        assertTrue(s.contains("\"studio_importZip\""));
        assertTrue(s.contains("\"studio_compareProjects\""));
    }
}
