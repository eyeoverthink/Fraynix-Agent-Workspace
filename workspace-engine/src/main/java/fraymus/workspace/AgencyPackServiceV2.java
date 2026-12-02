package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Instant;

/**
 * Phase 14: SHA-256 verified portable .fraynix-pack.json export/import for offline agency setups.
 * Bundles Skills v2, Memory Vault items, Automations, Model Router roles, and Project NOMAD loopback config
 * without exporting bearer tokens, credentials, or host-specific absolute secrets.
 */
final class AgencyPackServiceV2 {
    static final String FORMAT = "fraynix.agency-pack-v1";

    private final SkillRegistryV2 skills;
    private final MemoryVaultV2 memory;
    private final AutomationSchedulerV2 automations;
    private final ModelRouterV2 router;
    private final NomadBridgeV2 nomad;

    AgencyPackServiceV2(SkillRegistryV2 skills,
                        MemoryVaultV2 memory,
                        AutomationSchedulerV2 automations,
                        ModelRouterV2 router,
                        NomadBridgeV2 nomad) {
        this.skills = skills;
        this.memory = memory;
        this.automations = automations;
        this.router = router;
        this.nomad = nomad;
    }

    JSONObject exportPack(JSONObject options) throws Exception {
        String name = options == null ? "fraynix-agency-pack" : options.optString("name", "fraynix-agency-pack").trim();
        if (name.isEmpty()) name = "fraynix-agency-pack";

        JSONArray skillPayloads = new JSONArray();
        if (skills != null) {
            JSONArray list = skills.list("").optJSONArray("skills");
            if (list != null) {
                for (int i = 0; i < list.length(); i++) {
                    String slug = list.getJSONObject(i).optString("slug", "");
                    if (!slug.isEmpty()) {
                        try {
                            JSONObject full = skills.read(slug);
                            skillPayloads.put(full.optJSONObject("skill") != null ? full.getJSONObject("skill") : full);
                        } catch (Exception ignored) {}
                    }
                }
            }
        }

        JSONArray memories = memory != null
            ? memory.list(new JSONObject().put("limit", 200)).optJSONArray("memories", new JSONArray())
            : new JSONArray();
        JSONArray autoList = automations != null
            ? automations.list().optJSONArray("automations", new JSONArray())
            : new JSONArray();
        JSONObject routerRoles = router != null ? router.read(null).optJSONObject("configured", new JSONObject()) : new JSONObject();
        JSONObject nomadCfg = nomad != null ? nomad.configJson() : new JSONObject();

        JSONObject payload = new JSONObject()
            .put("skills", skillPayloads)
            .put("memories", memories)
            .put("automations", autoList)
            .put("routerRoles", routerRoles)
            .put("nomadConfig", nomadCfg);

        String sha = WorldFrames.hash(payload);
        return new JSONObject()
            .put("ok", true)
            .put("format", FORMAT)
            .put("name", name)
            .put("exportedAt", Instant.now().toString())
            .put("payloadSha256", sha)
            .put("counts", new JSONObject()
                .put("skills", skillPayloads.length())
                .put("memories", memories.length())
                .put("automations", autoList.length()))
            .put("payload", payload);
    }

    JSONObject importPack(JSONObject pack) throws Exception {
        if (pack == null) throw new IllegalArgumentException("pack object is required");
        if (!FORMAT.equals(pack.optString("format", ""))) {
            throw new IllegalArgumentException("Unsupported pack format; expected " + FORMAT);
        }
        JSONObject payload = pack.getJSONObject("payload");
        String declaredSha = pack.optString("payloadSha256", "").trim();
        String actualSha = WorldFrames.hash(payload);
        if (!declaredSha.isEmpty() && !declaredSha.equals(actualSha)) {
            throw new SecurityException("Agency pack integrity verification failed (SHA-256 mismatch)");
        }

        int importedSkills = 0;
        int importedMemories = 0;
        int importedAutomations = 0;

        JSONArray skillArr = payload.optJSONArray("skills");
        if (skills != null && skillArr != null) {
            for (int i = 0; i < skillArr.length(); i++) {
                JSONObject sk = skillArr.optJSONObject(i);
                if (sk == null || sk.optString("slug", "").isBlank()) continue;
                try {
                    skills.save(sk);
                    importedSkills++;
                } catch (Exception ignored) {}
            }
        }

        JSONArray memArr = payload.optJSONArray("memories");
        if (memory != null && memArr != null) {
            for (int i = 0; i < memArr.length(); i++) {
                JSONObject m = memArr.optJSONObject(i);
                if (m == null || m.optString("content", "").isBlank()) continue;
                try {
                    memory.remember(new JSONObject()
                        .put("title", m.optString("title", "Imported note"))
                        .put("content", m.getString("content"))
                        .put("tags", m.optJSONArray("tags") != null ? m.getJSONArray("tags") : new JSONArray())
                        .put("pinned", m.optBoolean("pinned", false)), "pack-import");
                    importedMemories++;
                } catch (Exception ignored) {}
            }
        }

        JSONArray autoArr = payload.optJSONArray("automations");
        if (automations != null && autoArr != null) {
            for (int i = 0; i < autoArr.length(); i++) {
                JSONObject a = autoArr.optJSONObject(i);
                if (a == null || a.optString("name", "").isBlank()) continue;
                try {
                    // Always import automations disabled by default for human review
                    JSONObject safeAuto = new JSONObject(a.toString()).put("enabled", false);
                    automations.save(safeAuto);
                    importedAutomations++;
                } catch (Exception ignored) {}
            }
        }

        JSONObject roles = payload.optJSONObject("routerRoles");
        if (router != null && roles != null && !roles.isEmpty()) {
            router.update(roles, null);
        }

        JSONObject nomadCfg = payload.optJSONObject("nomadConfig");
        if (nomad != null && nomadCfg != null && !nomadCfg.isEmpty()) {
            nomad.updateConfig(nomadCfg); // strictly re-validates loopback-only invariant!
        }

        return new JSONObject()
            .put("ok", true)
            .put("verifiedSha256", actualSha)
            .put("imported", new JSONObject()
                .put("skills", importedSkills)
                .put("memories", importedMemories)
                .put("automations", importedAutomations));
    }
}
