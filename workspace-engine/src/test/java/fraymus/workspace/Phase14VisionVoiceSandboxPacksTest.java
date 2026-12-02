package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.*;

public class Phase14VisionVoiceSandboxPacksTest {

    @Test
    public void visionPixelDiffDetectsExactChangeBoundingBox() throws Exception {
        byte[] a = solidPng(40, 40, Color.BLACK, false);
        byte[] b = solidPng(40, 40, Color.BLACK, true);
        JSONObject same = DesktopBridgeV2.computePixelDiff(a, a);
        assertFalse(same.getBoolean("changed"));
        assertEquals(0L, same.getLong("changedPixels"));

        JSONObject diff = DesktopBridgeV2.computePixelDiff(a, b);
        assertTrue(diff.getBoolean("changed"));
        assertEquals(100L, diff.getLong("changedPixels")); // 10x10 red square
        JSONObject box = diff.getJSONObject("changedBox");
        assertEquals(10, box.getInt("x"));
        assertEquals(12, box.getInt("y"));
        assertEquals(10, box.getInt("w"));
        assertEquals(10, box.getInt("h"));
    }

    @Test
    public void trustProfilesAndOfflineVoiceStatusAndSignedAgencyPackRoundTrip() throws Exception {
        Path temp = Files.createTempDirectory("fraynix-phase14-");
        Path projA = temp.resolve("projA");
        Path projB = temp.resolve("projB");
        Files.createDirectories(projA);
        Files.createDirectories(projB);

        // 1. Trust profiles
        AgencyPermissionPolicy policy = new AgencyPermissionPolicy(projA);
        policy.update(new JSONObject().put("trustProfile", "read_only"));
        assertEquals("auto", policy.decisionFor("fs.read", "workspace-fs", AgencyPermissionPolicy.RiskTier.READ_ONLY));
        assertEquals("deny", policy.decisionFor("fs.write", "workspace-fs", AgencyPermissionPolicy.RiskTier.WORKSPACE_WRITE));
        assertEquals("deny", policy.decisionFor("shell.exec", "shell", AgencyPermissionPolicy.RiskTier.EXECUTION));

        policy.update(new JSONObject().put("trustProfile", "autonomous_sandbox"));
        assertEquals("auto", policy.decisionFor("fs.write", "workspace-fs", AgencyPermissionPolicy.RiskTier.WORKSPACE_WRITE));
        assertEquals("approve", policy.decisionFor("shell.exec", "shell", AgencyPermissionPolicy.RiskTier.EXECUTION));

        // 2. Offline voice backend detection
        LocalVoiceServiceV2 voice = new LocalVoiceServiceV2(projA, policy);
        JSONObject vStatus = voice.status();
        assertTrue(vStatus.getBoolean("ok"));
        assertTrue(vStatus.getBoolean("offline"));

        // 3. Signed .fraynix-pack export & verified import into fresh project B
        EventStreamBus busA = new EventStreamBus();
        ToolRegistryV2 regA = new ToolRegistryV2(policy, busA);
        SkillRegistryV2 skillsA = new SkillRegistryV2(projA, regA, busA);
        skillsA.save(new JSONObject()
            .put("slug", "nomad-briefing")
            .put("name", "NOMAD Briefing")
            .put("kind", "playbook")
            .put("description", "Summarize offline NOMAD findings")
            .put("instructions", "Query nomad.kiwixSearch and cite sources."));
        MemoryVaultV2 memA = new MemoryVaultV2(projA, null, busA);
        memA.remember(new JSONObject().put("title", "Base Power").put("content", "48V LiFePO4 bank").put("pinned", true), "user");
        ModelRouterV2 routerA = new ModelRouterV2(projA);
        routerA.update(new JSONObject().put("planner", "qwen3:32b").put("coder", "qwen3:14b"), null);
        NomadBridgeV2 nomadA = new NomadBridgeV2(projA, null);
        nomadA.updateConfig(new JSONObject().put("kiwixUrl", "http://127.0.0.1:8091"));

        AgencyPackServiceV2 packSvcA = new AgencyPackServiceV2(skillsA, memA, null, routerA, nomadA);
        JSONObject exported = packSvcA.exportPack(new JSONObject().put("name", "nomad-kit"));
        assertEquals(AgencyPackServiceV2.FORMAT, exported.getString("format"));
        assertTrue(exported.getString("payloadSha256").matches("[a-f0-9]{64}"));

        // Tampered pack must be rejected
        JSONObject tampered = new JSONObject(exported.toString());
        tampered.getJSONObject("payload").getJSONObject("routerRoles").put("planner", "tampered:model");
        EventStreamBus busB = new EventStreamBus();
        AgencyPermissionPolicy polB = new AgencyPermissionPolicy(projB);
        ToolRegistryV2 regB = new ToolRegistryV2(polB, busB);
        SkillRegistryV2 skillsB = new SkillRegistryV2(projB, regB, busB);
        MemoryVaultV2 memB = new MemoryVaultV2(projB, null, busB);
        ModelRouterV2 routerB = new ModelRouterV2(projB);
        NomadBridgeV2 nomadB = new NomadBridgeV2(projB, null);
        AgencyPackServiceV2 packSvcB = new AgencyPackServiceV2(skillsB, memB, null, routerB, nomadB);

        try {
            packSvcB.importPack(tampered);
            fail("Tampered .fraynix-pack must be rejected");
        } catch (SecurityException expected) {}

        // Clean pack imports into projB cleanly
        JSONObject imported = packSvcB.importPack(exported);
        assertTrue(imported.getBoolean("ok"));
        assertTrue(imported.getJSONObject("imported").getInt("skills") >= 1);
        assertEquals("NOMAD Briefing", skillsB.read("nomad-briefing").getString("name"));
        assertEquals(1, imported.getJSONObject("imported").getInt("memories"));
        assertEquals("qwen3:32b", routerB.read(null).getJSONObject("configured").getString("planner"));
        assertEquals("http://127.0.0.1:8091", nomadB.configJson().getString("kiwixUrl"));
    }

    private static byte[] solidPng(int w, int h, Color bg, boolean drawSquare) throws Exception {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(bg);
        g.fillRect(0, 0, w, h);
        if (drawSquare) {
            g.setColor(Color.RED);
            g.fillRect(10, 12, 10, 10);
        }
        g.dispose();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(img, "png", baos);
        return baos.toByteArray();
    }
}
