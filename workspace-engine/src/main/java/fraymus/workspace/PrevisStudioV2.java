package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Phase 15: Offline 3D Pillar-Blockout Previs Studio for Movies, Shorts, Media, and Games.
 * Encodes proven AI filmmaking & previs tactics:
 *  - Intentionally clean pill/pillar-shaped actor silhouettes (avoiding messy over-detailed meshes)
 *  - Short 3-10s shot segments with locked spatial continuity
 *  - Multi-camera presets (Director, Actor A POV, Actor B POV, Overhead Route Map, 2x2 Quad Split)
 *  - 480p proxy-first framing verification before 1080p/4K master rendering
 *  - One-click POV re-angling of any existing shot beat
 * Compiles every project into a 100% offline, self-contained interactive HTML5 3D Previs Dashboard
 * saved directly to WorkspaceStore so it opens live on Fraynix's Creation Canvas.
 */
final class PrevisStudioV2 {
    static final String FORMAT = "fraynix.previs-v1";

    @FunctionalInterface
    interface ArtifactPublisher {
        JSONObject publishHtml(String title, String html) throws Exception;
    }

    private final Path previsDir;
    private final EventStreamBus eventBus;
    private final ArtifactPublisher artifactPublisher;

    PrevisStudioV2(Path project, EventStreamBus eventBus, ArtifactPublisher artifactPublisher) throws IOException {
        this.previsDir = project.resolve("runtime-v2").resolve("previs");
        Files.createDirectories(this.previsDir);
        this.eventBus = eventBus;
        this.artifactPublisher = artifactPublisher;
    }

    void registerTools(ToolRegistryV2 registry) {
        registry.register(new ToolRegistryV2.ToolSpec(
            "previs.create",
            "previs",
            "Create a structured multi-shot 3D pillar-blockout previs project (clean pill actors, short 4-10s beats, multi-angle cameras + 2x2 quad view) and publish its live interactive Previs Dashboard to the Creation Canvas.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("""
                {"type":"object","properties":{"title":{"type":"string"},"template":{"type":"string","enum":["market-chase","sci-fi-corridor","dialogue-two-shot","game-arena","explainer-stage"]},"genre":{"type":"string","description":"film, short, game, explainer, music-video"},"aspect":{"type":"string","enum":["16:9","9:16","2.39:1"]},"renderTier":{"type":"string","enum":["480p_proxy","1080p_master","4k_master"]},"environment":{"type":"object","description":"{widthM, depthM, label, props:[{name,x,z,w,h,d,color}]}"},"cast":{"type":"array","description":"[{id, name, color, heightM, role}]"},"shots":{"type":"array","description":"[{title, durationSec, camera, notes, actorMoves:[{actorId, from:[x,z], to:[x,z]}]}]"}},"required":["title"],"additionalProperties":false}
                """),
            this::create
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "previs.addShot",
            "previs",
            "Add a short 3-10s beat segment with camera angle and pillar-actor waypoints to an existing previs project and refresh the live canvas.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("""
                {"type":"object","properties":{"projectId":{"type":"string"},"title":{"type":"string"},"durationSec":{"type":"number","minimum":2,"maximum":12},"camera":{"type":"string","enum":["director","actor_a_pov","actor_b_pov","overhead","quad_2x2"]},"notes":{"type":"string"},"actorMoves":{"type":"array"}},"required":["projectId","title"],"additionalProperties":false}
                """),
            this::addShot
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "previs.reangle",
            "previs",
            "Remake an existing previs shot from a brand-new virtual camera POV (Tip 5) while keeping actor blocking and environment locked.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("""
                {"type":"object","properties":{"projectId":{"type":"string"},"shotIndex":{"type":"integer","minimum":0},"camera":{"type":"string","enum":["director","actor_a_pov","actor_b_pov","overhead","quad_2x2"]},"title":{"type":"string"}},"required":["projectId","shotIndex","camera"],"additionalProperties":false}
                """),
            this::reangleShot
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "previs.exportBrief",
            "previs",
            "Export a previs project into (1) a fraymus-video-studio cartoon-director / story-short recipe + cast sheet, (2) a 480p-first -> 1080p/4K shot manifest, and (3) a parametric room/game-level JSON.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("""
                {"type":"object","properties":{"projectId":{"type":"string"},"recipe":{"type":"string","description":"cartoon-director, story-short, explainer, 8bit, comic-strip"}},"required":["projectId"],"additionalProperties":false}
                """),
            this::exportBrief
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "previs.list",
            "previs",
            "List saved local 3D pillar-blockout previs projects.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("{\"type\":\"object\",\"properties\":{},\"additionalProperties\":false}"),
            args -> list()
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "previs.read",
            "previs",
            "Read a saved previs project's full shot list, cast sheet, and environment blocking.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("{\"type\":\"object\",\"properties\":{\"projectId\":{\"type\":\"string\"}},\"required\":[\"projectId\"],\"additionalProperties\":false}"),
            args -> read(args.getString("projectId"))
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "previs.update",
            "previs",
            "Persist updated blocking waypoints, added props, cast changes, or shot beats back into a saved previs project and refresh its live Creation Canvas.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("""
                {"type":"object","properties":{"projectId":{"type":"string"},"title":{"type":"string"},"environment":{"type":"object"},"cast":{"type":"array"},"shots":{"type":"array"}},"required":["projectId"],"additionalProperties":false}
                """),
            this::update
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "previs.delete",
            "previs",
            "Delete a saved local 3D pillar-blockout previs project by projectId.",
            AgencyPermissionPolicy.RiskTier.WORKSPACE_WRITE,
            new JSONObject("{\"type\":\"object\",\"properties\":{\"projectId\":{\"type\":\"string\"}},\"required\":[\"projectId\"],\"additionalProperties\":false}"),
            args -> delete(args.getString("projectId"))
        ));
    }

    JSONObject listTemplates() {
        JSONArray arr = new JSONArray()
            .put(new JSONObject().put("id", "market-chase").put("label", "Market Alley & Dock Chase").put("genre", "film"))
            .put(new JSONObject().put("id", "sci-fi-corridor").put("label", "Sci-Fi Airlock Corridor").put("genre", "film"))
            .put(new JSONObject().put("id", "dialogue-two-shot").put("label", "Two-Shot Cafe Dialogue").put("genre", "short"))
            .put(new JSONObject().put("id", "game-arena").put("label", "Tactical Game Vertical Slice Arena").put("genre", "game"))
            .put(new JSONObject().put("id", "explainer-stage").put("label", "Studio Explainer Stage").put("genre", "explainer"));
        return new JSONObject().put("templates", arr).put("count", arr.length());
    }

    synchronized JSONObject delete(String projectId) throws IOException {
        String safe = projectId == null ? "" : projectId.trim();
        if (!safe.matches("pv-[0-9]+-[a-f0-9]{6}")) throw new IllegalArgumentException("Invalid previs projectId: " + safe);
        Path p = previsDir.resolve(safe + ".json");
        boolean deleted = Files.deleteIfExists(p);
        if (!deleted) throw new IllegalArgumentException("Previs project not found: " + safe);
        if (eventBus != null) {
            eventBus.publish("agency.v2.previs", new JSONObject().put("action", "deleted").put("projectId", safe));
        }
        return new JSONObject().put("ok", true).put("deleted", true).put("projectId", safe);
    }

    private static JSONObject templateDefaults(String template) {
        String key = template == null ? "market-chase" : template.trim().toLowerCase(Locale.ROOT);
        return switch (key) {
            case "sci-fi-corridor" -> new JSONObject()
                .put("environment", new JSONObject()
                    .put("label", "Orbital Airlock Corridor").put("widthM", 14.0).put("depthM", 6.0)
                    .put("props", new JSONArray()
                        .put(new JSONObject().put("name", "Cryo Pod").put("x", 3.5).put("z", 1.5).put("w", 1.8).put("h", 2.1).put("d", 1.1).put("color", "#38bdf8"))
                        .put(new JSONObject().put("name", "Laser Barrier").put("x", 7.8).put("z", 3.0).put("w", 0.5).put("h", 2.3).put("d", 3.4).put("color", "#f43f5e"))
                        .put(new JSONObject().put("name", "Airlock Hatch").put("x", 12.6).put("z", 3.0).put("w", 1.4).put("h", 2.4).put("d", 2.6).put("color", "#22c55e"))))
                .put("cast", new JSONArray()
                    .put(new JSONObject().put("id", "actor_a").put("name", "Pilot").put("color", "#2dd4bf").put("heightM", 1.72).put("role", "protagonist"))
                    .put(new JSONObject().put("id", "actor_b").put("name", "Drone Guard").put("color", "#fb7185").put("heightM", 1.95).put("role", "pursuer")))
                .put("shots", new JSONArray()
                    .put(new JSONObject().put("title", "Shot 1 · Corridor Breach").put("durationSec", 5.0).put("camera", "director").put("foley", "alarm_klaxon")
                        .put("notes", "Pilot sprints past Cryo Pod while Drone Guard sweeps corridor.")
                        .put("actorMoves", new JSONArray()
                            .put(new JSONObject().put("actorId", "actor_a").put("from", new JSONArray().put(1.4).put(3.2)).put("to", new JSONArray().put(6.4).put(3.1)))
                            .put(new JSONObject().put("actorId", "actor_b").put("from", new JSONArray().put(2.2).put(4.8)).put("to", new JSONArray().put(5.2).put(4.0)))))
                    .put(new JSONObject().put("title", "Shot 2 · Laser Barrier Dash").put("durationSec", 4.5).put("camera", "actor_a_pov").put("foley", "whoosh_pass")
                        .put("notes", "Tight Pilot POV ducking past the crimson Laser Barrier.")
                        .put("actorMoves", new JSONArray()
                            .put(new JSONObject().put("actorId", "actor_a").put("from", new JSONArray().put(6.4).put(3.1)).put("to", new JSONArray().put(10.6).put(3.0)))
                            .put(new JSONObject().put("actorId", "actor_b").put("from", new JSONArray().put(5.2).put(4.0)).put("to", new JSONArray().put(8.8).put(3.4)))))
                    .put(new JSONObject().put("title", "Shot 3 · Airlock Seal Quad").put("durationSec", 5.5).put("camera", "quad_2x2").put("foley", "door_slam")
                        .put("notes", "2x2 quad climax as Pilot slams the Airlock Hatch shut.")
                        .put("actorMoves", new JSONArray()
                            .put(new JSONObject().put("actorId", "actor_a").put("from", new JSONArray().put(10.6).put(3.0)).put("to", new JSONArray().put(12.2).put(3.0)))
                            .put(new JSONObject().put("actorId", "actor_b").put("from", new JSONArray().put(8.8).put(3.4)).put("to", new JSONArray().put(10.8).put(3.2))))));
            case "dialogue-two-shot" -> new JSONObject()
                .put("environment", new JSONObject()
                    .put("label", "Corner Cafe Booth").put("widthM", 9.0).put("depthM", 7.0)
                    .put("props", new JSONArray()
                        .put(new JSONObject().put("name", "Cafe Table").put("x", 4.5).put("z", 3.5).put("w", 1.8).put("h", 0.8).put("d", 1.1).put("color", "#b45309"))
                        .put(new JSONObject().put("name", "Window Counter").put("x", 4.5).put("z", 1.1).put("w", 5.4).put("h", 1.0).put("d", 0.7).put("color", "#0ea5e9"))))
                .put("cast", new JSONArray()
                    .put(new JSONObject().put("id", "actor_a").put("name", "Detective").put("color", "#38bdf8").put("heightM", 1.78).put("role", "lead"))
                    .put(new JSONObject().put("id", "actor_b").put("name", "Informant").put("color", "#f59e0b").put("heightM", 1.68).put("role", "witness")))
                .put("shots", new JSONArray()
                    .put(new JSONObject().put("title", "Shot 1 · Two-Shot Opening").put("durationSec", 6.0).put("camera", "director").put("foley", "rain_ambience")
                        .put("notes", "Detective slides folder across the Cafe Table while Informant leans in.")
                        .put("actorMoves", new JSONArray()
                            .put(new JSONObject().put("actorId", "actor_a").put("from", new JSONArray().put(3.3).put(3.5)).put("to", new JSONArray().put(3.5).put(3.5)))
                            .put(new JSONObject().put("actorId", "actor_b").put("from", new JSONArray().put(5.7).put(3.5)).put("to", new JSONArray().put(5.5).put(3.5)))))
                    .put(new JSONObject().put("title", "Shot 2 · Over-Shoulder Reveal").put("durationSec", 5.0).put("camera", "actor_a_pov").put("foley", "crowd_murmur")
                        .put("notes", "Informant whispers coordinates and stands up cautiously.")
                        .put("actorMoves", new JSONArray()
                            .put(new JSONObject().put("actorId", "actor_a").put("from", new JSONArray().put(3.5).put(3.5)).put("to", new JSONArray().put(3.5).put(3.5)))
                            .put(new JSONObject().put("actorId", "actor_b").put("from", new JSONArray().put(5.5).put(3.5)).put("to", new JSONArray().put(6.4).put(4.2))))));
            case "game-arena" -> new JSONObject()
                .put("environment", new JSONObject()
                    .put("label", "Tactical Cover Arena").put("widthM", 14.0).put("depthM", 10.0)
                    .put("props", new JSONArray()
                        .put(new JSONObject().put("name", "Cover Wall A").put("x", 4.2).put("z", 3.2).put("w", 2.2).put("h", 1.3).put("d", 0.7).put("color", "#64748b"))
                        .put(new JSONObject().put("name", "Cover Wall B").put("x", 8.2).put("z", 6.6).put("w", 2.2).put("h", 1.3).put("d", 0.7).put("color", "#64748b"))
                        .put(new JSONObject().put("name", "Extraction Pad").put("x", 12.2).put("z", 5.0).put("w", 2.2).put("h", 0.3).put("d", 2.8).put("color", "#10b981"))))
                .put("cast", new JSONArray()
                    .put(new JSONObject().put("id", "actor_a").put("name", "Player").put("color", "#2dd4bf").put("heightM", 1.75).put("role", "player"))
                    .put(new JSONObject().put("id", "actor_b").put("name", "Sentinel").put("color", "#f43f5e").put("heightM", 1.90).put("role", "enemy")))
                .put("shots", new JSONArray()
                    .put(new JSONObject().put("title", "Beat 1 · Spawn & Flank").put("durationSec", 5.0).put("camera", "overhead").put("foley", "footsteps_gravel")
                        .put("notes", "Player flanks left around Cover Wall A as Sentinel patrols center.")
                        .put("actorMoves", new JSONArray()
                            .put(new JSONObject().put("actorId", "actor_a").put("from", new JSONArray().put(1.5).put(5.0)).put("to", new JSONArray().put(5.5).put(2.2)))
                            .put(new JSONObject().put("actorId", "actor_b").put("from", new JSONArray().put(9.0).put(4.5)).put("to", new JSONArray().put(6.8).put(4.8)))))
                    .put(new JSONObject().put("title", "Beat 2 · Extraction Dash").put("durationSec", 5.5).put("camera", "quad_2x2").put("foley", "synth_pulse")
                        .put("notes", "Player sprints past Cover Wall B onto Extraction Pad.")
                        .put("actorMoves", new JSONArray()
                            .put(new JSONObject().put("actorId", "actor_a").put("from", new JSONArray().put(5.5).put(2.2)).put("to", new JSONArray().put(12.0).put(5.0)))
                            .put(new JSONObject().put("actorId", "actor_b").put("from", new JSONArray().put(6.8).put(4.8)).put("to", new JSONArray().put(10.0).put(5.2))))));
            case "explainer-stage" -> new JSONObject()
                .put("environment", new JSONObject()
                    .put("label", "Presentation Studio Stage").put("widthM", 10.0).put("depthM", 7.0)
                    .put("props", new JSONArray()
                        .put(new JSONObject().put("name", "Holo Screen").put("x", 5.0).put("z", 1.6).put("w", 4.6).put("h", 2.4).put("d", 0.3).put("color", "#6366f1"))
                        .put(new JSONObject().put("name", "Demo Podium").put("x", 2.8).put("z", 4.2).put("w", 1.2).put("h", 1.1).put("d", 0.9).put("color", "#0ea5e9"))))
                .put("cast", new JSONArray()
                    .put(new JSONObject().put("id", "actor_a").put("name", "Host").put("color", "#2dd4bf").put("heightM", 1.75).put("role", "presenter")))
                .put("shots", new JSONArray()
                    .put(new JSONObject().put("title", "Segment 1 · Hook at Podium").put("durationSec", 5.0).put("camera", "director").put("foley", "synth_pulse")
                        .put("notes", "Host introduces architecture beside the Demo Podium.")
                        .put("actorMoves", new JSONArray()
                            .put(new JSONObject().put("actorId", "actor_a").put("from", new JSONArray().put(2.8).put(4.8)).put("to", new JSONArray().put(4.5).put(4.0)))))
                    .put(new JSONObject().put("title", "Segment 2 · Diagram Walkthrough").put("durationSec", 6.0).put("camera", "director").put("foley", "whoosh_pass")
                        .put("notes", "Host crosses in front of Holo Screen pointing out live stages.")
                        .put("actorMoves", new JSONArray()
                            .put(new JSONObject().put("actorId", "actor_a").put("from", new JSONArray().put(4.5).put(4.0)).put("to", new JSONArray().put(6.8).put(3.4))))));
            default -> new JSONObject();
        };
    }

    synchronized JSONObject create(JSONObject input) throws Exception {
        String title = input.optString("title", "Untitled Previs").trim();
        if (title.isEmpty()) title = "Untitled Previs";
        String id = "pv-" + Instant.now().toEpochMilli() + "-" + UUID.randomUUID().toString().substring(0, 6);
        String genre = input.optString("genre", "film").trim();
        String aspect = input.optString("aspect", "16:9").trim();
        String renderTier = input.optString("renderTier", "480p_proxy").trim();
        String template = input.optString("template", "market-chase").trim();
        JSONObject tpl = templateDefaults(template);

        JSONObject env = input.optJSONObject("environment");
        if (env == null && tpl.optJSONObject("environment") != null) {
            env = new JSONObject(tpl.getJSONObject("environment").toString());
        }
        if (env == null) {
            env = new JSONObject()
                .put("label", "Market Alley & Dock")
                .put("widthM", 12.0)
                .put("depthM", 8.0)
                .put("props", new JSONArray()
                    .put(new JSONObject().put("name", "Market Stall").put("x", 3.2).put("z", 2.2).put("w", 2.4).put("h", 1.1).put("d", 1.1).put("color", "#d97706"))
                    .put(new JSONObject().put("name", "Crate Stack").put("x", 7.4).put("z", 5.2).put("w", 1.3).put("h", 1.0).put("d", 1.3).put("color", "#64748b"))
                    .put(new JSONObject().put("name", "Dock Pier").put("x", 10.6).put("z", 4.0).put("w", 2.0).put("h", 0.4).put("d", 3.6).put("color", "#0ea5e9")));
        }

        JSONArray cast = input.optJSONArray("cast");
        if ((cast == null || cast.isEmpty()) && tpl.optJSONArray("cast") != null) {
            cast = new JSONArray(tpl.getJSONArray("cast").toString());
        }
        if (cast == null || cast.isEmpty()) {
            cast = new JSONArray()
                .put(new JSONObject().put("id", "actor_a").put("name", "Runner").put("color", "#2dd4bf").put("heightM", 1.65).put("role", "protagonist"))
                .put(new JSONObject().put("id", "actor_b").put("name", "Vendor").put("color", "#fb7185").put("heightM", 1.80).put("role", "pursuer"));
        }

        JSONArray shots = input.optJSONArray("shots");
        if ((shots == null || shots.isEmpty()) && tpl.optJSONArray("shots") != null) {
            shots = new JSONArray(tpl.getJSONArray("shots").toString());
        }
        if (shots == null || shots.isEmpty()) {
            shots = new JSONArray()
                .put(new JSONObject()
                    .put("title", "Shot 1 · Establish & Grab")
                    .put("durationSec", 6.0)
                    .put("camera", "director")
                    .put("notes", "Wide establishing blockout; Runner darts past Market Stall while Vendor turns.")
                    .put("actorMoves", new JSONArray()
                        .put(new JSONObject().put("actorId", "actor_a").put("from", new JSONArray().put(1.5).put(3.2)).put("to", new JSONArray().put(4.2).put(2.8)))
                        .put(new JSONObject().put("actorId", "actor_b").put("from", new JSONArray().put(3.2).put(1.5)).put("to", new JSONArray().put(3.6).put(2.1)))))
                .put(new JSONObject()
                    .put("title", "Shot 2 · Runner POV Escape")
                    .put("durationSec", 5.0)
                    .put("camera", "actor_a_pov")
                    .put("notes", "Low tight POV weaving past Crate Stack toward the Dock Pier.")
                    .put("actorMoves", new JSONArray()
                        .put(new JSONObject().put("actorId", "actor_a").put("from", new JSONArray().put(4.2).put(2.8)).put("to", new JSONArray().put(8.2).put(4.2)))
                        .put(new JSONObject().put("actorId", "actor_b").put("from", new JSONArray().put(3.6).put(2.1)).put("to", new JSONArray().put(6.4).put(3.5)))))
                .put(new JSONObject()
                    .put("title", "Shot 3 · Quad 2x2 Dock Climax")
                    .put("durationSec", 6.0)
                    .put("camera", "quad_2x2")
                    .put("notes", "2x2 multi-angle split capturing Director, Runner POV, Vendor POV, and Overhead Route.")
                    .put("actorMoves", new JSONArray()
                        .put(new JSONObject().put("actorId", "actor_a").put("from", new JSONArray().put(8.2).put(4.2)).put("to", new JSONArray().put(10.5).put(4.0)))
                        .put(new JSONObject().put("actorId", "actor_b").put("from", new JSONArray().put(6.4).put(3.5)).put("to", new JSONArray().put(9.1).put(4.2)))));
        }

        // Enforce Tip 3 (cap shot duration cleanly at <= 12s to prevent video-model drift)
        for (int i = 0; i < shots.length(); i++) {
            JSONObject s = shots.getJSONObject(i);
            double dur = s.optDouble("durationSec", 6.0);
            s.put("durationSec", Math.max(2.0, Math.min(12.0, dur)));
            if (!s.has("camera")) s.put("camera", "director");
        }

        JSONObject projectJson = new JSONObject()
            .put("format", FORMAT)
            .put("projectId", id)
            .put("title", title)
            .put("genre", genre)
            .put("aspect", aspect)
            .put("renderTier", renderTier)
            .put("environment", env)
            .put("cast", cast)
            .put("shots", shots)
            .put("createdAt", Instant.now().toString())
            .put("updatedAt", Instant.now().toString());

        JSONObject artifact = publishDashboard(projectJson);
        if (artifact != null && artifact.has("id")) {
            projectJson.put("artifactId", artifact.getString("id"));
            projectJson.put("artifactVersion", artifact.optInt("version", 1));
        }
        save(id, projectJson);
        if (eventBus != null) {
            eventBus.publish("agency.v2.previs", new JSONObject()
                .put("action", "created")
                .put("projectId", id)
                .put("title", title)
                .put("shotCount", shots.length())
                .put("artifactId", projectJson.optString("artifactId", "")));
        }
        return new JSONObject()
            .put("ok", true)
            .put("project", projectJson)
            .put("artifact", artifact == null ? new JSONObject() : artifact);
    }

    synchronized JSONObject addShot(JSONObject input) throws Exception {
        JSONObject proj = load(input.getString("projectId"));
        JSONObject shot = new JSONObject()
            .put("title", input.getString("title").trim())
            .put("durationSec", Math.max(2.0, Math.min(12.0, input.optDouble("durationSec", 6.0))))
            .put("camera", input.optString("camera", "director"))
            .put("notes", input.optString("notes", ""))
            .put("actorMoves", input.optJSONArray("actorMoves") != null ? input.getJSONArray("actorMoves") : new JSONArray());
        proj.getJSONArray("shots").put(shot);
        proj.put("updatedAt", Instant.now().toString());
        JSONObject artifact = publishDashboard(proj);
        if (artifact != null && artifact.has("id")) proj.put("artifactId", artifact.getString("id"));
        save(proj.getString("projectId"), proj);
        return new JSONObject().put("ok", true).put("shotIndex", proj.getJSONArray("shots").length() - 1).put("project", proj);
    }

    synchronized JSONObject reangleShot(JSONObject input) throws Exception {
        JSONObject proj = load(input.getString("projectId"));
        JSONArray shots = proj.getJSONArray("shots");
        int idx = input.getInt("shotIndex");
        if (idx < 0 || idx >= shots.length()) throw new IllegalArgumentException("Invalid shotIndex: " + idx);
        JSONObject orig = shots.getJSONObject(idx);
        String newCam = input.getString("camera").trim();
        String newTitle = input.optString("title", orig.optString("title", "Shot") + " (" + newCam + ")");
        JSONObject cloned = new JSONObject(orig.toString())
            .put("title", newTitle)
            .put("camera", newCam)
            .put("reangledFrom", idx);
        shots.put(cloned);
        proj.put("updatedAt", Instant.now().toString());
        JSONObject artifact = publishDashboard(proj);
        if (artifact != null && artifact.has("id")) proj.put("artifactId", artifact.getString("id"));
        save(proj.getString("projectId"), proj);
        return new JSONObject().put("ok", true).put("newShotIndex", shots.length() - 1).put("camera", newCam).put("project", proj);
    }

    synchronized JSONObject update(JSONObject input) throws Exception {
        JSONObject proj = load(input.getString("projectId"));
        if (input.has("title")) {
            String t = input.optString("title", "").trim();
            if (!t.isEmpty()) proj.put("title", t);
        }
        if (input.optJSONObject("environment") != null) {
            proj.put("environment", new JSONObject(input.getJSONObject("environment").toString()));
        }
        if (input.optJSONArray("cast") != null && !input.getJSONArray("cast").isEmpty()) {
            proj.put("cast", new JSONArray(input.getJSONArray("cast").toString()));
        }
        if (input.optJSONArray("shots") != null && !input.getJSONArray("shots").isEmpty()) {
            JSONArray normalized = new JSONArray();
            JSONArray raw = input.getJSONArray("shots");
            for (int i = 0; i < raw.length(); i++) {
                JSONObject s = new JSONObject(raw.getJSONObject(i).toString());
                s.put("durationSec", Math.max(2.0, Math.min(12.0, s.optDouble("durationSec", 6.0))));
                normalized.put(s);
            }
            proj.put("shots", normalized);
        }
        proj.put("updatedAt", Instant.now().toString());
        JSONObject artifact = publishDashboard(proj);
        if (artifact != null && artifact.has("id")) proj.put("artifactId", artifact.getString("id"));
        save(proj.getString("projectId"), proj);
        if (eventBus != null) {
            eventBus.publish("agency.v2.previs", new JSONObject()
                .put("action", "updated")
                .put("projectId", proj.getString("projectId"))
                .put("title", proj.getString("title"))
                .put("shotCount", proj.getJSONArray("shots").length())
                .put("artifactId", proj.optString("artifactId", "")));
        }
        return new JSONObject()
            .put("ok", true)
            .put("project", proj)
            .put("artifact", artifact == null ? new JSONObject() : artifact);
    }

    /** Phase 24: Restores a verified previs.json project (from a portable ZIP bundle) and publishes its live dashboard. */
    synchronized JSONObject importProject(JSONObject rawProject) throws Exception {
        if (rawProject == null) throw new IllegalArgumentException("Project payload is required");
        JSONObject proj = new JSONObject(rawProject.toString());
        String rawId = proj.optString("projectId", "").trim();
        String id = rawId.matches("pv-[0-9]+-[a-f0-9]{6}")
            ? rawId
            : ("pv-" + Instant.now().toEpochMilli() + "-" + UUID.randomUUID().toString().substring(0, 6));
        // If ID already exists, mint a fresh ID so existing local edits are never silently clobbered
        if (Files.isRegularFile(previsDir.resolve(id + ".json"))) {
            id = "pv-" + Instant.now().toEpochMilli() + "-" + UUID.randomUUID().toString().substring(0, 6);
        }
        String title = proj.optString("title", "Imported Previs").trim();
        if (title.isEmpty()) title = "Imported Previs";
        proj.put("format", FORMAT);
        proj.put("projectId", id);
        proj.put("title", title);
        proj.put("importedAt", Instant.now().toString());
        proj.put("updatedAt", Instant.now().toString());
        if (proj.optJSONObject("environment") == null) {
            proj.put("environment", new JSONObject().put("label", title + " Stage").put("widthM", 12.0).put("depthM", 8.0).put("props", new JSONArray()));
        }
        if (proj.optJSONArray("cast") == null) proj.put("cast", new JSONArray());
        if (proj.optJSONArray("shots") == null) proj.put("shots", new JSONArray());
        JSONObject artifact = publishDashboard(proj);
        if (artifact != null && artifact.has("id")) {
            proj.put("artifactId", artifact.getString("id"));
            proj.put("artifactVersion", artifact.optInt("version", 1));
        }
        save(id, proj);
        if (eventBus != null) {
            eventBus.publish("agency.v2.previs", new JSONObject()
                .put("action", "imported")
                .put("projectId", id)
                .put("title", title)
                .put("shotCount", proj.getJSONArray("shots").length())
                .put("artifactId", proj.optString("artifactId", "")));
        }
        return new JSONObject()
            .put("ok", true)
            .put("project", proj)
            .put("artifact", artifact == null ? new JSONObject() : artifact);
    }

    synchronized JSONObject exportBrief(JSONObject input) throws Exception {
        JSONObject proj = load(input.getString("projectId"));
        String recipe = input.optString("recipe", "cartoon-director").trim();
        JSONArray cast = proj.getJSONArray("cast");
        JSONArray shots = proj.getJSONArray("shots");
        JSONObject env = proj.getJSONObject("environment");

        // Build fraymus-video-studio markdown script & cast sheet
        StringBuilder script = new StringBuilder();
        script.append("# ").append(proj.getString("title")).append("\n");
        script.append("recipe: ").append(recipe).append("\n");
        script.append("aspect: ").append(proj.optString("aspect", "16:9")).append("\n");
        script.append("proxy_first: 480p\n\n");
        script.append("## Cast Sheet (Pillar Silhouettes -> Consistent Sprites)\n");
        for (int i = 0; i < cast.length(); i++) {
            JSONObject c = cast.getJSONObject(i);
            script.append("- **").append(c.optString("name", c.optString("id")))
                .append("** (").append(c.optString("role", "actor")).append(", color ")
                .append(c.optString("color", "#2dd4bf")).append(", height ")
                .append(c.optDouble("heightM", 1.7)).append("m)\n");
        }
        script.append("\n## Shot Segments (<= 10s each)\n");
        double totalSec = 0;
        for (int i = 0; i < shots.length(); i++) {
            JSONObject s = shots.getJSONObject(i);
            double d = s.optDouble("durationSec", 6.0);
            totalSec += d;
            script.append(i + 1).append(". **").append(s.optString("title"))
                .append("** [").append(d).append("s · cam:").append(s.optString("camera", "director"))
                .append("] — ").append(s.optString("notes", "")).append("\n");
        }

        // Parametric room spec for env.createRoom / Game Lab
        JSONObject roomSpec = new JSONObject()
            .put("name", proj.getString("title").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-"))
            .put("widthM", env.optDouble("widthM", 12.0))
            .put("depthM", env.optDouble("depthM", 8.0))
            .put("wallHeightM", 2.8)
            .put("cellM", 0.20);

        return new JSONObject()
            .put("ok", true)
            .put("projectId", proj.getString("projectId"))
            .put("recipe", recipe)
            .put("totalDurationSec", totalSec)
            .put("proxyResolution", "854x480")
            .put("masterResolution", "1920x1080")
            .put("videoStudioMarkdown", script.toString())
            .put("roomGlbSpec", roomSpec)
            .put("castSheet", cast)
            .put("shots", shots);
    }

    synchronized JSONObject list() throws IOException {
        List<JSONObject> items = new ArrayList<>();
        if (Files.isDirectory(previsDir)) {
            try (Stream<Path> s = Files.list(previsDir)) {
                s.filter(p -> p.getFileName().toString().endsWith(".json"))
                 .sorted(Comparator.comparing((Path p) -> p.getFileName().toString()).reversed())
                 .limit(40)
                 .forEach(p -> {
                     try {
                         JSONObject full = new JSONObject(Files.readString(p, StandardCharsets.UTF_8));
                         items.add(new JSONObject()
                             .put("projectId", full.getString("projectId"))
                             .put("title", full.getString("title"))
                             .put("genre", full.optString("genre", "film"))
                             .put("aspect", full.optString("aspect", "16:9"))
                             .put("shotCount", full.getJSONArray("shots").length())
                             .put("artifactId", full.optString("artifactId", ""))
                             .put("updatedAt", full.optString("updatedAt", "")));
                     } catch (Exception ignored) {}
                 });
            }
        }
        return new JSONObject().put("ok", true).put("projects", new JSONArray(items));
    }

    synchronized JSONObject read(String projectId) throws IOException {
        return new JSONObject().put("ok", true).put("project", load(projectId));
    }

    private JSONObject publishDashboard(JSONObject projectJson) {
        if (artifactPublisher == null) return null;
        try {
            String html = renderInteractiveDashboardHtml(projectJson);
            return artifactPublisher.publishHtml("Previs · " + projectJson.getString("title"), html);
        } catch (Exception ignored) {
            return null;
        }
    }

    /** Generates a 100% offline, self-contained interactive 3D Pillar-Blockout Previs Dashboard. */
    static String renderInteractiveDashboardHtml(JSONObject proj) {
        String safeJson = proj.toString().replace("</", "<\\/");
        return """
            <!doctype html>
            <html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>Fraynix 3D Pillar Previs Studio</title>
            <style>
            *{box-sizing:border-box}body{margin:0;background:#0d151d;color:#e6f1f5;font:14px/1.4 system-ui;display:flex;flex-direction:column;height:100vh}
            header{display:flex;flex-wrap:wrap;gap:8px;align-items:center;justify-content:space-between;padding:10px 14px;background:#13202b;border-bottom:1px solid #24394a}
            h1{font-size:15px;margin:0;color:#9be4d3} .pill{font-size:11px;padding:3px 8px;border-radius:99px;background:#1b3140;color:#9be4d3;border:1px solid #2b4e63}
            .bar{display:flex;flex-wrap:wrap;gap:6px;padding:8px 14px;background:#101b24;border-bottom:1px solid #1e3140;align-items:center}
            button{background:#182b38;color:#e6f1f5;border:1px solid #2c4759;border-radius:6px;padding:5px 10px;cursor:pointer;font:inherit;font-size:12px}
            button.active,button.primary{background:#1c7c6e;border-color:#2dd4bf;color:#fff;font-weight:600}
            main{flex:1;display:grid;grid-template-columns:1fr 260px;min-height:0}
            #stage-wrap{position:relative;background:#091017;display:flex;align-items:center;justify-content:center;overflow:hidden}
            canvas{width:100%;height:100%;display:block}
            aside{background:#121e28;border-left:1px solid #223545;padding:10px;overflow:auto;display:flex;flex-direction:column;gap:8px}
            .shot-card{padding:8px;border-radius:7px;background:#172633;border:1px solid #273e50;cursor:pointer}
            .shot-card.active{border-color:#2dd4bf;background:#19343b}
            .shot-card strong{display:block;font-size:12.5px;color:#d6f5ee}
            .shot-card small{color:#8eb1c2;font-size:11px}
            footer{display:flex;gap:10px;align-items:center;padding:8px 14px;background:#13202b;border-top:1px solid #24394a}
            input[type=range]{flex:1}
            </style></head><body>
            <header>
              <div><h1 id="pv-title"></h1></div>
              <div style="display:flex;gap:6px;align-items:center">
                <span id="pv-tier" class="pill">480p proxy</span>
                <span id="pv-aspect" class="pill">16:9</span>
                <button id="btn-rec" class="primary" type="button">Record 480p WebM</button>
                <button id="btn-snap" type="button">Save 480p PNG</button>
                <button id="btn-quad-extract" type="button">Extract Quad PNGs</button>
              </div>
            </header>
            <div class="bar" id="cam-bar">
              <strong style="font-size:12px;color:#8eb1c2">Camera:</strong>
              <button data-cam="director" class="active">Director</button>
              <button data-cam="actor_a_pov">Actor A POV</button>
              <button data-cam="actor_b_pov">Actor B POV</button>
              <button data-cam="overhead">Overhead Route</button>
              <button data-cam="quad_2x2">2×2 Quad Split</button>
              <span style="margin-left:auto;display:flex;gap:6px;align-items:center">
                <button id="btn-add-prop" type="button">+ Prop</button>
                <button id="btn-add-beat" type="button">+ Beat</button>
                <button id="btn-export-json" type="button">Export JSON</button>
                <span id="dirty-pill" class="pill" style="display:none;background:#4d2f12;border-color:#f59e0b;color:#fde68a">Unsaved edits · click Save Canvas</span>
                <span style="font-size:11px;color:#8eb1c2">Drag S/E dots in Overhead to re-block live</span>
              </span>
            </div>
            <script id="fraynix-live-state" type="application/json">{}</script>
            <main>
              <div id="stage-wrap"><canvas id="stage" width="960" height="540"></canvas></div>
              <aside>
                <div style="font-size:12px;color:#9be4d3;font-weight:600">Shot Beats (4–10s segments)</div>
                <div id="shots"></div>
                <div style="font-size:12px;color:#9be4d3;font-weight:600;margin-top:6px">Pillar Cast Sheet</div>
                <div id="cast"></div>
              </aside>
            </main>
            <footer>
              <button id="btn-play" class="primary" type="button">Play</button>
              <input id="scrub" type="range" min="0" max="1" step="0.005" value="0">
              <span id="time-readout" style="font-size:12px;min-width:90px;text-align:right">0.0s / 6.0s</span>
            </footer>
            <script id="previs-data" type="application/json">""" + safeJson + """
            </script>
            <script>
            const P = JSON.parse(document.getElementById('previs-data').textContent);
            document.getElementById('pv-title').textContent = '3D Pillar Previs · ' + P.title;
            document.getElementById('pv-tier').textContent = P.renderTier || '480p_proxy';
            document.getElementById('pv-aspect').textContent = P.aspect || '16:9';
            const canvas = document.getElementById('stage');
            const ctx = canvas.getContext('2d');
            let shotIdx = 0, camMode = (P.shots[0]?.camera || 'director'), t = 0, playing = false, lastTs = 0;
            let overheadRect = null, dragTarget = null;

            function setCam(m) {
              camMode = m;
              for (const b of document.querySelectorAll('#cam-bar button')) b.classList.toggle('active', b.dataset.cam === m);
              draw();
            }
            for (const b of document.querySelectorAll('#cam-bar button')) b.onclick = () => setCam(b.dataset.cam);

            function renderSidebar() {
              const sEl = document.getElementById('shots'); sEl.replaceChildren();
              P.shots.forEach((s, i) => {
                const c = document.createElement('div');
                c.className = 'shot-card' + (i === shotIdx ? ' active' : '');
                const st = document.createElement('strong'); st.textContent = s.title;
                const sm = document.createElement('small'); sm.textContent = `${s.durationSec}s · ${s.camera} · ${s.notes || ''}`;
                c.append(st, sm);
                c.onclick = () => { shotIdx = i; t = 0; setCam(s.camera || 'director'); renderSidebar(); };
                sEl.append(c);
              });
              const cEl = document.getElementById('cast'); cEl.replaceChildren();
              for (const a of P.cast) {
                const row = document.createElement('div');
                row.style.cssText = 'display:flex;align-items:center;gap:8px;font-size:12px;padding:3px 0';
                const dot = document.createElement('span');
                dot.style.cssText = 'width:12px;height:12px;border-radius:99px;display:inline-block;background:' + (a.color || '#2dd4bf');
                const txt = document.createElement('span');
                txt.textContent = `${a.name} (${a.role || 'actor'} · ${a.heightM || 1.7}m pillar)`;
                row.append(dot, txt);
                cEl.append(row);
              }
            }

            function actorPos(shot, actorId, frac) {
              const mv = (shot.actorMoves || []).find(m => m.actorId === actorId);
              if (!mv) return { x: (P.environment.widthM || 10) * 0.4, z: (P.environment.depthM || 8) * 0.5, fx: 1, fz: 0 };
              const x0 = mv.from[0], z0 = mv.from[1], x1 = mv.to[0], z1 = mv.to[1];
              const x = x0 + (x1 - x0) * frac, z = z0 + (z1 - z0) * frac;
              const dx = x1 - x0, dz = z1 - z0, len = Math.hypot(dx, dz) || 1;
              return { x, z, fx: dx / len, fz: dz / len };
            }

            function project(pt, cam, vw, vh) {
              const dx = pt.x - cam.x, dy = pt.y - cam.y, dz = pt.z - cam.z;
              const fx = cam.tx - cam.x, fy = cam.ty - cam.y, fz = cam.tz - cam.z;
              const fl = Math.hypot(fx, fy, fz) || 1;
              const fwd = [fx/fl, fy/fl, fz/fl];
              const rightRaw = [-fwd[2], 0, fwd[0]];
              const rl = Math.hypot(rightRaw[0], rightRaw[2]) || 1;
              const right = [rightRaw[0]/rl, 0, rightRaw[2]/rl];
              const up = [
                right[1]*fwd[2] - right[2]*fwd[1],
                right[2]*fwd[0] - right[0]*fwd[2],
                right[0]*fwd[1] - right[1]*fwd[0]
              ];
              // Ensure camera up vector always points +Y (world up)
              if (up[1] < 0) { up[0]=-up[0]; up[1]=-up[1]; up[2]=-up[2]; right[0]=-right[0]; right[2]=-right[2]; }
              const cz = dx*fwd[0] + dy*fwd[1] + dz*fwd[2];
              if (cz <= 0.15) return null;
              const cx = dx*right[0] + dy*right[1] + dz*right[2];
              const cy = dx*up[0] + dy*up[1] + dz*up[2];
              const f = Math.min(vw, vh) * 0.95;
              return { sx: vw/2 + (cx / cz) * f, sy: vh/2 - (cy / cz) * f, depth: cz };
            }

            function drawView(mode, ox, oy, vw, vh) {
              ctx.save();
              ctx.beginPath(); ctx.rect(ox, oy, vw, vh); ctx.clip();
              ctx.translate(ox, oy);
              ctx.fillStyle = '#0a131c'; ctx.fillRect(0, 0, vw, vh);
              const env = P.environment, W = env.widthM || 12, D = env.depthM || 8;
              const shot = P.shots[shotIdx] || P.shots[0];
              const pA = actorPos(shot, P.cast[0]?.id || 'actor_a', t);
              const pB = actorPos(shot, P.cast[1]?.id || 'actor_b', t);

              if (mode === 'overhead') {
                const pad = 28, sc = Math.min((vw - pad*2)/W, (vh - pad*2)/D);
                const gx = (vw - W*sc)/2, gz = (vh - D*sc)/2;
                overheadRect = { ox, oy, gx, gz, sc, W, D };
                ctx.strokeStyle = '#254254'; ctx.lineWidth = 2; ctx.strokeRect(gx, gz, W*sc, D*sc);
                for (let x=1; x<W; x++) { ctx.strokeStyle='#132431'; ctx.lineWidth=1; ctx.beginPath(); ctx.moveTo(gx+x*sc,gz); ctx.lineTo(gx+x*sc,gz+D*sc); ctx.stroke(); }
                for (let z=1; z<D; z++) { ctx.strokeStyle='#132431'; ctx.beginPath(); ctx.moveTo(gx,gz+z*sc); ctx.lineTo(gx+W*sc,gz+z*sc); ctx.stroke(); }
                for (const pr of (env.props || [])) {
                  ctx.fillStyle = pr.color || '#64748b';
                  ctx.fillRect(gx + (pr.x - pr.w/2)*sc, gz + (pr.z - pr.d/2)*sc, pr.w*sc, pr.d*sc);
                  ctx.fillStyle = '#e6f1f5'; ctx.font = '10px system-ui'; ctx.fillText(pr.name, gx + (pr.x - pr.w/2)*sc + 3, gz + pr.z*sc);
                }
                for (const a of P.cast) {
                  const mv = (shot.actorMoves || []).find(m => m.actorId === a.id);
                  if (mv) {
                    const sx = gx + mv.from[0]*sc, sz = gz + mv.from[1]*sc;
                    const ex = gx + mv.to[0]*sc, ez = gz + mv.to[1]*sc;
                    ctx.strokeStyle = a.color || '#2dd4bf'; ctx.setLineDash([4,4]); ctx.lineWidth = 1.6;
                    ctx.beginPath(); ctx.moveTo(sx, sz); ctx.lineTo(ex, ez); ctx.stroke();
                    ctx.setLineDash([]);
                    // Draggable Start (S) and End (E) handles
                    ctx.fillStyle = '#0d151d'; ctx.strokeStyle = a.color || '#2dd4bf'; ctx.lineWidth = 2;
                    ctx.beginPath(); ctx.arc(sx, sz, 7, 0, Math.PI*2); ctx.fill(); ctx.stroke();
                    ctx.beginPath(); ctx.arc(ex, ez, 7, 0, Math.PI*2); ctx.fill(); ctx.stroke();
                    ctx.fillStyle = '#fff'; ctx.font = 'bold 8.5px system-ui'; ctx.textAlign = 'center';
                    ctx.fillText('S', sx, sz + 3); ctx.fillText('E', ex, ez + 3); ctx.textAlign = 'left';
                  }
                  const pos = actorPos(shot, a.id, t);
                  ctx.fillStyle = a.color || '#2dd4bf'; ctx.beginPath(); ctx.arc(gx + pos.x*sc, gz + pos.z*sc, 9, 0, Math.PI*2); ctx.fill();
                  ctx.strokeStyle = '#fff'; ctx.lineWidth = 1.5; ctx.stroke();
                  ctx.fillStyle = '#fff'; ctx.font = 'bold 10px system-ui'; ctx.fillText(a.name, gx + pos.x*sc + 12, gz + pos.z*sc + 4);
                }
              } else {
                let cam;
                if (mode === 'actor_a_pov') cam = { x: pA.x - pA.fx*1.4, y: 1.65, z: pA.z - pA.fz*1.4, tx: pA.x + pA.fx*6, ty: 1.1, tz: pA.z + pA.fz*6 };
                else if (mode === 'actor_b_pov') cam = { x: pB.x - pB.fx*1.2, y: 1.8, z: pB.z - pB.fz*1.2, tx: pA.x, ty: 1.1, tz: pA.z };
                else cam = { x: W*0.05, y: 4.4, z: D*1.22, tx: W*0.52, ty: 0.9, tz: D*0.42 };

                // Floor grid
                ctx.strokeStyle = '#162836'; ctx.lineWidth = 1;
                for (let x=0; x<=W; x+=1) {
                  const a = project({x,y:0,z:0}, cam, vw, vh), b = project({x,y:0,z:D}, cam, vw, vh);
                  if (a && b) { ctx.beginPath(); ctx.moveTo(a.sx,a.sy); ctx.lineTo(b.sx,b.sy); ctx.stroke(); }
                }
                for (let z=0; z<=D; z+=1) {
                  const a = project({x:0,y:0,z}, cam, vw, vh), b = project({x:W,y:0,z}, cam, vw, vh);
                  if (a && b) { ctx.beginPath(); ctx.moveTo(a.sx,a.sy); ctx.lineTo(b.sx,b.sy); ctx.stroke(); }
                }
                // Props + Pillar actors sorted back-to-front
                const drawables = [];
                for (const pr of (env.props || [])) {
                  const base = project({x:pr.x, y:0, z:pr.z}, cam, vw, vh);
                  const top = project({x:pr.x, y:pr.h||1, z:pr.z}, cam, vw, vh);
                  if (base && top) drawables.push({ depth: base.depth, fn: () => {
                    const hPx = Math.max(8, base.sy - top.sy), wPx = hPx * ((pr.w||1)/(pr.h||1));
                    ctx.fillStyle = pr.color || '#475569'; ctx.globalAlpha = 0.78;
                    ctx.fillRect(base.sx - wPx/2, top.sy, wPx, hPx);
                    ctx.globalAlpha = 1; ctx.strokeStyle = '#94a3b8'; ctx.strokeRect(base.sx - wPx/2, top.sy, wPx, hPx);
                    ctx.fillStyle = '#cbd5e1'; ctx.font = '10px system-ui'; ctx.fillText(pr.name, base.sx - wPx/2 + 3, top.sy - 4);
                  }});
                }
                for (const a of P.cast) {
                  const pos = actorPos(shot, a.id, t);
                  const base = project({x:pos.x, y:0, z:pos.z}, cam, vw, vh);
                  const top = project({x:pos.x, y:a.heightM||1.7, z:pos.z}, cam, vw, vh);
                  if (base && top) drawables.push({ depth: base.depth, fn: () => {
                    const hPx = Math.max(16, base.sy - top.sy), rPx = Math.max(5, hPx * 0.19);
                    ctx.fillStyle = 'rgba(0,0,0,0.35)'; ctx.beginPath(); ctx.ellipse(base.sx, base.sy, rPx*1.3, rPx*0.45, 0, 0, Math.PI*2); ctx.fill();
                    // Clean Pill / Pillar Silhouette (Tip 1)
                    ctx.fillStyle = a.color || '#2dd4bf';
                    ctx.beginPath(); ctx.roundRect(base.sx - rPx, top.sy, rPx*2, hPx, rPx); ctx.fill();
                    ctx.strokeStyle = '#ffffffaa'; ctx.lineWidth = 1.5; ctx.stroke();
                    ctx.fillStyle = '#fff'; ctx.font = 'bold 11px system-ui'; ctx.textAlign = 'center';
                    ctx.fillText(a.name, base.sx, top.sy - 6); ctx.textAlign = 'left';
                  }});
                }
                drawables.sort((u,v) => v.depth - u.depth).forEach(d => d.fn());
              }
              ctx.fillStyle = 'rgba(13,21,29,0.78)'; ctx.fillRect(8, 8, 150, 22);
              ctx.fillStyle = '#9be4d3'; ctx.font = 'bold 11px system-ui';
              ctx.fillText(mode.toUpperCase().replace(/_/g, ' '), 15, 23);
              ctx.strokeStyle = '#24394a'; ctx.lineWidth = 1; ctx.strokeRect(0.5, 0.5, vw-1, vh-1);
              ctx.restore();
            }

            function draw() {
              const W = canvas.width, H = canvas.height;
              if (camMode === 'quad_2x2') {
                drawView('director', 0, 0, W/2, H/2);
                drawView('actor_a_pov', W/2, 0, W/2, H/2);
                drawView('actor_b_pov', 0, H/2, W/2, H/2);
                drawView('overhead', W/2, H/2, W/2, H/2);
              } else {
                drawView(camMode, 0, 0, W, H);
              }
              const dur = (P.shots[shotIdx]?.durationSec || 6);
              document.getElementById('scrub').value = String(t);
              document.getElementById('time-readout').textContent = `${(t * dur).toFixed(1)}s / ${dur.toFixed(1)}s`;
            }

            document.getElementById('scrub').oninput = e => { t = Number(e.target.value); draw(); };
            document.getElementById('btn-play').onclick = () => {
              playing = !playing;
              document.getElementById('btn-play').textContent = playing ? 'Pause' : 'Play';
              if (playing) { lastTs = performance.now(); requestAnimationFrame(tick); }
            };
            document.getElementById('btn-snap').onclick = () => {
              const a = document.createElement('a');
              a.href = canvas.toDataURL('image/png');
              a.download = `previs-shot-${shotIdx+1}-480p.png`;
              a.click();
            };
            document.getElementById('btn-quad-extract').onclick = () => {
              const tmp = document.createElement('canvas');
              tmp.width = 480; tmp.height = 270;
              const tctx = tmp.getContext('2d');
              const names = ['director', 'actor_a_pov', 'actor_b_pov', 'overhead'];
              const prev = camMode;
              setCam('quad_2x2');
              const hw = canvas.width / 2, hh = canvas.height / 2;
              const coords = [[0,0],[hw,0],[0,hh],[hw,hh]];
              coords.forEach(([sx,sy], i) => {
                tctx.clearRect(0,0,480,270);
                tctx.drawImage(canvas, sx, sy, hw, hh, 0, 0, 480, 270);
                const a = document.createElement('a');
                a.href = tmp.toDataURL('image/png');
                a.download = `previs-shot-${shotIdx+1}-q${i+1}-${names[i]}.png`;
                a.click();
              });
              setCam(prev);
            };
            document.getElementById('btn-rec').onclick = () => {
              const btn = document.getElementById('btn-rec');
              if (!window.MediaRecorder || !canvas.captureStream) { btn.textContent = 'WebM N/A'; return; }
              const stream = canvas.captureStream(24);
              const chunks = [];
              const rec = new MediaRecorder(stream, { mimeType: MediaRecorder.isTypeSupported('video/webm;codecs=vp8') ? 'video/webm;codecs=vp8' : 'video/webm' });
              rec.ondataavailable = e => { if (e.data.size > 0) chunks.push(e.data); };
              rec.onstop = () => {
                const url = URL.createObjectURL(new Blob(chunks, { type: 'video/webm' }));
                const a = document.createElement('a'); a.href = url; a.download = `previs-shot-${shotIdx+1}-480p.webm`; a.click();
                setTimeout(() => URL.revokeObjectURL(url), 1000);
                btn.disabled = false; btn.textContent = 'Record 480p WebM';
              };
              btn.disabled = true; btn.textContent = 'Recording…';
              t = 0; playing = true; lastTs = performance.now();
              rec.start();
              requestAnimationFrame(tick);
              const durMs = Math.min(12000, Math.round((P.shots[shotIdx]?.durationSec || 6) * 1000));
              setTimeout(() => { playing = false; document.getElementById('btn-play').textContent = 'Play'; if (rec.state !== 'inactive') rec.stop(); }, durMs);
            };
            function tick(now) {
              if (!playing) return;
              const dt = (now - lastTs) / 1000; lastTs = now;
              const dur = P.shots[shotIdx]?.durationSec || 6;
              t += dt / dur;
              if (t >= 1) { t = 0; shotIdx = (shotIdx + 1) % P.shots.length; setCam(P.shots[shotIdx].camera || 'director'); renderSidebar(); }
              draw();
              requestAnimationFrame(tick);
            }
            function canvasCoords(ev) {
              const r = canvas.getBoundingClientRect();
              return { x: (ev.clientX - r.left) * (canvas.width / r.width), y: (ev.clientY - r.top) * (canvas.height / r.height) };
            }
            canvas.addEventListener('pointerdown', ev => {
              if (!overheadRect) return;
              const pt = canvasCoords(ev), o = overheadRect;
              const lx = pt.x - o.ox, ly = pt.y - o.oy;
              const shot = P.shots[shotIdx];
              for (const mv of (shot?.actorMoves || [])) {
                for (const key of ['from', 'to']) {
                  const hx = o.gx + mv[key][0]*o.sc, hz = o.gz + mv[key][1]*o.sc;
                  if (Math.hypot(lx - hx, ly - hz) <= 13) { dragTarget = { mv, key }; canvas.setPointerCapture(ev.pointerId); return; }
                }
              }
            });
            function syncLiveState(markDirty) {
              const el = document.getElementById('fraynix-live-state');
              if (el) el.textContent = JSON.stringify({ kind: 'previs', projectId: P.projectId, title: P.title, environment: P.environment, cast: P.cast, shots: P.shots });
              const dp = document.getElementById('dirty-pill');
              if (dp && markDirty) dp.style.display = 'inline-block';
            }
            canvas.addEventListener('pointermove', ev => {
              if (!dragTarget || !overheadRect) return;
              const pt = canvasCoords(ev), o = overheadRect;
              const wx = Math.max(0.3, Math.min(o.W - 0.3, (pt.x - o.ox - o.gx) / o.sc));
              const wz = Math.max(0.3, Math.min(o.D - 0.3, (pt.y - o.oy - o.gz) / o.sc));
              dragTarget.mv[dragTarget.key] = [Math.round(wx * 10) / 10, Math.round(wz * 10) / 10];
              syncLiveState(true);
              draw();
            });
            canvas.addEventListener('pointerup', () => { dragTarget = null; });
            document.getElementById('btn-add-prop').onclick = () => {
              const n = (P.environment.props || []).length + 1;
              P.environment.props = P.environment.props || [];
              P.environment.props.push({ name: 'Prop ' + n, x: Math.round((P.environment.widthM||12)*0.5), z: Math.round((P.environment.depthM||8)*0.65), w: 1.2, h: 1.1, d: 1.2, color: '#8b5cf6' });
              syncLiveState(true);
              draw();
            };
            document.getElementById('btn-add-beat').onclick = () => {
              const prev = P.shots[P.shots.length - 1] || P.shots[0];
              const nextNum = P.shots.length + 1;
              P.shots.push({ title: `Shot ${nextNum} · Alternate Beat`, durationSec: 5.0, camera: nextNum % 2 === 0 ? 'actor_b_pov' : 'director', notes: 'Added live in Previs Studio', actorMoves: JSON.parse(JSON.stringify(prev?.actorMoves || [])) });
              shotIdx = P.shots.length - 1; t = 0; renderSidebar(); syncLiveState(true); setCam(P.shots[shotIdx].camera);
            };
            document.getElementById('btn-export-json').onclick = () => {
              const blob = new Blob([JSON.stringify({ projectId: P.projectId, title: P.title, environment: P.environment, cast: P.cast, shots: P.shots }, null, 2)], { type: 'application/json' });
              const u = URL.createObjectURL(blob);
              const a = document.createElement('a'); a.href = u; a.download = (P.projectId || 'previs') + '-blocking.json'; a.click();
              setTimeout(() => URL.revokeObjectURL(u), 1000);
            };
            syncLiveState(false);
            renderSidebar();
            setCam(camMode);
            </script></body></html>
            """;
    }

    private JSONObject load(String projectId) throws IOException {
        String safe = projectId == null ? "" : projectId.trim();
        if (!safe.matches("pv-[0-9]+-[a-f0-9]{6}")) throw new IllegalArgumentException("Invalid previs projectId: " + safe);
        Path p = previsDir.resolve(safe + ".json");
        if (!Files.isRegularFile(p)) throw new IllegalArgumentException("Previs project not found: " + safe);
        return new JSONObject(Files.readString(p, StandardCharsets.UTF_8));
    }

    private void save(String id, JSONObject data) throws IOException {
        Path dest = previsDir.resolve(id + ".json");
        Path tmp = previsDir.resolve(id + "." + UUID.randomUUID() + ".tmp");
        Files.writeString(tmp, data.toString(2), StandardCharsets.UTF_8);
        Files.move(tmp, dest, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }
}
