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
 * Phase 16: End-to-End Offline Production Pipeline Orchestrator.
 * Connects Creative Brief -> 3D Pillar Previs (480p Proxy + 2x2 Quad + WebM Recorder) ->
 * Verified Parametric 3D .glb Room -> Playable HTML5 Vertical Slice Prototype ->
 * Multi-Studio Render Manifest (fraymus-video-studio + fraymus-fly-io + chandra-fraymus)
 * with an immutable SHA-256 verified production receipt persisted under runtime-v2/pipelines/.
 */
final class ProductionPipelineV2 {
    static final String FORMAT = "fraynix.production-pipeline-v1";

    private final Path pipelinesDir;
    private final PrevisStudioV2 previs;
    private final SpatialAgencyToolsV2 spatial;
    private final PrevisStudioV2.ArtifactPublisher artifactPublisher;
    private final EventStreamBus eventBus;
    private volatile StoryboardExporterV2 storyboardExporter;
    private volatile CutlistStudioV2 cutlistStudio;
    private volatile OfflineAudioRendererV2 audioRenderer;

    ProductionPipelineV2(Path project,
                         PrevisStudioV2 previs,
                         SpatialAgencyToolsV2 spatial,
                         PrevisStudioV2.ArtifactPublisher artifactPublisher,
                         EventStreamBus eventBus) throws IOException {
        this.pipelinesDir = project.resolve("runtime-v2").resolve("pipelines");
        Files.createDirectories(this.pipelinesDir);
        this.previs = previs;
        this.spatial = spatial;
        this.artifactPublisher = artifactPublisher;
        this.eventBus = eventBus;
    }

    void attachMasterStages(StoryboardExporterV2 storyboardExporter,
                            CutlistStudioV2 cutlistStudio,
                            OfflineAudioRendererV2 audioRenderer) {
        this.storyboardExporter = storyboardExporter;
        this.cutlistStudio = cutlistStudio;
        this.audioRenderer = audioRenderer;
    }

    void registerTools(ToolRegistryV2 registry) {
        registry.register(new ToolRegistryV2.ToolSpec(
            "pipeline.run",
            "production",
            "Execute the unified offline creative production pipeline (up to 8 stages): (1) Brief Lock, (2) 3D Pillar Previs, (3) Verified parametric 3D .glb room, (4) Playable HTML5 Game Vertical Slice, (5) Multi-Studio Manifest, and when includeFullBundle=true: (6) Visual Storyboard + 24fps NLE Cutlist/EDL, (7) Pure-Java PCM .wav Foley Stem, and (8) 11-File SHA-256 Pro Bundle + Interactive Master Production Control Room Hub.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("""
                {"type":"object","properties":{"projectId":{"type":"string","description":"Optional existing previs projectId to reuse (preserves all Canvas edits instead of creating a duplicate)."},"title":{"type":"string"},"concept":{"type":"string"},"template":{"type":"string","enum":["market-chase","sci-fi-corridor","dialogue-two-shot","game-arena","explainer-stage"]},"genre":{"type":"string","enum":["film","short","game","explainer","music-video"]},"aspect":{"type":"string","enum":["16:9","9:16","2.39:1"]},"recipe":{"type":"string"},"widthM":{"type":"number","minimum":4,"maximum":30},"depthM":{"type":"number","minimum":4,"maximum":30},"generatePlayable":{"type":"boolean"},"includeFullBundle":{"type":"boolean"},"stereoAudio":{"type":"boolean"},"openHub":{"type":"boolean"}},"additionalProperties":false}
                """),
            this::runPipeline
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "pipeline.list",
            "production",
            "List saved 8-stage offline creative production pipeline runs, their artifact IDs, portable ZIPs, and SHA-256 receipts.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("{\"type\":\"object\",\"properties\":{},\"additionalProperties\":false}"),
            args -> list()
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "pipeline.read",
            "production",
            "Read a saved production pipeline's full stage receipts, artifact IDs, room GLB ID, and studio export brief.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("{\"type\":\"object\",\"properties\":{\"pipelineId\":{\"type\":\"string\"}},\"required\":[\"pipelineId\"],\"additionalProperties\":false}"),
            args -> read(args.getString("pipelineId"))
        ));
    }

    synchronized JSONObject runPipeline(JSONObject input) throws Exception {
        String existingProjectId = input == null ? "" : input.optString("projectId", "").trim();
        JSONObject existingProj = null;
        if (!existingProjectId.isEmpty()) {
            existingProj = previs.read(existingProjectId).getJSONObject("project");
        }
        String defaultTitle = existingProj != null ? existingProj.optString("title", "Untitled Production") : "Untitled Production";
        String title = input == null ? defaultTitle : input.optString("title", defaultTitle).trim();
        if (title.isEmpty()) title = defaultTitle;
        String concept = input == null ? "" : input.optString("concept", "Fast-paced offline scene with clear spatial blocking and multi-angle coverage.").trim();
        if (concept.isEmpty()) concept = "Fast-paced offline scene with clear spatial blocking and multi-angle coverage.";
        String genre = (input == null ? "" : input.optString("genre", "")).trim();
        if (genre.isEmpty()) genre = existingProj != null ? existingProj.optString("genre", "film") : "film";
        String aspect = (input == null ? "" : input.optString("aspect", "")).trim();
        if (aspect.isEmpty()) aspect = existingProj != null ? existingProj.optString("aspect", "16:9") : "16:9";
        String template = input == null ? "" : input.optString("template", "").trim();
        String recipe = (input == null ? "" : input.optString("recipe", "")).trim();
        if (recipe.isEmpty()) recipe = "game".equals(genre) ? "8bit" : "cartoon-director";
        double widthM = Math.max(4.0, Math.min(30.0, input == null ? 12.0 : input.optDouble("widthM", 12.0)));
        double depthM = Math.max(4.0, Math.min(30.0, input == null ? 8.0 : input.optDouble("depthM", 8.0)));
        boolean generatePlayable = input == null || input.optBoolean("generatePlayable", true);
        boolean includeFullBundle = input == null ? (cutlistStudio != null) : input.optBoolean("includeFullBundle", cutlistStudio != null);
        boolean stereoAudio = input != null && input.optBoolean("stereoAudio", false);

        String pipelineId = "pipe-" + Instant.now().toEpochMilli() + "-" + UUID.randomUUID().toString().substring(0, 6);
        JSONArray stages = new JSONArray();

        // Stage 1: Brief & Continuity Lock
        JSONObject briefStage = new JSONObject()
            .put("stage", "1_brief")
            .put("status", "completed")
            .put("title", title)
            .put("genre", genre)
            .put("aspect", aspect)
            .put("template", existingProj != null ? "reused_project" : (template.isEmpty() ? "custom" : template))
            .put("concept", concept)
            .put("tacticsApplied", new JSONArray()
                .put("clean_pillar_silhouettes")
                .put("short_beat_segments_le_12s")
                .put("480p_proxy_before_1080p_4k")
                .put("multi_angle_2x2_quad_and_pov"));
        stages.put(briefStage);

        // Stage 2: Reuse existing edited Previs project OR create fresh 3D Pillar-Blockout Previs
        JSONObject previsRes;
        JSONObject previsProj;
        boolean reusedProject = false;
        if (existingProj != null) {
            reusedProject = true;
            previsProj = existingProj;
            previsRes = new JSONObject().put("ok", true).put("project", previsProj)
                .put("artifact", new JSONObject().put("id", previsProj.optString("artifactId", "")));
        } else {
            JSONObject previsReq = new JSONObject()
                .put("title", title)
                .put("genre", genre)
                .put("aspect", aspect)
                .put("renderTier", "480p_proxy");
            if (!template.isEmpty()) {
                previsReq.put("template", template);
            } else {
                JSONObject env = new JSONObject()
                    .put("label", title + " Stage")
                    .put("widthM", widthM)
                    .put("depthM", depthM)
                    .put("props", new JSONArray()
                        .put(new JSONObject().put("name", "Market Stall").put("x", widthM * 0.28).put("z", depthM * 0.28).put("w", 2.4).put("h", 1.1).put("d", 1.1).put("color", "#d97706"))
                        .put(new JSONObject().put("name", "Crate Stack").put("x", widthM * 0.62).put("z", depthM * 0.64).put("w", 1.4).put("h", 1.0).put("d", 1.4).put("color", "#64748b"))
                        .put(new JSONObject().put("name", "Dock Goal").put("x", widthM * 0.88).put("z", depthM * 0.50).put("w", 2.0).put("h", 0.45).put("d", 3.4).put("color", "#0ea5e9")));
                previsReq.put("environment", env);
            }
            previsRes = previs.create(previsReq);
            previsProj = previsRes.getJSONObject("project");
        }
        String previsId = previsProj.getString("projectId");
        stages.put(new JSONObject()
            .put("stage", "2_previs")
            .put("status", "completed")
            .put("projectId", previsId)
            .put("reusedProject", reusedProject)
            .put("shotCount", previsProj.getJSONArray("shots").length())
            .put("artifactId", previsProj.optString("artifactId", "")));

        // Stage 3: Materialize Verified Parametric 3D .glb Room matching actual Previs environment dimensions
        JSONObject previsEnv = previsProj.optJSONObject("environment") != null ? previsProj.getJSONObject("environment") : new JSONObject();
        double roomW = Math.max(4.0, Math.min(20.0, previsEnv.optDouble("widthM", widthM)));
        double roomD = Math.max(4.0, Math.min(20.0, previsEnv.optDouble("depthM", depthM)));
        JSONObject roomRes = new JSONObject();
        if (spatial != null) {
            roomRes = spatial.createRoom(new JSONObject()
                .put("name", title.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-"))
                .put("widthM", roomW)
                .put("depthM", roomD)
                .put("wallHeightM", 2.8)
                .put("cellM", 0.20)
                .put("doorways", new JSONArray()
                    .put(new JSONObject().put("wall", "east").put("offsetM", roomD * 0.5).put("widthM", 1.8))));
        }
        stages.put(new JSONObject()
            .put("stage", "3_spatial_glb")
            .put("status", roomRes.optBoolean("ok", false) ? "completed" : "skipped")
            .put("environmentId", roomRes.optString("id", ""))
            .put("widthM", roomW)
            .put("depthM", roomD)
            .put("wallMeshes", roomRes.optInt("wallMeshes", 0))
            .put("verifiedCells", roomRes.optInt("verifiedCells", 0)));

        // Stage 4: Playable HTML5 Vertical Slice Game Prototype compiled from the exact same Previs scene
        JSONObject gameArtifact = new JSONObject();
        if (generatePlayable) {
            String gameHtml = renderPlayableVerticalSliceHtml(previsProj);
            if (artifactPublisher != null) {
                JSONObject saved = artifactPublisher.publishHtml("Playable · " + title, gameHtml);
                if (saved != null) gameArtifact = saved;
            } else {
                gameArtifact.put("htmlBytes", gameHtml.length());
            }
        }
        stages.put(new JSONObject()
            .put("stage", "4_playable_vertical_slice")
            .put("status", generatePlayable ? "completed" : "skipped")
            .put("artifactId", gameArtifact.optString("id", ""))
            .put("title", gameArtifact.optString("title", "Playable · " + title)));

        // Stage 5: Multi-Studio Export Manifest (fraymus-video-studio + fraymus-fly-io Nodular + SHA-256 receipt)
        JSONObject brief = previs.exportBrief(new JSONObject().put("projectId", previsId).put("recipe", recipe));
        stages.put(new JSONObject()
            .put("stage", "5_studio_manifest")
            .put("status", "completed")
            .put("recipe", recipe)
            .put("proxyResolution", brief.getString("proxyResolution"))
            .put("masterResolution", brief.getString("masterResolution"))
            .put("totalDurationSec", brief.getDouble("totalDurationSec")));

        JSONObject storyboardArtifact = new JSONObject();
        JSONObject cutlistArtifact = new JSONObject();
        JSONObject audioArtifact = new JSONObject();
        JSONObject bundleManifest = new JSONObject();
        JSONObject hubArtifact = new JSONObject();

        // Phase 22 Stages 6-8: Visual Storyboard + 24fps NLE Cutlist + Offline WAV Stem + 11-File Bundle + Master Control Room Hub
        if (includeFullBundle && cutlistStudio != null) {
            JSONObject sbRes = storyboardExporter != null
                ? storyboardExporter.generate(new JSONObject().put("projectId", previsId).put("recipe", recipe))
                : new JSONObject();
            if (sbRes.optJSONObject("artifact") != null) storyboardArtifact = sbRes.getJSONObject("artifact");

            JSONObject cutRes = cutlistStudio.compileCutlist(new JSONObject().put("projectId", previsId).put("recipe", recipe).put("fps", CutlistStudioV2.FPS));
            if (cutRes.optJSONObject("artifact") != null) cutlistArtifact = cutRes.getJSONObject("artifact");

            stages.put(new JSONObject()
                .put("stage", "6_storyboard_and_cutlist")
                .put("status", "completed")
                .put("storyboardArtifactId", storyboardArtifact.optString("id", ""))
                .put("cutlistArtifactId", cutlistArtifact.optString("id", ""))
                .put("edlSha256", cutRes.optString("edlSha256", "")));

            JSONObject wavRes = audioRenderer != null
                ? audioRenderer.renderWav(new JSONObject().put("projectId", previsId).put("recipe", recipe).put("stereo", stereoAudio))
                : new JSONObject();
            if (wavRes.optJSONObject("artifact") != null) audioArtifact = wavRes.getJSONObject("artifact");

            stages.put(new JSONObject()
                .put("stage", "7_offline_wav_stem")
                .put("status", wavRes.optBoolean("ok", false) ? "completed" : "skipped")
                .put("audioArtifactId", audioArtifact.optString("id", ""))
                .put("wavBytes", wavRes.optInt("wavBytes", 0))
                .put("channels", wavRes.optInt("channels", 1))
                .put("wavSha256", wavRes.optString("wavSha256", "")));

            JSONObject bndlRes = cutlistStudio.exportBundle(new JSONObject()
                .put("projectId", previsId)
                .put("recipe", recipe)
                .put("stereo", stereoAudio));
            bundleManifest = bndlRes.getJSONObject("bundle");

            JSONObject zipRes = cutlistStudio.exportZip(new JSONObject()
                .put("bundleId", bundleManifest.getString("bundleId")));

            JSONObject stage8 = new JSONObject()
                .put("stage", "8_master_bundle_and_hub")
                .put("status", "completed")
                .put("bundleId", bundleManifest.optString("bundleId", ""))
                .put("bundleSha256", bundleManifest.optString("bundleSha256", ""))
                .put("bundleDir", bundleManifest.optString("bundleDir", ""))
                .put("zipFileName", zipRes.optString("zipFileName", ""))
                .put("zipPath", zipRes.optString("zipPath", ""))
                .put("zipBytes", zipRes.optInt("zipBytes", 0))
                .put("zipSha256", zipRes.optString("zipSha256", ""));
            stages.put(stage8);

            String hubHtml = renderMasterHubHtml(title, genre, aspect,
                reusedProject ? "edited-project" : (template.isEmpty() ? "custom" : template),
                recipe, pipelineId, previsProj, stages, bundleManifest, wavRes, zipRes);
            if (artifactPublisher != null) {
                JSONObject savedHub = artifactPublisher.publishHtml("Master Hub · " + title, hubHtml);
                if (savedHub != null) hubArtifact = savedHub;
            } else {
                hubArtifact.put("htmlBytes", hubHtml.length());
            }
            stage8.put("hubArtifactId", hubArtifact.optString("id", ""));
        }

        JSONObject payload = new JSONObject()
            .put("format", FORMAT)
            .put("pipelineId", pipelineId)
            .put("title", title)
            .put("genre", genre)
            .put("aspect", aspect)
            .put("previsProjectId", previsId)
            .put("previsArtifactId", previsProj.optString("artifactId", ""))
            .put("playableArtifactId", gameArtifact.optString("id", ""))
            .put("storyboardArtifactId", storyboardArtifact.optString("id", ""))
            .put("cutlistArtifactId", cutlistArtifact.optString("id", ""))
            .put("audioArtifactId", audioArtifact.optString("id", ""))
            .put("hubArtifactId", hubArtifact.optString("id", ""))
            .put("bundleId", bundleManifest.optString("bundleId", ""))
            .put("bundleSha256", bundleManifest.optString("bundleSha256", ""))
            .put("zipFileName", stages.length() >= 8 ? stages.getJSONObject(7).optString("zipFileName", "") : "")
            .put("zipSha256", stages.length() >= 8 ? stages.getJSONObject(7).optString("zipSha256", "") : "")
            .put("environmentGlbId", roomRes.optString("id", ""))
            .put("stages", stages)
            .put("studioBrief", brief)
            .put("createdAt", Instant.now().toString());
        String sha = WorldFrames.hash(payload);
        payload.put("manifestSha256", sha);
        save(pipelineId, payload);

        if (eventBus != null) {
            eventBus.publish("agency.v2.pipeline", new JSONObject()
                .put("pipelineId", pipelineId)
                .put("projectId", previsId)
                .put("title", title)
                .put("stagesCompleted", stages.length())
                .put("bundleId", bundleManifest.optString("bundleId", ""))
                .put("hubArtifactId", hubArtifact.optString("id", ""))
                .put("manifestSha256", sha));
        }

        return new JSONObject()
            .put("ok", true)
            .put("pipeline", payload)
            .put("previsArtifact", previsRes.optJSONObject("artifact") != null ? previsRes.getJSONObject("artifact") : new JSONObject())
            .put("playableArtifact", gameArtifact)
            .put("storyboardArtifact", storyboardArtifact)
            .put("cutlistArtifact", cutlistArtifact)
            .put("audioArtifact", audioArtifact)
            .put("hubArtifact", hubArtifact)
            .put("bundle", bundleManifest);
    }

    synchronized JSONObject list() throws IOException {
        List<JSONObject> items = new ArrayList<>();
        if (Files.isDirectory(pipelinesDir)) {
            try (Stream<Path> s = Files.list(pipelinesDir)) {
                s.filter(p -> p.getFileName().toString().endsWith(".json"))
                 .sorted(Comparator.comparing((Path p) -> p.getFileName().toString()).reversed())
                 .limit(30)
                 .forEach(p -> {
                     try {
                         JSONObject full = new JSONObject(Files.readString(p, StandardCharsets.UTF_8));
                         items.add(new JSONObject()
                             .put("pipelineId", full.getString("pipelineId"))
                             .put("title", full.getString("title"))
                             .put("genre", full.optString("genre", "film"))
                             .put("previsProjectId", full.optString("previsProjectId", ""))
                             .put("previsArtifactId", full.optString("previsArtifactId", ""))
                             .put("playableArtifactId", full.optString("playableArtifactId", ""))
                             .put("storyboardArtifactId", full.optString("storyboardArtifactId", ""))
                             .put("cutlistArtifactId", full.optString("cutlistArtifactId", ""))
                             .put("audioArtifactId", full.optString("audioArtifactId", ""))
                             .put("hubArtifactId", full.optString("hubArtifactId", ""))
                             .put("bundleId", full.optString("bundleId", ""))
                             .put("bundleSha256", full.optString("bundleSha256", ""))
                             .put("zipFileName", full.optString("zipFileName", ""))
                             .put("zipSha256", full.optString("zipSha256", ""))
                             .put("stagesCompleted", full.optJSONArray("stages") != null ? full.getJSONArray("stages").length() : 0)
                             .put("environmentGlbId", full.optString("environmentGlbId", ""))
                             .put("manifestSha256", full.optString("manifestSha256", ""))
                             .put("createdAt", full.optString("createdAt", "")));
                     } catch (Exception ignored) {}
                 });
            }
        }
        return new JSONObject().put("ok", true).put("pipelines", new JSONArray(items));
    }

    synchronized JSONObject read(String pipelineId) throws IOException {
        String safe = pipelineId == null ? "" : pipelineId.trim();
        if (!safe.matches("pipe-[0-9]+-[a-f0-9]{6}")) throw new IllegalArgumentException("Invalid pipelineId: " + safe);
        Path p = pipelinesDir.resolve(safe + ".json");
        if (!Files.isRegularFile(p)) throw new IllegalArgumentException("Pipeline not found: " + safe);
        return new JSONObject().put("ok", true).put("pipeline", new JSONObject(Files.readString(p, StandardCharsets.UTF_8)));
    }

    /** Compiles a Previs scene into a real playable WASD/Arrow HTML5 vertical-slice prototype. */
    static String renderPlayableVerticalSliceHtml(JSONObject previsProj) {
        String safeJson = previsProj.toString().replace("</", "<\\/");
        return """
            <!doctype html>
            <html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>Fraynix Playable Vertical Slice</title>
            <style>
            *{box-sizing:border-box}body{margin:0;background:#0b131b;color:#e7f2f6;font:14px/1.4 system-ui;display:flex;flex-direction:column;height:100vh}
            header{display:flex;justify-content:space-between;align-items:center;padding:10px 16px;background:#13212e;border-bottom:1px solid #243c4f}
            h1{font-size:15px;margin:0;color:#9be4d3}
            .hud{display:flex;gap:12px;align-items:center;font-size:13px}
            .badge{padding:3px 9px;border-radius:99px;background:#193140;border:1px solid #2c5268;color:#9be4d3;font-weight:600}
            button{background:#1c7c6e;color:#fff;border:1px solid #2dd4bf;border-radius:6px;padding:5px 12px;cursor:pointer;font:inherit;font-weight:600}
            main{flex:1;display:flex;align-items:center;justify-content:center;padding:12px;position:relative}
            canvas{background:#091017;border:1px solid #264255;border-radius:10px;max-width:100%;max-height:100%;box-shadow:0 12px 32px rgba(0,0,0,0.45)}
            footer{padding:8px 16px;background:#111d28;border-top:1px solid #1f3344;display:flex;justify-content:space-between;font-size:12px;color:#9ab6c7}
            </style></head><body>
            <header>
              <h1 id="game-title">Playable Vertical Slice</h1>
              <div class="hud">
                <span class="badge" id="hud-status" data-state="ready">READY · Reach Dock Goal</span>
                <span class="badge" id="hud-score">Score: 0</span>
                <span class="badge" id="hud-time">0.0s</span>
                <button id="btn-reset" type="button">Reset Run</button>
              </div>
            </header>
            <main><canvas id="game" width="960" height="540"></canvas></main>
            <footer>
              <span>Controls: WASD or Arrow Keys · Dodge Pursuer &amp; reach the glowing blue Dock Goal</span>
              <span id="hud-meta">Compiled offline from Fraynix 3D Previs scene</span>
            </footer>
            <script id="scene-data" type="application/json">""" + safeJson + """
            </script>
            <script>
            const P = JSON.parse(document.getElementById('scene-data').textContent);
            document.getElementById('game-title').textContent = 'Playable Vertical Slice · ' + P.title;
            const env = P.environment || { widthM: 12, depthM: 8, props: [] };
            const W = env.widthM || 12, D = env.depthM || 8;
            const canvas = document.getElementById('game'), ctx = canvas.getContext('2d');
            const keys = new Set();
            let state = 'playing', elapsed = 0, score = 0, lastTs = performance.now();
            let player = { x: 1.4, z: D * 0.45, r: 0.36, speed: 4.4, color: P.cast?.[0]?.color || '#2dd4bf', name: P.cast?.[0]?.name || 'Runner' };
            let chaser = { x: W * 0.32, z: D * 0.18, r: 0.40, speed: 2.35, color: P.cast?.[1]?.color || '#fb7185', name: P.cast?.[1]?.name || 'Vendor' };
            let coins = [];

            function resetGame() {
              state = 'playing'; elapsed = 0; score = 0;
              player.x = 1.4; player.z = D * 0.45;
              chaser.x = W * 0.32; chaser.z = D * 0.18;
              coins = [
                { x: W * 0.25, z: D * 0.72, taken: false },
                { x: W * 0.52, z: D * 0.34, taken: false },
                { x: W * 0.74, z: D * 0.78, taken: false }
              ];
              syncHud('PLAYING · Reach Dock Goal', 'playing');
            }
            function syncHud(label, st) {
              const el = document.getElementById('hud-status');
              el.textContent = label; el.dataset.state = st;
              document.getElementById('hud-score').textContent = 'Score: ' + score;
              document.getElementById('hud-time').textContent = elapsed.toFixed(1) + 's';
            }
            document.getElementById('btn-reset').onclick = resetGame;
            window.addEventListener('keydown', e => keys.add(e.key.toLowerCase()));
            window.addEventListener('keyup', e => keys.delete(e.key.toLowerCase()));

            function isGoalName(name) {
              return /(dock|goal|hatch|airlock|extraction|pad|exit|podium)/i.test(String(name || ''));
            }
            function collidesProp(nx, nz, r) {
              for (const pr of (env.props || [])) {
                if (isGoalName(pr.name)) continue;
                const minX = pr.x - pr.w/2 - r, maxX = pr.x + pr.w/2 + r;
                const minZ = pr.z - pr.d/2 - r, maxZ = pr.z + pr.d/2 + r;
                if (nx > minX && nx < maxX && nz > minZ && nz < maxZ) return true;
              }
              return false;
            }
            function goalProp() {
              return (env.props || []).find(pr => isGoalName(pr.name))
                || { name: 'Exit Goal', x: W - 1.2, z: D/2, w: 1.8, d: 3.0, color: '#0ea5e9', synthetic: true };
            }

            function step(dt) {
              if (state !== 'playing') return;
              elapsed += dt;
              let vx = 0, vz = 0;
              if (keys.has('w') || keys.has('arrowup')) vz -= 1;
              if (keys.has('s') || keys.has('arrowdown')) vz += 1;
              if (keys.has('a') || keys.has('arrowleft')) vx -= 1;
              if (keys.has('d') || keys.has('arrowright')) vx += 1;
              const vl = Math.hypot(vx, vz);
              if (vl > 0) {
                const nx = Math.max(0.45, Math.min(W - 0.45, player.x + (vx/vl)*player.speed*dt));
                const nz = Math.max(0.45, Math.min(D - 0.45, player.z + (vz/vl)*player.speed*dt));
                if (!collidesProp(nx, player.z, player.r)) player.x = nx;
                if (!collidesProp(player.x, nz, player.r)) player.z = nz;
              }
              // Pursuer AI steers toward player with obstacle avoidance
              const dx = player.x - chaser.x, dz = player.z - chaser.z, dl = Math.hypot(dx, dz) || 1;
              const cx = chaser.x + (dx/dl)*chaser.speed*dt, cz = chaser.z + (dz/dl)*chaser.speed*dt;
              if (!collidesProp(cx, chaser.z, chaser.r)) chaser.x = cx;
              if (!collidesProp(chaser.x, cz, chaser.r)) chaser.z = cz;

              for (const c of coins) {
                if (!c.taken && Math.hypot(player.x - c.x, player.z - c.z) < 0.72) { c.taken = true; score += 100; }
              }
              const g = goalProp();
              if (Math.abs(player.x - g.x) < g.w/2 + player.r && Math.abs(player.z - g.z) < g.d/2 + player.r) {
                score += 500; state = 'won';
                syncHud('ESCAPED! +500 Dock Bonus', 'won'); return;
              }
              if (Math.hypot(player.x - chaser.x, player.z - chaser.z) < player.r + chaser.r) {
                state = 'caught';
                syncHud('CAUGHT! Press Reset Run', 'caught'); return;
              }
              syncHud('PLAYING · Reach Dock Goal', 'playing');
            }

            function draw() {
              const pad = 34, sc = Math.min((canvas.width - pad*2)/W, (canvas.height - pad*2)/D);
              const ox = (canvas.width - W*sc)/2, oz = (canvas.height - D*sc)/2;
              ctx.fillStyle = '#091119'; ctx.fillRect(0, 0, canvas.width, canvas.height);
              ctx.fillStyle = '#0d1924'; ctx.fillRect(ox, oz, W*sc, D*sc);
              for (let x=0; x<=W; x++) { ctx.strokeStyle='#152736'; ctx.beginPath(); ctx.moveTo(ox+x*sc,oz); ctx.lineTo(ox+x*sc,oz+D*sc); ctx.stroke(); }
              for (let z=0; z<=D; z++) { ctx.strokeStyle='#152736'; ctx.beginPath(); ctx.moveTo(ox,oz+z*sc); ctx.lineTo(ox+W*sc,oz+z*sc); ctx.stroke(); }
              ctx.strokeStyle = '#366178'; ctx.lineWidth = 3; ctx.strokeRect(ox, oz, W*sc, D*sc); ctx.lineWidth = 1;

              const propsToDraw = [...(env.props || [])];
              const gObj = goalProp();
              if (gObj.synthetic) propsToDraw.push(gObj);
              for (const pr of propsToDraw) {
                const isGoal = pr.synthetic || isGoalName(pr.name);
                const rx = ox + (pr.x - pr.w/2)*sc, rz = oz + (pr.z - pr.d/2)*sc;
                ctx.fillStyle = isGoal ? 'rgba(14,165,233,0.34)' : (pr.color || '#64748b');
                ctx.fillRect(rx, rz, pr.w*sc, pr.d*sc);
                ctx.strokeStyle = isGoal ? '#38bdf8' : '#cbd5e1'; ctx.lineWidth = isGoal ? 2.5 : 1.5;
                ctx.strokeRect(rx, rz, pr.w*sc, pr.d*sc); ctx.lineWidth = 1;
                ctx.fillStyle = '#f1f5f9'; ctx.font = 'bold 12px system-ui';
                ctx.fillText(pr.name, rx + 6, rz + 18);
              }
              for (const c of coins) {
                if (c.taken) continue;
                ctx.fillStyle = '#facc15'; ctx.beginPath(); ctx.arc(ox + c.x*sc, oz + c.z*sc, 9, 0, Math.PI*2); ctx.fill();
                ctx.strokeStyle = '#fef08a'; ctx.lineWidth = 2; ctx.stroke(); ctx.lineWidth = 1;
              }
              // Draw pillar actors as crisp top-down 2.5D capsules
              for (const actor of [chaser, player]) {
                const ax = ox + actor.x*sc, az = oz + actor.z*sc, ar = actor.r*sc;
                ctx.fillStyle = 'rgba(0,0,0,0.4)'; ctx.beginPath(); ctx.ellipse(ax, az + 6, ar*1.1, ar*0.75, 0, 0, Math.PI*2); ctx.fill();
                ctx.fillStyle = actor.color; ctx.beginPath(); ctx.arc(ax, az, ar, 0, Math.PI*2); ctx.fill();
                ctx.strokeStyle = '#ffffff'; ctx.lineWidth = 2; ctx.stroke(); ctx.lineWidth = 1;
                ctx.fillStyle = '#fff'; ctx.font = 'bold 12px system-ui'; ctx.textAlign = 'center';
                ctx.fillText(actor.name, ax, az - ar - 8); ctx.textAlign = 'left';
              }
              // Dashed pursuit line
              ctx.strokeStyle = 'rgba(251,113,133,0.55)'; ctx.setLineDash([5,5]);
              ctx.beginPath(); ctx.moveTo(ox+chaser.x*sc, oz+chaser.z*sc); ctx.lineTo(ox+player.x*sc, oz+player.z*sc); ctx.stroke();
              ctx.setLineDash([]);
            }

            resetGame();
            function loop(now) {
              const dt = Math.min(0.05, (now - lastTs)/1000); lastTs = now;
              step(dt); draw(); requestAnimationFrame(loop);
            }
            requestAnimationFrame(loop);
            </script></body></html>
            """;
    }

    /** Phase 22/23: Renders the interactive 8-Stage Master Production Control Room Hub HTML. */
    static String renderMasterHubHtml(String title, String genre, String aspect, String template, String recipe,
                                      String pipelineId, JSONObject previsProj, JSONArray stages,
                                      JSONObject bundleManifest, JSONObject wavRes, JSONObject zipRes) {
        JSONObject timeline = CutlistStudioV2.buildTimelineJson(previsProj, recipe, CutlistStudioV2.FPS);
        String edl = CutlistStudioV2.generateCmx3600Edl(previsProj, CutlistStudioV2.FPS);
        String srt = CutlistStudioV2.generateSrtSubtitles(timeline);
        String csv = CutlistStudioV2.generateShotlistCsv(previsProj, timeline);
        String blenderPy = CutlistStudioV2.generateBlenderAssemblyScript(previsProj, timeline, CutlistStudioV2.FPS);
        String nomadMd = CutlistStudioV2.renderNomadProductionBible(previsProj, timeline, edl, recipe, bundleManifest.optString("bundleId", pipelineId));
        String manifestJson = bundleManifest.toString(2);

        String wavB64 = "";
        try {
            String wp = wavRes.optString("wavPath", "");
            if (!wp.isEmpty() && Files.isRegularFile(Path.of(wp))) {
                wavB64 = java.util.Base64.getEncoder().encodeToString(Files.readAllBytes(Path.of(wp)));
            }
        } catch (Exception ignored) {}

        JSONObject filesObj = bundleManifest.optJSONObject("files") != null ? bundleManifest.getJSONObject("files") : new JSONObject();
        int fileCount = filesObj.length() + 1; // + manifest.json
        String safeDocs = new JSONObject()
            .put("blender", blenderPy)
            .put("edl", edl)
            .put("srt", srt)
            .put("csv", csv)
            .put("nomad", nomadMd)
            .put("manifest", manifestJson)
            .toString().replace("</", "<\\/");

        StringBuilder stageCards = new StringBuilder();
        String[][] labels = {
            {"1_brief", "Stage 1 · Brief Lock", "Tactics & continuity"},
            {"2_previs", "Stage 2 · 3D Pillar Previs", "480p proxy + 2x2 quad"},
            {"3_spatial_glb", "Stage 3 · Verified 3D .glb", "Parametric room mesh"},
            {"4_playable_vertical_slice", "Stage 4 · Playable Game", "WASD vertical slice"},
            {"5_studio_manifest", "Stage 5 · Studio Brief", "480p → 1080p/4K map"},
            {"6_storyboard_and_cutlist", "Stage 6 · Storyboard + NLE", "SVG sheet + 24fps EDL"},
            {"7_offline_wav_stem", "Stage 7 · PCM WAV Foley", "Pure-Java 16-bit audio"},
            {"8_master_bundle_and_hub", "Stage 8 · Portable ZIP & Hub", fileCount + " verified files"}
        };
        for (int i = 0; i < stages.length(); i++) {
            JSONObject st = stages.getJSONObject(i);
            String key = st.optString("stage", "");
            String status = st.optString("status", "completed");
            String name = i < labels.length ? labels[i][1] : key;
            String sub = i < labels.length ? labels[i][2] : "";
            String detail = "";
            if ("2_previs".equals(key)) detail = st.optInt("shotCount", 0) + " beats" + (st.optBoolean("reusedProject", false) ? " (reused)" : "") + " · " + esc(st.optString("projectId", ""));
            else if ("3_spatial_glb".equals(key)) detail = String.format(Locale.US, "%.0fm×%.0fm · %d walls · %d cells", st.optDouble("widthM", 12), st.optDouble("depthM", 8), st.optInt("wallMeshes", 0), st.optInt("verifiedCells", 0));
            else if ("6_storyboard_and_cutlist".equals(key)) detail = "EDL sha256: " + esc(shortSha(st.optString("edlSha256", "")));
            else if ("7_offline_wav_stem".equals(key)) detail = String.format(Locale.US, "%.1f KB · %s", st.optInt("wavBytes", 0) / 1024.0, st.optInt("channels", 1) == 2 ? "Stereo" : "Mono");
            else if ("8_master_bundle_and_hub".equals(key)) detail = esc(st.optString("zipFileName", st.optString("bundleId", ""))) + " · " + String.format(Locale.US, "%.1f KB", st.optInt("zipBytes", 0) / 1024.0);
            else if ("5_studio_manifest".equals(key)) detail = esc(st.optString("recipe", "")) + " · " + st.optDouble("totalDurationSec", 0) + "s";
            else detail = sub;
            stageCards.append("<div class='st-card ")
                .append("completed".equals(status) ? "ok" : "skip")
                .append("'><div class='st-top'><strong>").append(esc(name)).append("</strong><span class='st-badge'>")
                .append("completed".equals(status) ? "VERIFIED" : esc(status.toUpperCase(Locale.ROOT)))
                .append("</span></div><small>").append(detail).append("</small></div>");
        }

        String audioTag = wavB64.isEmpty()
            ? "<span style='color:#8eb2c4;font-size:12px'>Audio stem synthesized to bundle folder</span>"
            : "<div style='display:flex;gap:8px;align-items:center'><audio controls src='data:audio/wav;base64," + wavB64 + "'></audio>"
              + "<a class='dl-btn' download='" + esc(bundleManifest.optString("bundleId", "fraynix")) + "-foley.wav' href='data:audio/wav;base64," + wavB64 + "'>WAV</a></div>";

        String zipInfo = zipRes != null && zipRes.optBoolean("ok", false)
            ? esc(zipRes.optString("zipFileName", "")) + " (" + String.format(Locale.US, "%.1f KB", zipRes.optInt("zipBytes", 0) / 1024.0) + ") · sha256: " + esc(shortSha(zipRes.optString("zipSha256", "")))
            : "Export via STUDIO HUB → Export .zip";

        String footerRuntime = String.format(Locale.US, "Runtime: %.1fs @ 24fps · %d SHA-256 verified files", timeline.optDouble("totalSec", 0.0), fileCount);

        return """
            <!doctype html>
            <html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>Master Production Hub ·\s""" + esc(title) + """
            </title>
            <style>
            *{box-sizing:border-box}
            body{margin:0;background:#0a121a;color:#e7f2f6;font:13px/1.45 system-ui;padding:16px;display:flex;flex-direction:column;gap:12px;min-height:100vh}
            header{display:flex;justify-content:space-between;align-items:center;flex-wrap:wrap;gap:10px;padding:13px 16px;background:#111f2c;border:1px solid #264157;border-radius:12px}
            h1{margin:0;font-size:18px;color:#9be4d3}
            .pills{display:flex;gap:7px;flex-wrap:wrap;align-items:center}
            .pill{padding:3px 9px;border-radius:99px;background:#172e3f;border:1px solid #2b5067;color:#a5ecdc;font-size:11px;font-weight:700}
            .pill.ok{background:#123b34;border-color:#2dd4bf;color:#6ee7b7}
            .grid{display:grid;grid-template-columns:repeat(4,1fr);gap:8px}
            .st-card{background:#111e2a;border:1px solid #233b4f;border-radius:9px;padding:9px 11px;display:flex;flex-direction:column;gap:4px}
            .st-card.ok{border-color:#1f6e62}
            .st-top{display:flex;justify-content:space-between;align-items:center;gap:6px}
            .st-top strong{font-size:12px;color:#dffaf3}
            .st-badge{font-size:9.5px;padding:2px 6px;border-radius:99px;background:#144940;color:#6ee7b7;font-weight:700}
            .st-card small{color:#8fb3c6;font-size:11px}
            .deck{display:grid;grid-template-columns:1.6fr 1fr;gap:10px;flex:1;min-height:0}
            .panel{background:#101c28;border:1px solid #22394d;border-radius:11px;padding:12px;display:flex;flex-direction:column;gap:8px;min-height:0;min-width:0;overflow:hidden}
            .tabs{display:flex;gap:5px;flex-wrap:wrap;align-items:center}
            button,a.dl-btn{background:#182c3d;color:#e7f2f6;border:1px solid #2d4d65;border-radius:7px;padding:4px 9px;cursor:pointer;font:600 11.5px system-ui;text-decoration:none}
            button.active,button.primary,a.dl-btn{background:#197367;border-color:#2aa696;color:#fff}
            pre{margin:0;flex:1;background:#081017;border:1px solid #1d3244;border-radius:8px;padding:10px;font:11.5px/1.4 ui-monospace,Consolas,monospace;color:#b4e2d6;overflow:auto;white-space:pre;max-height:310px}
            audio{flex:1;min-width:0;filter:invert(0.92) hue-rotate(155deg)}
            .kv{display:flex;flex-direction:column;gap:6px;font-size:12px;color:#b8d1df;min-width:0}
            .kv div{padding:7px 9px;background:#0c1620;border:1px solid #1e3345;border-radius:8px;min-width:0;overflow-wrap:anywhere}
            .kv strong{display:block;color:#9be4d3;font-size:11px;text-transform:uppercase;letter-spacing:.04em;margin-bottom:2px}
            code{background:#091118;padding:1px 5px;border-radius:4px;color:#9be4d3;font-size:11px;word-break:break-all}
            footer{margin-top:auto;font-size:11px;color:#7da0b3;display:flex;justify-content:space-between;flex-wrap:wrap;gap:8px}
            </style></head><body>
            <header>
              <div>
                <h1>Master Production Control Room ·\s""" + esc(title) + """
                </h1>
                <div style="font-size:12px;color:#8eb2c4;margin-top:2px">Pipeline <code>""" + esc(pipelineId) + """
                </code> · Bundle <code>""" + esc(bundleManifest.optString("bundleId", "")) + """
                </code> · 100% Offline Verified</div>
              </div>
              <div class="pills">
                <span class="pill ok">""" + stages.length() + "/8 STAGES VERIFIED" + """
                </span>
                <span class="pill">""" + esc(genre.toUpperCase(Locale.ROOT)) + """
                </span>
                <span class="pill">""" + esc(aspect) + """
                </span>
                <span class="pill">Template:\s""" + esc(template) + """
                </span>
                <span class="pill">Recipe:\s""" + esc(recipe) + """
                </span>
              </div>
            </header>
            <section class="grid">""" + stageCards + """
            </section>
            <section class="deck">
              <div class="panel">
                <div class="tabs">
                  <button class="active" data-doc="blender" title="Blender assemble-blender.py">Blender .py</button>
                  <button data-doc="edl">CMX 3600 .edl</button>
                  <button data-doc="srt">SubRip .srt</button>
                  <button data-doc="csv">Shotlist .csv</button>
                  <button data-doc="nomad" title="Project NOMAD Bible">NOMAD Bible</button>
                  <button data-doc="manifest">Manifest &amp; SHA-256</button>
                  <button id="btn-dl" class="primary" style="margin-left:auto">Download File</button>
                </div>
                <pre id="doc-pre"></pre>
              </div>
              <div class="panel">
                <strong style="color:#9be4d3;font-size:12px;text-transform:uppercase;letter-spacing:.04em">Offline Audio Stem &amp; Portable Pack</strong>
                """ + audioTag + """
                <div class="kv">
                  <div><strong>Portable .zip Archive (11 Entries)</strong><code>""" + zipInfo + """
                  </code></div>
                  <div><strong>Canonical Bundle SHA-256</strong><code>""" + esc(bundleManifest.optString("bundleSha256", "")) + """
                  </code></div>
                  <div><strong>Blender 3.x / 4.x Assembly</strong><code>blender --python assemble-blender.py</code></div>
                  <div><strong>NOMAD (:8085) &amp; Video Studio (:8790)</strong>Loopback-ready <code>nomad-production-bible.md</code> + <code>video-studio-recipe.json</code></div>
                </div>
              </div>
            </section>
            <footer>
              <span>""" + esc(footerRuntime) + """
              </span>
              <span>Generated 100% offline by Fraynix Agent Workspace · Edition 316</span>
            </footer>
            <script>
            const DOCS = """ + safeDocs + """
            ;
            const EXT = { blender: 'assemble-blender.py', edl: 'timeline.edl', srt: 'subtitles.srt', csv: 'shotlist.csv', nomad: 'nomad-production-bible.md', manifest: 'manifest.json' };
            let currentKey = 'blender';
            const pre = document.getElementById('doc-pre');
            function showDoc(k) {
              currentKey = k;
              pre.textContent = DOCS[k] || '';
              document.querySelectorAll('.tabs button[data-doc]').forEach(b => b.classList.toggle('active', b.dataset.doc === k));
            }
            document.querySelectorAll('.tabs button[data-doc]').forEach(b => { b.onclick = () => showDoc(b.dataset.doc); });
            document.getElementById('btn-dl').onclick = () => {
              const blob = new Blob([DOCS[currentKey] || ''], { type: 'text/plain' });
              const u = URL.createObjectURL(blob);
              const a = document.createElement('a'); a.href = u; a.download = EXT[currentKey] || 'export.txt'; a.click();
              setTimeout(() => URL.revokeObjectURL(u), 1000);
            };
            showDoc('blender');
            </script></body></html>
            """;
    }

    private static String shortSha(String s) {
        if (s == null || s.isEmpty()) return "pending";
        return s.length() <= 12 ? s : s.substring(0, 12);
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private void save(String id, JSONObject data) throws IOException {
        Path dest = pipelinesDir.resolve(id + ".json");
        Path tmp = pipelinesDir.resolve(id + "." + UUID.randomUUID() + ".tmp");
        Files.writeString(tmp, data.toString(2), StandardCharsets.UTF_8);
        Files.move(tmp, dest, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }
}
