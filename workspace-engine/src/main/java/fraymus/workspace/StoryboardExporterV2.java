package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.Instant;
import java.util.Locale;

/**
 * Phase 17: Offline Visual Storyboard, Cast Sheet & Production Spec Generator.
 * Compiles any PrevisStudioV2 project into a self-contained, print-ready HTML+SVG
 * visual storyboard artifact (showing exact shot beat panels, overhead blocking mini-diagrams,
 * pillar cast sheet, camera rigs, and 480p proxy -> 1080p/4K master checklist).
 */
final class StoryboardExporterV2 {
    private final PrevisStudioV2 previs;
    private final PrevisStudioV2.ArtifactPublisher artifactPublisher;
    private final EventStreamBus eventBus;

    StoryboardExporterV2(PrevisStudioV2 previs,
                         PrevisStudioV2.ArtifactPublisher artifactPublisher,
                         EventStreamBus eventBus) {
        this.previs = previs;
        this.artifactPublisher = artifactPublisher;
        this.eventBus = eventBus;
    }

    void registerTools(ToolRegistryV2 registry) {
        registry.register(new ToolRegistryV2.ToolSpec(
            "storyboard.generate",
            "previs",
            "Generate a self-contained visual Storyboard & Cast-Sheet HTML+SVG production artifact from any saved previs projectId (or the latest previs project).",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("""
                {"type":"object","properties":{"projectId":{"type":"string","description":"Optional previs projectId; omits to use latest saved previs project."},"recipe":{"type":"string","description":"Target studio recipe (cartoon-director, story-short, comic-strip, 8bit, explainer)"}},"additionalProperties":false}
                """),
            this::generate
        ));
    }

    JSONObject generate(JSONObject input) throws Exception {
        String projectId = input == null ? "" : input.optString("projectId", "").trim();
        if (projectId.isEmpty()) {
            JSONArray projects = previs.list().optJSONArray("projects");
            if (projects == null || projects.isEmpty()) {
                JSONObject created = previs.create(new JSONObject()
                    .put("title", "Market Chase Storyboard")
                    .put("genre", "film").put("aspect", "16:9").put("renderTier", "480p_proxy"));
                projectId = created.getJSONObject("project").getString("projectId");
            } else {
                projectId = projects.getJSONObject(0).getString("projectId");
            }
        }
        String recipe = input == null ? "cartoon-director" : input.optString("recipe", "cartoon-director").trim();
        JSONObject proj = previs.read(projectId).getJSONObject("project");
        String html = renderStoryboardHtml(proj, recipe);
        String sha = WorkspaceFsTools.sha256(html.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        JSONObject artifact = new JSONObject();
        if (artifactPublisher != null) {
            JSONObject saved = artifactPublisher.publishHtml("Storyboard · " + proj.getString("title"), html);
            if (saved != null) artifact = saved;
        }
        if (eventBus != null) {
            eventBus.publish("agency.v2.storyboard", new JSONObject()
                .put("projectId", projectId)
                .put("title", proj.getString("title"))
                .put("artifactId", artifact.optString("id", ""))
                .put("sha256", sha));
        }
        return new JSONObject()
            .put("ok", true)
            .put("projectId", projectId)
            .put("title", proj.getString("title"))
            .put("recipe", recipe)
            .put("shotCount", proj.getJSONArray("shots").length())
            .put("storyboardSha256", sha)
            .put("htmlBytes", html.length())
            .put("artifact", artifact);
    }

    static String renderStoryboardHtml(JSONObject proj, String recipe) {
        String title = esc(proj.optString("title", "Untitled Production"));
        String genre = esc(proj.optString("genre", "film"));
        String aspect = esc(proj.optString("aspect", "16:9"));
        String tier = esc(proj.optString("renderTier", "480p_proxy"));
        JSONObject env = proj.optJSONObject("environment") != null ? proj.getJSONObject("environment") : new JSONObject();
        double widthM = Math.max(1.0, env.optDouble("widthM", 12.0));
        double depthM = Math.max(1.0, env.optDouble("depthM", 8.0));
        JSONArray props = env.optJSONArray("props") != null ? env.getJSONArray("props") : new JSONArray();
        JSONArray cast = proj.optJSONArray("cast") != null ? proj.getJSONArray("cast") : new JSONArray();
        JSONArray shots = proj.optJSONArray("shots") != null ? proj.getJSONArray("shots") : new JSONArray();

        StringBuilder castHtml = new StringBuilder();
        for (int i = 0; i < cast.length(); i++) {
            JSONObject a = cast.getJSONObject(i);
            String color = safeColor(a.optString("color", "#2dd4bf"));
            castHtml.append("<div class='cast-card'><div class='pill-icon' style='background:").append(color).append("'></div><div><strong>")
                .append(esc(a.optString("name", a.optString("id", "Actor")))).append("</strong><span>")
                .append(esc(a.optString("role", "actor"))).append(" · ")
                .append(String.format(Locale.US, "%.2fm pillar silhouette", a.optDouble("heightM", 1.7)))
                .append("</span></div></div>");
        }

        double totalSec = 0;
        StringBuilder panelsHtml = new StringBuilder();
        for (int i = 0; i < shots.length(); i++) {
            JSONObject s = shots.getJSONObject(i);
            double dur = s.optDouble("durationSec", 6.0);
            totalSec += dur;
            String cam = s.optString("camera", "director");
            String svg = renderShotMiniSvg(widthM, depthM, props, cast, s);
            panelsHtml.append("<article class='shot-panel'>")
                .append("<div class='panel-head'><span class='num'>BEAT ").append(i + 1).append("</span>")
                .append("<span class='cam'>").append(esc(cam.toUpperCase(Locale.ROOT).replace('_', ' '))).append("</span>")
                .append("<span class='dur'>").append(String.format(Locale.US, "%.1fs", dur)).append("</span></div>")
                .append("<div class='frame'>").append(svg).append("</div>")
                .append("<h3>").append(esc(s.optString("title", "Shot " + (i + 1)))).append("</h3>")
                .append("<p>").append(esc(s.optString("notes", "Locked blocking segment."))).append("</p>")
                .append("<div class='check'>Proxy: <code>480p</code> → Master: <code>1080p/4K</code> · Recipe: <code>").append(esc(recipe)).append("</code></div>")
                .append("</article>");
        }

        return """
            <!doctype html>
            <html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
            <title>Storyboard ·\s""" + title + """
            </title>
            <style>
            *{box-sizing:border-box}body{margin:0;background:#0c141d;color:#e7f2f6;font:14px/1.45 system-ui;padding:22px}
            header{display:flex;flex-wrap:wrap;justify-content:space-between;align-items:center;gap:10px;padding:16px 20px;background:#13212f;border:1px solid #263f54;border-radius:12px;margin-bottom:16px}
            h1{margin:0;font-size:20px;color:#9be4d3}
            .meta{display:flex;flex-wrap:wrap;gap:8px;align-items:center}
            .tag{padding:4px 10px;border-radius:99px;background:#193141;border:1px solid #2d556c;color:#a8ecdc;font-size:12px;font-weight:600}
            .cast-strip{display:flex;flex-wrap:wrap;gap:10px;margin-bottom:16px}
            .cast-card{display:flex;align-items:center;gap:10px;padding:8px 14px;background:#13202c;border:1px solid #243b4d;border-radius:10px}
            .cast-card strong{display:block;color:#e7f2f6;font-size:13px}.cast-card span{color:#91b2c4;font-size:11.5px}
            .pill-icon{width:14px;height:28px;border-radius:99px;border:1.5px solid #fff}
            .grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(320px,1fr));gap:14px}
            .shot-panel{background:#13202c;border:1px solid #263e52;border-radius:12px;padding:12px;display:flex;flex-direction:column;gap:8px}
            .panel-head{display:flex;justify-content:space-between;align-items:center;font-size:11.5px}
            .num{background:#1b6d62;color:#fff;padding:2px 8px;border-radius:99px;font-weight:700}
            .cam{color:#7dd3fc;font-weight:600}.dur{color:#fcd34d;font-weight:700}
            .frame{background:#091017;border:1px solid #213748;border-radius:8px;overflow:hidden}
            .frame svg{width:100%;height:auto;display:block}
            h3{margin:2px 0 0;font-size:14.5px;color:#d8f8f0}
            p{margin:0;color:#b2cad6;font-size:12.5px}
            .check{margin-top:auto;padding-top:6px;border-top:1px solid #1e3343;font-size:11px;color:#8cb0c2}
            code{background:#0a1219;padding:1px 5px;border-radius:4px;color:#9be4d3}
            footer{margin-top:18px;font-size:11.5px;color:#7e9fb0;display:flex;justify-content:space-between;flex-wrap:wrap;gap:8px}
            @media print{body{background:#fff;color:#111}}
            </style></head><body>
            <header>
              <div><h1>Visual Storyboard &amp; Cast Sheet ·\s""" + title + """
              </h1><div style="color:#91b2c4;font-size:12.5px;margin-top:3px">Stage:\s""" + esc(env.optString("label", "Parametric Room"))
              + String.format(Locale.US, " (%.1fm × %.1fm)", widthM, depthM) + """
              </div></div>
              <div class="meta">
                <span class="tag">""" + genre.toUpperCase(Locale.ROOT) + """
                </span>
                <span class="tag">""" + aspect + """
                </span>
                <span class="tag">""" + shots.length() + " Beats · " + String.format(Locale.US, "%.1fs", totalSec) + """
                </span>
                <span class="tag">""" + tier + """
                </span>
                <span class="tag">Recipe:\s""" + esc(recipe) + """
                </span>
              </div>
            </header>
            <section class="cast-strip">""" + castHtml + """
            </section>
            <section class="grid">""" + panelsHtml + """
            </section>
            <footer>
              <span>Generated 100% offline by Fraynix Agent Workspace · Edition 316</span>
              <span>Exported\s""" + Instant.now() + """
              </span>
            </footer>
            </body></html>
            """;
    }

    private static String renderShotMiniSvg(double widthM, double depthM, JSONArray props, JSONArray cast, JSONObject shot) {
        double vw = 360, vh = 202;
        double pad = 20;
        double sc = Math.min((vw - pad * 2) / widthM, (vh - pad * 2) / depthM);
        double ox = (vw - widthM * sc) / 2.0;
        double oz = (vh - depthM * sc) / 2.0;
        StringBuilder s = new StringBuilder();
        s.append("<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 360 202'>");
        s.append("<rect width='360' height='202' fill='#091119'/>");
        s.append(String.format(Locale.US, "<rect x='%.1f' y='%.1f' width='%.1f' height='%.1f' fill='#0e1b26' stroke='#2b4c61' stroke-width='1.5'/>",
            ox, oz, widthM * sc, depthM * sc));

        for (int i = 0; i < props.length(); i++) {
            JSONObject pr = props.getJSONObject(i);
            double rx = ox + (pr.optDouble("x", 0) - pr.optDouble("w", 1) / 2.0) * sc;
            double rz = oz + (pr.optDouble("z", 0) - pr.optDouble("d", 1) / 2.0) * sc;
            double rw = pr.optDouble("w", 1) * sc;
            double rd = pr.optDouble("d", 1) * sc;
            String col = safeColor(pr.optString("color", "#64748b"));
            s.append(String.format(Locale.US, "<rect x='%.1f' y='%.1f' width='%.1f' height='%.1f' fill='%s' fill-opacity='0.78' stroke='#cbd5e1' stroke-width='1'/>",
                rx, rz, rw, rd, col));
            s.append(String.format(Locale.US, "<text x='%.1f' y='%.1f' fill='#f1f5f9' font-size='8.5' font-family='system-ui'>%s</text>",
                rx + 3, rz + 10, esc(pr.optString("name", ""))));
        }

        JSONArray moves = shot.optJSONArray("actorMoves") != null ? shot.getJSONArray("actorMoves") : new JSONArray();
        for (int i = 0; i < cast.length(); i++) {
            JSONObject a = cast.getJSONObject(i);
            String id = a.optString("id", "");
            String col = safeColor(a.optString("color", "#2dd4bf"));
            JSONObject mv = null;
            for (int j = 0; j < moves.length(); j++) {
                if (id.equals(moves.getJSONObject(j).optString("actorId", ""))) { mv = moves.getJSONObject(j); break; }
            }
            if (mv != null && mv.has("from") && mv.has("to")) {
                double x0 = ox + mv.getJSONArray("from").getDouble(0) * sc;
                double z0 = oz + mv.getJSONArray("from").getDouble(1) * sc;
                double x1 = ox + mv.getJSONArray("to").getDouble(0) * sc;
                double z1 = oz + mv.getJSONArray("to").getDouble(1) * sc;
                s.append(String.format(Locale.US, "<line x1='%.1f' y1='%.1f' x2='%.1f' y2='%.1f' stroke='%s' stroke-width='2' stroke-dasharray='4 3'/>",
                    x0, z0, x1, z1, col));
                s.append(String.format(Locale.US, "<circle cx='%.1f' cy='%.1f' r='5' fill='%s' fill-opacity='0.45' stroke='%s' stroke-width='1.2'/>",
                    x0, z0, col, col));
                s.append(String.format(Locale.US, "<circle cx='%.1f' cy='%.1f' r='7.5' fill='%s' stroke='#ffffff' stroke-width='1.5'/>",
                    x1, z1, col));
                s.append(String.format(Locale.US, "<text x='%.1f' y='%.1f' fill='#ffffff' font-size='9' font-weight='bold' font-family='system-ui'>%s</text>",
                    x1 + 10, z1 + 3, esc(a.optString("name", id))));
            }
        }
        s.append("</svg>");
        return s.toString();
    }

    private static String safeColor(String raw) {
        return raw != null && raw.matches("#[0-9a-fA-F]{3,8}") ? raw : "#2dd4bf";
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }
}
