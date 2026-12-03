package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Phase 24: Offline Visual Previs & Cutlist Diff Comparator.
 * Compares any two saved PrevisStudioV2 projects (revisions, templates, or imported ZIP restores)
 * and computes structured blocking, prop, camera, duration, dialogue, and foley deltas,
 * publishing an interactive Dual-Layer Visual Diff Dashboard directly onto the Creation Canvas.
 */
final class ProductionDiffV2 {
    static final String FORMAT = "fraynix.production-diff-v1";

    private final PrevisStudioV2 previs;
    private final PrevisStudioV2.ArtifactPublisher artifactPublisher;
    private final EventStreamBus eventBus;

    ProductionDiffV2(PrevisStudioV2 previs,
                     PrevisStudioV2.ArtifactPublisher artifactPublisher,
                     EventStreamBus eventBus) {
        this.previs = previs;
        this.artifactPublisher = artifactPublisher;
        this.eventBus = eventBus;
    }

    void registerTools(ToolRegistryV2 registry) {
        registry.register(new ToolRegistryV2.ToolSpec(
            "studio.compareProjects",
            "previs",
            "Compare two saved 3D Previs projects (or automatically compare the two most recent projects) to compute prop/blocking/camera/duration/dialogue/foley deltas and open a live Dual-Layer Visual Diff Dashboard on the Creation Canvas.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("""
                {"type":"object","properties":{"projectIdA":{"type":"string","description":"Baseline projectId (A). Omits to use second-most-recent project."},"projectIdB":{"type":"string","description":"Revised projectId (B). Omits to use most-recent project."}},"additionalProperties":false}
                """),
            this::compareProjects
        ));
    }

    synchronized JSONObject compareProjects(JSONObject input) throws Exception {
        String idA = input == null ? "" : input.optString("projectIdA", "").trim();
        String idB = input == null ? "" : input.optString("projectIdB", "").trim();
        if (idA.isEmpty() || idB.isEmpty()) {
            JSONArray listed = previs.list().optJSONArray("projects");
            if (listed == null || listed.isEmpty()) {
                throw new IllegalArgumentException("At least one saved Previs project is required to run a visual diff");
            }
            if (idB.isEmpty()) idB = listed.getJSONObject(0).getString("projectId");
            if (idA.isEmpty()) {
                idA = listed.length() >= 2 ? listed.getJSONObject(1).getString("projectId") : idB;
            }
        }

        JSONObject projA = previs.read(idA).getJSONObject("project");
        JSONObject projB = previs.read(idB).getJSONObject("project");
        JSONObject diff = computeDiff(projA, projB);
        String diffSha = WorldFrames.hash(diff);
        diff.put("diffSha256", diffSha);

        String html = renderDiffDashboardHtml(projA, projB, diff);
        JSONObject artifact = new JSONObject();
        if (artifactPublisher != null) {
            String title = "Visual Diff · " + projA.optString("title", idA) + " vs " + projB.optString("title", idB);
            JSONObject saved = artifactPublisher.publishHtml(title, html);
            if (saved != null) artifact = saved;
        }
        if (eventBus != null) {
            eventBus.publish("agency.v2.diff", new JSONObject()
                .put("projectIdA", idA)
                .put("projectIdB", idB)
                .put("totalChanges", diff.getJSONObject("summary").getInt("totalChanges"))
                .put("diffSha256", diffSha)
                .put("artifactId", artifact.optString("id", "")));
        }

        return new JSONObject()
            .put("ok", true)
            .put("diff", diff)
            .put("artifact", artifact);
    }

    static JSONObject computeDiff(JSONObject projA, JSONObject projB) {
        JSONObject envA = projA.optJSONObject("environment") != null ? projA.getJSONObject("environment") : new JSONObject();
        JSONObject envB = projB.optJSONObject("environment") != null ? projB.getJSONObject("environment") : new JSONObject();

        double wA = envA.optDouble("widthM", 12.0), dA = envA.optDouble("depthM", 8.0);
        double wB = envB.optDouble("widthM", 12.0), dB = envB.optDouble("depthM", 8.0);

        Map<String, JSONObject> propsA = indexByName(envA.optJSONArray("props"));
        Map<String, JSONObject> propsB = indexByName(envB.optJSONArray("props"));
        JSONArray addedProps = new JSONArray();
        JSONArray removedProps = new JSONArray();
        JSONArray movedProps = new JSONArray();
        for (var e : propsB.entrySet()) {
            if (!propsA.containsKey(e.getKey())) {
                addedProps.put(e.getKey());
            } else {
                JSONObject a = propsA.get(e.getKey()), b = e.getValue();
                double dist = Math.hypot(b.optDouble("x", 0) - a.optDouble("x", 0), b.optDouble("z", 0) - a.optDouble("z", 0));
                if (dist > 0.05) {
                    movedProps.put(new JSONObject().put("name", e.getKey()).put("distanceM", round2(dist)));
                }
            }
        }
        for (String name : propsA.keySet()) {
            if (!propsB.containsKey(name)) removedProps.put(name);
        }

        JSONArray shotsA = projA.optJSONArray("shots") != null ? projA.getJSONArray("shots") : new JSONArray();
        JSONArray shotsB = projB.optJSONArray("shots") != null ? projB.getJSONArray("shots") : new JSONArray();
        int maxShots = Math.max(shotsA.length(), shotsB.length());
        JSONArray beatDiffs = new JSONArray();
        double totalSecA = 0.0, totalSecB = 0.0;
        int beatChanges = 0;

        for (int i = 0; i < maxShots; i++) {
            JSONObject sA = i < shotsA.length() ? shotsA.getJSONObject(i) : null;
            JSONObject sB = i < shotsB.length() ? shotsB.getJSONObject(i) : null;
            double durA = sA != null ? sA.optDouble("durationSec", 5.0) : 0.0;
            double durB = sB != null ? sB.optDouble("durationSec", 5.0) : 0.0;
            totalSecA += durA;
            totalSecB += durB;

            String camA = sA != null ? sA.optString("camera", "director") : "—";
            String camB = sB != null ? sB.optString("camera", "director") : "—";
            String foleyA = sA != null ? sA.optString("foley", "footsteps_gravel") : "—";
            String foleyB = sB != null ? sB.optString("foley", "footsteps_gravel") : "—";
            String dlgA = sA != null ? sA.optString("dialogue", sA.optString("notes", "")) : "";
            String dlgB = sB != null ? sB.optString("dialogue", sB.optString("notes", "")) : "";

            double maxActorShift = computeMaxWaypointShift(sA, sB);
            List<String> changes = new ArrayList<>();
            if (sA == null) changes.add("added_beat");
            else if (sB == null) changes.add("removed_beat");
            else {
                if (Math.abs(durB - durA) > 0.01) changes.add("duration");
                if (!camA.equals(camB)) changes.add("camera");
                if (!foleyA.equals(foleyB)) changes.add("foley");
                if (!dlgA.equals(dlgB)) changes.add("dialogue");
                if (maxActorShift > 0.05) changes.add("blocking");
            }
            if (!changes.isEmpty()) beatChanges++;

            beatDiffs.put(new JSONObject()
                .put("beat", i + 1)
                .put("titleA", sA != null ? sA.optString("title", "Shot " + (i + 1)) : "(none)")
                .put("titleB", sB != null ? sB.optString("title", "Shot " + (i + 1)) : "(removed)")
                .put("durationA", round2(durA))
                .put("durationB", round2(durB))
                .put("durationDeltaSec", round2(durB - durA))
                .put("cameraA", camA)
                .put("cameraB", camB)
                .put("foleyA", foleyA)
                .put("foleyB", foleyB)
                .put("dialogueA", dlgA)
                .put("dialogueB", dlgB)
                .put("maxWaypointShiftM", round2(maxActorShift))
                .put("changes", new JSONArray(changes)));
        }

        int totalChanges = addedProps.length() + removedProps.length() + movedProps.length() + beatChanges
            + ((Math.abs(wB - wA) > 0.05 || Math.abs(dB - dA) > 0.05) ? 1 : 0);

        return new JSONObject()
            .put("format", FORMAT)
            .put("projectIdA", projA.optString("projectId", ""))
            .put("projectIdB", projB.optString("projectId", ""))
            .put("titleA", projA.optString("title", "Baseline A"))
            .put("titleB", projB.optString("title", "Revision B"))
            .put("stage", new JSONObject()
                .put("widthA", wA).put("depthA", dA)
                .put("widthB", wB).put("depthB", dB)
                .put("dimensionsChanged", Math.abs(wB - wA) > 0.05 || Math.abs(dB - dA) > 0.05))
            .put("props", new JSONObject()
                .put("added", addedProps)
                .put("removed", removedProps)
                .put("moved", movedProps))
            .put("beats", beatDiffs)
            .put("summary", new JSONObject()
                .put("totalSecA", round2(totalSecA))
                .put("totalSecB", round2(totalSecB))
                .put("durationDeltaSec", round2(totalSecB - totalSecA))
                .put("beatCountA", shotsA.length())
                .put("beatCountB", shotsB.length())
                .put("changedBeats", beatChanges)
                .put("totalChanges", totalChanges));
    }

    private static Map<String, JSONObject> indexByName(JSONArray props) {
        Map<String, JSONObject> out = new LinkedHashMap<>();
        if (props == null) return out;
        for (int i = 0; i < props.length(); i++) {
            JSONObject p = props.getJSONObject(i);
            out.put(p.optString("name", "Prop " + (i + 1)), p);
        }
        return out;
    }

    private static double computeMaxWaypointShift(JSONObject sA, JSONObject sB) {
        if (sA == null || sB == null) return 0.0;
        JSONArray mA = sA.optJSONArray("actorMoves");
        JSONArray mB = sB.optJSONArray("actorMoves");
        if (mA == null || mB == null) return 0.0;
        Map<String, JSONObject> mapA = new LinkedHashMap<>();
        for (int i = 0; i < mA.length(); i++) {
            JSONObject mv = mA.getJSONObject(i);
            mapA.put(mv.optString("actorId", "a" + i), mv);
        }
        double maxShift = 0.0;
        for (int i = 0; i < mB.length(); i++) {
            JSONObject b = mB.getJSONObject(i);
            JSONObject a = mapA.get(b.optString("actorId", "a" + i));
            if (a == null) continue;
            for (String k : List.of("from", "to")) {
                JSONArray pA = a.optJSONArray(k);
                JSONArray pB = b.optJSONArray(k);
                if (pA != null && pB != null && pA.length() >= 2 && pB.length() >= 2) {
                    double d = Math.hypot(pB.getDouble(0) - pA.getDouble(0), pB.getDouble(1) - pA.getDouble(1));
                    if (d > maxShift) maxShift = d;
                }
            }
        }
        return maxShift;
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    static String renderDiffDashboardHtml(JSONObject projA, JSONObject projB, JSONObject diff) {
        String safeA = projA.toString().replace("</", "<\\/");
        String safeB = projB.toString().replace("</", "<\\/");
        String safeDiff = diff.toString().replace("</", "<\\/");
        JSONObject sum = diff.getJSONObject("summary");
        JSONObject propsDiff = diff.getJSONObject("props");
        double delta = sum.getDouble("durationDeltaSec");
        String deltaStr = (delta >= 0 ? "+" : "") + String.format(Locale.US, "%.1fs", delta);

        return """
            <!doctype html>
            <html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>Visual Production Diff ·\s""" + esc(diff.getString("titleA")) + " vs " + esc(diff.getString("titleB")) + """
            </title>
            <style>
            *{box-sizing:border-box}
            body{margin:0;background:#0a121a;color:#e7f2f6;font:13px/1.45 system-ui;padding:16px;display:flex;flex-direction:column;gap:12px;min-height:100vh}
            header{display:flex;justify-content:space-between;align-items:center;flex-wrap:wrap;gap:10px;padding:13px 16px;background:#111f2c;border:1px solid #264157;border-radius:12px}
            h1{margin:0;font-size:17.5px;color:#9be4d3}
            .pills{display:flex;gap:7px;flex-wrap:wrap;align-items:center}
            .pill{padding:3px 9px;border-radius:99px;background:#172e3f;border:1px solid #2b5067;color:#a5ecdc;font-size:11px;font-weight:700}
            .pill.a{background:#3f2c12;border-color:#f59e0b;color:#fde68a}
            .pill.b{background:#123b34;border-color:#2dd4bf;color:#6ee7b7}
            .stats{display:grid;grid-template-columns:repeat(4,1fr);gap:8px}
            .stat{background:#111e2a;border:1px solid #223a4e;border-radius:9px;padding:9px 11px}
            .stat small{display:block;color:#8cb1c4;font-size:10.5px;text-transform:uppercase;letter-spacing:.04em}
            .stat strong{font-size:15px;color:#dffaf3}
            .main-grid{display:grid;grid-template-columns:1.15fr 1fr;gap:12px;flex:1;min-height:0}
            .panel{background:#101c28;border:1px solid #22394d;border-radius:11px;padding:12px;display:flex;flex-direction:column;gap:8px;min-width:0}
            .bar{display:flex;gap:6px;flex-wrap:wrap;align-items:center}
            button{background:#182c3d;color:#e7f2f6;border:1px solid #2d4d65;border-radius:7px;padding:4px 10px;cursor:pointer;font:600 11.5px system-ui}
            button.active{background:#197367;border-color:#2aa696;color:#fff}
            canvas{width:100%;height:330px;background:#081017;border:1px solid #1e3345;border-radius:9px;display:block}
            table{width:100%;border-collapse:collapse;font-size:11.5px}
            th,td{padding:7px 8px;border-bottom:1px solid #1c3041;text-align:left;vertical-align:top}
            th{color:#9be4d3;font-size:10.5px;text-transform:uppercase;letter-spacing:.04em}
            .tag{display:inline-block;padding:1px 6px;border-radius:99px;font-size:10px;font-weight:700;margin:1px 2px 1px 0}
            .tag.add{background:#134e4a;color:#5eead4}.tag.mod{background:#451a03;color:#fcd34d}.tag.rem{background:#4c0519;color:#fda4af}.tag.same{background:#1e293b;color:#94a3b8}
            code{background:#091118;padding:1px 5px;border-radius:4px;color:#9be4d3;font-size:11px}
            footer{margin-top:auto;font-size:11px;color:#7da0b3;display:flex;justify-content:space-between;flex-wrap:wrap;gap:8px}
            </style></head><body>
            <header>
              <div>
                <h1>Visual Production Diff &amp; Blocking Overlay</h1>
                <div style="font-size:12px;color:#8eb2c4;margin-top:2px">Baseline A: <code>""" + esc(diff.getString("titleA")) + """
                </code> → Revision B: <code>""" + esc(diff.getString("titleB")) + """
                </code></div>
              </div>
              <div class="pills">
                <span class="pill a">A:""" + " " + esc(diff.getString("projectIdA")) + """
                </span>
                <span class="pill b">B:""" + " " + esc(diff.getString("projectIdB")) + """
                </span>
                <span class="pill">""" + sum.getInt("totalChanges") + " Total Deltas" + """
                </span>
              </div>
            </header>
            <section class="stats">
              <div class="stat"><small>Runtime Delta</small><strong>""" + String.format(Locale.US, "%.1fs → %.1fs (%s)", sum.getDouble("totalSecA"), sum.getDouble("totalSecB"), deltaStr) + """
              </strong></div>
              <div class="stat"><small>Changed Beats</small><strong>""" + sum.getInt("changedBeats") + " / " + Math.max(sum.getInt("beatCountA"), sum.getInt("beatCountB")) + """
              </strong></div>
              <div class="stat"><small>Props Added / Removed</small><strong>+""" + propsDiff.getJSONArray("added").length() + " / -" + propsDiff.getJSONArray("removed").length() + """
              </strong></div>
              <div class="stat"><small>Stage Footprint</small><strong>""" + String.format(Locale.US, "%.0fm×%.0fm → %.0fm×%.0fm", diff.getJSONObject("stage").getDouble("widthA"), diff.getJSONObject("stage").getDouble("depthA"), diff.getJSONObject("stage").getDouble("widthB"), diff.getJSONObject("stage").getDouble("depthB")) + """
              </strong></div>
            </section>
            <section class="main-grid">
              <div class="panel">
                <div class="bar" id="beat-bar">
                  <strong style="color:#9be4d3;font-size:11.5px;margin-right:4px">Dual-Layer Overhead Overlay:</strong>
                </div>
                <canvas id="ov" width="660" height="330"></canvas>
                <div style="font-size:11px;color:#8fb3c6">Amber dashed = Baseline A blocking · Bright teal solid = Revision B blocking · Green outline = Added prop · Crimson dashed = Removed prop</div>
              </div>
              <div class="panel" style="overflow:auto">
                <strong style="color:#9be4d3;font-size:11.5px;text-transform:uppercase;letter-spacing:.04em">Beat-by-Beat Cutlist &amp; Blocking Deltas</strong>
                <table>
                  <thead><tr><th>Beat</th><th>Duration</th><th>Camera / Foley</th><th>Shift &amp; Flags</th></tr></thead>
                  <tbody id="diff-rows"></tbody>
                </table>
              </div>
            </section>
            <footer>
              <span>Diff SHA-256: <code>""" + esc(diff.optString("diffSha256", "")) + """
              </code></span>
              <span>Generated 100% offline by Fraynix Agent Workspace · Edition 317 ·""" + " " + Instant.now().toString().substring(0, 19) + "Z" + """
              </span>
            </footer>
            <script>
            const PA = """ + safeA + """
            ;
            const PB = """ + safeB + """
            ;
            const D = """ + safeDiff + """
            ;
            const ov = document.getElementById('ov');
            const ctx = ov.getContext('2d');
            const bar = document.getElementById('beat-bar');
            const tbody = document.getElementById('diff-rows');
            let beatIdx = 0;

            function drawOverlay(idx) {
              beatIdx = idx;
              bar.querySelectorAll('button').forEach((b, i) => b.classList.toggle('active', i === idx));
              const W = ov.width, H = ov.height;
              ctx.fillStyle = '#081017'; ctx.fillRect(0, 0, W, H);
              const stageW = Math.max(PA.environment?.widthM || 12, PB.environment?.widthM || 12);
              const stageD = Math.max(PA.environment?.depthM || 8, PB.environment?.depthM || 8);
              const pad = 32, sc = Math.min((W - pad*2)/stageW, (H - pad*2)/stageD);
              const ox = (W - stageW*sc)/2, oz = (H - stageD*sc)/2;
              ctx.strokeStyle = '#244156'; ctx.lineWidth = 1.5; ctx.strokeRect(ox, oz, stageW*sc, stageD*sc);

              const addedSet = new Set(D.props.added || []);
              const remSet = new Set(D.props.removed || []);

              // Draw removed props from A (crimson dashed)
              for (const pr of (PA.environment?.props || [])) {
                if (!remSet.has(pr.name)) continue;
                const x = ox + (pr.x - pr.w/2)*sc, z = oz + (pr.z - pr.d/2)*sc;
                ctx.fillStyle = 'rgba(244,63,94,0.16)'; ctx.fillRect(x, z, pr.w*sc, pr.d*sc);
                ctx.strokeStyle = '#fb7185'; ctx.setLineDash([5,4]); ctx.strokeRect(x, z, pr.w*sc, pr.d*sc); ctx.setLineDash([]);
                ctx.fillStyle = '#fda4af'; ctx.font = '600 10.5px system-ui'; ctx.fillText('- ' + pr.name, x + 4, z + 13);
              }
              // Draw current props from B (highlight added props in bright emerald)
              for (const pr of (PB.environment?.props || [])) {
                const isAdd = addedSet.has(pr.name);
                const x = ox + (pr.x - pr.w/2)*sc, z = oz + (pr.z - pr.d/2)*sc;
                ctx.fillStyle = isAdd ? 'rgba(16,185,129,0.28)' : 'rgba(100,116,139,0.26)';
                ctx.fillRect(x, z, pr.w*sc, pr.d*sc);
                ctx.strokeStyle = isAdd ? '#34d399' : '#475569'; ctx.lineWidth = isAdd ? 2 : 1;
                ctx.strokeRect(x, z, pr.w*sc, pr.d*sc); ctx.lineWidth = 1;
                ctx.fillStyle = isAdd ? '#6ee7b7' : '#cbd5e1'; ctx.font = '600 10.5px system-ui';
                ctx.fillText((isAdd ? '+ ' : '') + pr.name, x + 4, z + 13);
              }

              // Draw Baseline A actor blocking (amber dashed)
              const shotA = (PA.shots || [])[idx];
              for (const mv of (shotA?.actorMoves || [])) {
                const sx = ox + mv.from[0]*sc, sz = oz + mv.from[1]*sc;
                const ex = ox + mv.to[0]*sc, ez = oz + mv.to[1]*sc;
                ctx.strokeStyle = '#f59e0b'; ctx.setLineDash([6,4]); ctx.lineWidth = 2;
                ctx.beginPath(); ctx.moveTo(sx, sz); ctx.lineTo(ex, ez); ctx.stroke(); ctx.setLineDash([]);
                ctx.fillStyle = 'rgba(245,158,11,0.55)';
                ctx.beginPath(); ctx.arc(sx, sz, 6, 0, Math.PI*2); ctx.fill();
                ctx.beginPath(); ctx.arc(ex, ez, 8, 0, Math.PI*2); ctx.stroke();
              }

              // Draw Revision B actor blocking (bright teal solid)
              const shotB = (PB.shots || [])[idx];
              for (const mv of (shotB?.actorMoves || [])) {
                const sx = ox + mv.from[0]*sc, sz = oz + mv.from[1]*sc;
                const ex = ox + mv.to[0]*sc, ez = oz + mv.to[1]*sc;
                ctx.strokeStyle = '#2dd4bf'; ctx.lineWidth = 2.5;
                ctx.beginPath(); ctx.moveTo(sx, sz); ctx.lineTo(ex, ez); ctx.stroke();
                ctx.fillStyle = '#2dd4bf';
                ctx.beginPath(); ctx.arc(sx, sz, 6, 0, Math.PI*2); ctx.fill();
                ctx.beginPath(); ctx.arc(ex, ez, 9, 0, Math.PI*2); ctx.fill();
                ctx.strokeStyle = '#ffffff'; ctx.lineWidth = 1.5; ctx.stroke();
              }
            }

            (D.beats || []).forEach((b, i) => {
              const btn = document.createElement('button');
              btn.type = 'button';
              btn.textContent = 'Beat ' + b.beat;
              btn.onclick = () => drawOverlay(i);
              bar.append(btn);

              const tr = document.createElement('tr');
              tr.style.cursor = 'pointer';
              tr.onclick = () => drawOverlay(i);
              const td1 = document.createElement('td');
              const bStrong = document.createElement('strong'); bStrong.textContent = '#' + b.beat;
              const bSub = document.createElement('div'); bSub.style.color = '#8cb1c4'; bSub.textContent = b.titleB || '';
              td1.append(bStrong, bSub);
              const td2 = document.createElement('td');
              const dSign = b.durationDeltaSec > 0 ? '+' : '';
              td2.textContent = `${b.durationA}s → ${b.durationB}s` + (b.durationDeltaSec ? ` (${dSign}${b.durationDeltaSec}s)` : '');
              const td3 = document.createElement('td');
              const camRow = document.createElement('div');
              const cA = document.createElement('code'); cA.textContent = b.cameraA || '';
              const cB = document.createElement('code'); cB.textContent = b.cameraB || '';
              camRow.append(cA, document.createTextNode(' → '), cB);
              const folRow = document.createElement('div'); folRow.style.marginTop = '2px';
              const fA = document.createElement('code'); fA.textContent = b.foleyA || '';
              const fB = document.createElement('code'); fB.textContent = b.foleyB || '';
              folRow.append(fA, document.createTextNode(' → '), fB);
              td3.append(camRow, folRow);
              const td4 = document.createElement('td');
              if (!b.changes || !b.changes.length) {
                const sp = document.createElement('span'); sp.className = 'tag same'; sp.textContent = 'UNCHANGED';
                td4.append(sp);
              } else {
                for (const c of b.changes) {
                  const sp = document.createElement('span');
                  sp.className = 'tag ' + (c === 'added_beat' ? 'add' : (c === 'removed_beat' ? 'rem' : 'mod'));
                  sp.textContent = c;
                  td4.append(sp);
                }
                if (b.maxWaypointShiftM > 0) {
                  const sh = document.createElement('div'); sh.style.color = '#6ee7b7'; sh.style.marginTop = '2px';
                  sh.textContent = 'Δ ' + b.maxWaypointShiftM + 'm';
                  td4.append(sh);
                }
              }
              tr.append(td1, td2, td3, td4);
              tbody.append(tr);
            });

            drawOverlay(0);
            </script></body></html>
            """;
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
