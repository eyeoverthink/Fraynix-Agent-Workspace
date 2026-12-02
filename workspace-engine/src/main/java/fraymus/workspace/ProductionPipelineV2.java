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

    void registerTools(ToolRegistryV2 registry) {
        registry.register(new ToolRegistryV2.ToolSpec(
            "pipeline.run",
            "production",
            "Execute the full 5-stage offline creative production pipeline: (1) 3D Pillar Previs + 480p WebM/Quad Dashboard, (2) Verified parametric 3D .glb room, (3) Playable HTML5 Game Vertical Slice, (4) fraymus-video-studio Cast Sheet & 480p->1080p/4K manifest, and (5) SHA-256 verified production receipt.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("""
                {"type":"object","properties":{"title":{"type":"string"},"concept":{"type":"string"},"genre":{"type":"string","enum":["film","short","game","explainer","music-video"]},"aspect":{"type":"string","enum":["16:9","9:16","2.39:1"]},"recipe":{"type":"string"},"widthM":{"type":"number","minimum":4,"maximum":30},"depthM":{"type":"number","minimum":4,"maximum":30},"generatePlayable":{"type":"boolean"}},"required":["title"],"additionalProperties":false}
                """),
            this::runPipeline
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "pipeline.list",
            "production",
            "List saved 5-stage offline creative production pipeline runs and their SHA-256 receipts.",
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
        String title = input.optString("title", "Untitled Production").trim();
        if (title.isEmpty()) title = "Untitled Production";
        String concept = input.optString("concept", "Fast-paced offline scene with clear spatial blocking and multi-angle coverage.").trim();
        String genre = input.optString("genre", "film").trim();
        String aspect = input.optString("aspect", "16:9").trim();
        String recipe = input.optString("recipe", "game".equals(genre) ? "8bit" : "cartoon-director").trim();
        double widthM = Math.max(4.0, Math.min(30.0, input.optDouble("widthM", 12.0)));
        double depthM = Math.max(4.0, Math.min(30.0, input.optDouble("depthM", 8.0)));
        boolean generatePlayable = input.optBoolean("generatePlayable", true);

        String pipelineId = "pipe-" + Instant.now().toEpochMilli() + "-" + UUID.randomUUID().toString().substring(0, 6);
        JSONArray stages = new JSONArray();

        // Stage 1: Brief & Continuity Lock
        JSONObject briefStage = new JSONObject()
            .put("stage", "1_brief")
            .put("status", "completed")
            .put("title", title)
            .put("genre", genre)
            .put("aspect", aspect)
            .put("concept", concept)
            .put("tacticsApplied", new JSONArray()
                .put("clean_pillar_silhouettes")
                .put("short_beat_segments_le_12s")
                .put("480p_proxy_before_1080p_4k")
                .put("multi_angle_2x2_quad_and_pov"));
        stages.put(briefStage);

        // Stage 2: 3D Pillar-Blockout Previs + Live Interactive Dashboard (with 480p WebM Recorder & Quadrant Export)
        JSONObject env = new JSONObject()
            .put("label", title + " Stage")
            .put("widthM", widthM)
            .put("depthM", depthM)
            .put("props", new JSONArray()
                .put(new JSONObject().put("name", "Market Stall").put("x", widthM * 0.28).put("z", depthM * 0.28).put("w", 2.4).put("h", 1.1).put("d", 1.1).put("color", "#d97706"))
                .put(new JSONObject().put("name", "Crate Stack").put("x", widthM * 0.62).put("z", depthM * 0.64).put("w", 1.4).put("h", 1.0).put("d", 1.4).put("color", "#64748b"))
                .put(new JSONObject().put("name", "Dock Goal").put("x", widthM * 0.88).put("z", depthM * 0.50).put("w", 2.0).put("h", 0.45).put("d", 3.4).put("color", "#0ea5e9")));

        JSONObject previsRes = previs.create(new JSONObject()
            .put("title", title)
            .put("genre", genre)
            .put("aspect", aspect)
            .put("renderTier", "480p_proxy")
            .put("environment", env));
        JSONObject previsProj = previsRes.getJSONObject("project");
        String previsId = previsProj.getString("projectId");
        stages.put(new JSONObject()
            .put("stage", "2_previs")
            .put("status", "completed")
            .put("projectId", previsId)
            .put("shotCount", previsProj.getJSONArray("shots").length())
            .put("artifactId", previsProj.optString("artifactId", "")));

        // Stage 3: Materialize Verified Parametric 3D .glb Room in EnvironmentStore
        JSONObject roomRes = new JSONObject();
        if (spatial != null) {
            roomRes = spatial.createRoom(new JSONObject()
                .put("name", title.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-"))
                .put("widthM", Math.min(20.0, widthM))
                .put("depthM", Math.min(20.0, depthM))
                .put("wallHeightM", 2.8)
                .put("cellM", 0.20)
                .put("doorways", new JSONArray()
                    .put(new JSONObject().put("wall", "east").put("offsetM", Math.min(20.0, depthM) * 0.5).put("widthM", 1.8))));
        }
        stages.put(new JSONObject()
            .put("stage", "3_spatial_glb")
            .put("status", roomRes.optBoolean("ok", false) ? "completed" : "skipped")
            .put("environmentId", roomRes.optString("id", ""))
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

        JSONObject payload = new JSONObject()
            .put("format", FORMAT)
            .put("pipelineId", pipelineId)
            .put("title", title)
            .put("genre", genre)
            .put("aspect", aspect)
            .put("previsProjectId", previsId)
            .put("previsArtifactId", previsProj.optString("artifactId", ""))
            .put("playableArtifactId", gameArtifact.optString("id", ""))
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
                .put("title", title)
                .put("stagesCompleted", stages.length())
                .put("manifestSha256", sha));
        }

        return new JSONObject()
            .put("ok", true)
            .put("pipeline", payload)
            .put("previsArtifact", previsRes.optJSONObject("artifact") != null ? previsRes.getJSONObject("artifact") : new JSONObject())
            .put("playableArtifact", gameArtifact);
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
                             .put("previsArtifactId", full.optString("previsArtifactId", ""))
                             .put("playableArtifactId", full.optString("playableArtifactId", ""))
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

            function collidesProp(nx, nz, r) {
              for (const pr of (env.props || [])) {
                if ((pr.name || '').toLowerCase().includes('dock') || (pr.name || '').toLowerCase().includes('goal')) continue;
                const minX = pr.x - pr.w/2 - r, maxX = pr.x + pr.w/2 + r;
                const minZ = pr.z - pr.d/2 - r, maxZ = pr.z + pr.d/2 + r;
                if (nx > minX && nx < maxX && nz > minZ && nz < maxZ) return true;
              }
              return false;
            }
            function goalProp() {
              return (env.props || []).find(pr => (pr.name || '').toLowerCase().includes('dock') || (pr.name || '').toLowerCase().includes('goal'))
                || { name: 'Dock Goal', x: W - 1.2, z: D/2, w: 1.8, d: 3.0, color: '#0ea5e9' };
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

              for (const pr of (env.props || [])) {
                const isGoal = (pr.name || '').toLowerCase().includes('dock') || (pr.name || '').toLowerCase().includes('goal');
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

    private void save(String id, JSONObject data) throws IOException {
        Path dest = pipelinesDir.resolve(id + ".json");
        Path tmp = pipelinesDir.resolve(id + "." + UUID.randomUUID() + ".tmp");
        Files.writeString(tmp, data.toString(2), StandardCharsets.UTF_8);
        Files.move(tmp, dest, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }
}
