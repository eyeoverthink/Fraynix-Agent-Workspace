package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

/**
 * Phase 15: Unified 100% loopback Creative Studio Hub connecting Fraynix Agent Workspace
 * to the user's free local creation systems:
 *  - fraymus-video-studio (:8790 — 11 free video/short/comic/music-video recipes + Cast Sheets + QA)
 *  - fraymus-fly-io / Nodular Workspace (:3001 — Nodular FLUX/upscaler workflows, Library, Logic Chain)
 *  - chandra-fraymus (:3000 — 133+ autonomous agents, 56 skills, 12 pipelines)
 */
final class CreativeStudioBridgeV2 {
    private final Path configFile;
    private String videoStudioUrl = "http://127.0.0.1:8790";
    private String nodularUrl = "http://127.0.0.1:3001";
    private String chandraUrl = "http://127.0.0.1:3000";

    CreativeStudioBridgeV2(Path project) throws IOException {
        Path v2Dir = project.resolve("runtime-v2");
        Files.createDirectories(v2Dir);
        this.configFile = v2Dir.resolve("studios-config.json");
        loadIfPresent();
    }

    void registerTools(ToolRegistryV2 registry) {
        registry.register(new ToolRegistryV2.ToolSpec(
            "studio.status",
            "studios",
            "Probe local loopback creation studios (fraymus-video-studio, fraymus-fly-io Nodular Workspace, chandra-fraymus) for live availability.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("{\"type\":\"object\",\"properties\":{},\"additionalProperties\":false}"),
            args -> status()
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "videoStudio.render",
            "studios",
            "Submit a markdown script & recipe (story-short, cartoon-director, explainer, 8bit, 2bit, comic-strip, cosmos, music-video) to local fraymus-video-studio on loopback.",
            AgencyPermissionPolicy.RiskTier.WORKSPACE_WRITE,
            new JSONObject("""
                {"type":"object","properties":{"recipe":{"type":"string"},"script":{"type":"string"},"format":{"type":"string","enum":["16:9","9:16","1:1"]},"voice":{"type":"string"},"proxyFirst":{"type":"boolean"}},"required":["recipe","script"],"additionalProperties":false}
                """),
            this::renderVideoStudio
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "nodular.runWorkflow",
            "studios",
            "Invoke a local fraymus-fly-io Nodular workflow (FLUX image, background remover, 4K upscaler, Story Shorts, or Logic Chain) on loopback.",
            AgencyPermissionPolicy.RiskTier.WORKSPACE_WRITE,
            new JSONObject("""
                {"type":"object","properties":{"workflowId":{"type":"string"},"inputs":{"type":"object"}},"required":["workflowId"],"additionalProperties":false}
                """),
            this::runNodularWorkflow
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "nodular.library",
            "studios",
            "List saved images, clips, briefs, and Logic Chain artifacts from local fraymus-fly-io Nodular Library.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("{\"type\":\"object\",\"properties\":{},\"additionalProperties\":false}"),
            args -> readNodularLibrary()
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "chandra.dispatch",
            "studios",
            "Send a structured creative/research task or pipeline invocation to local chandra-fraymus on loopback.",
            AgencyPermissionPolicy.RiskTier.WORKSPACE_WRITE,
            new JSONObject("""
                {"type":"object","properties":{"endpoint":{"type":"string","description":"Relative loopback API path (default /api/pipelines/run)"},"payload":{"type":"object"}},"required":["payload"],"additionalProperties":false}
                """),
            this::dispatchChandra
        ));
    }

    synchronized JSONObject configJson() {
        return new JSONObject()
            .put("videoStudioUrl", videoStudioUrl)
            .put("nodularUrl", nodularUrl)
            .put("chandraUrl", chandraUrl);
    }

    synchronized JSONObject updateConfig(JSONObject patch) throws IOException {
        if (patch != null) {
            if (patch.has("videoStudioUrl")) videoStudioUrl = NomadBridgeV2.validateLoopbackUrl(patch.getString("videoStudioUrl"));
            if (patch.has("nodularUrl")) nodularUrl = NomadBridgeV2.validateLoopbackUrl(patch.getString("nodularUrl"));
            if (patch.has("chandraUrl")) chandraUrl = NomadBridgeV2.validateLoopbackUrl(patch.getString("chandraUrl"));
            save();
        }
        return new JSONObject().put("ok", true).put("config", configJson());
    }

    JSONObject status() {
        JSONObject cfg = configJson();
        return new JSONObject()
            .put("ok", true)
            .put("config", cfg)
            .put("studios", new JSONObject()
                .put("videoStudio", probe(cfg.getString("videoStudioUrl") + "/health") || probe(cfg.getString("videoStudioUrl") + "/"))
                .put("nodular", probe(cfg.getString("nodularUrl") + "/health"))
                .put("chandra", probe(cfg.getString("chandraUrl") + "/health") || probe(cfg.getString("chandraUrl") + "/")));
    }

    JSONObject renderVideoStudio(JSONObject args) throws IOException {
        String base = configJson().getString("videoStudioUrl");
        String recipe = args.getString("recipe").trim();
        String path = "cartoon-director".equalsIgnoreCase(recipe) ? "/nexus/episode" : "/render";
        JSONObject payload = new JSONObject()
            .put("recipe", recipe)
            .put("script", args.getString("script"))
            .put("format", args.optString("format", "16:9"))
            .put("voice", args.optString("voice", "piper"))
            .put("proxyFirst", args.optBoolean("proxyFirst", true));
        HttpRes res = httpPost(base + path, payload.toString());
        if (res.status < 200 || res.status >= 300) {
            throw new IOException("fraymus-video-studio returned HTTP " + res.status + ": " + res.body);
        }
        return wrapResponse("videoStudio", path, res.body);
    }

    JSONObject runNodularWorkflow(JSONObject args) throws IOException {
        String wfId = args.getString("workflowId").trim();
        if (!wfId.matches("[a-zA-Z0-9._-]{1,100}")) throw new IllegalArgumentException("Invalid workflowId");
        String base = configJson().getString("nodularUrl");
        JSONObject body = args.optJSONObject("inputs") != null ? args.getJSONObject("inputs") : new JSONObject();
        String path = "/api/workflows/" + wfId + "/run";
        HttpRes res = httpPost(base + path, body.toString());
        if (res.status < 200 || res.status >= 300) {
            throw new IOException("fraymus-fly-io Nodular workflow returned HTTP " + res.status + ": " + res.body);
        }
        return wrapResponse("nodular", path, res.body);
    }

    JSONObject readNodularLibrary() throws IOException {
        String base = configJson().getString("nodularUrl");
        HttpRes res = httpGet(base + "/api/library");
        if (res.status < 200 || res.status >= 300) {
            throw new IOException("fraymus-fly-io Library returned HTTP " + res.status);
        }
        return wrapResponse("nodular", "/api/library", res.body);
    }

    JSONObject dispatchChandra(JSONObject args) throws IOException {
        String ep = args.optString("endpoint", "/api/pipelines/run").trim();
        if (!ep.startsWith("/") || ep.contains("..") || ep.contains("://")) {
            throw new IllegalArgumentException("endpoint must be a safe relative path starting with '/'");
        }
        String base = configJson().getString("chandraUrl");
        HttpRes res = httpPost(base + ep, args.getJSONObject("payload").toString());
        if (res.status < 200 || res.status >= 300) {
            throw new IOException("chandra-fraymus returned HTTP " + res.status + ": " + res.body);
        }
        return wrapResponse("chandra", ep, res.body);
    }

    private static JSONObject wrapResponse(String studio, String endpoint, String body) {
        String trimmed = body == null ? "" : body.trim();
        JSONObject out = new JSONObject().put("ok", true).put("studio", studio).put("endpoint", endpoint);
        if (trimmed.startsWith("{")) out.put("response", new JSONObject(trimmed));
        else if (trimmed.startsWith("[")) out.put("items", new JSONArray(trimmed));
        else out.put("text", trimmed);
        return out;
    }

    private boolean probe(String url) {
        try {
            HttpRes r = httpGet(url);
            return r.status >= 200 && r.status < 500;
        } catch (Exception e) {
            return false;
        }
    }

    private record HttpRes(int status, String body) {}

    private static HttpRes httpGet(String url) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) URI.create(url).toURL().openConnection();
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(1500);
        conn.setReadTimeout(4000);
        try {
            int code = conn.getResponseCode();
            var st = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            return new HttpRes(code, st == null ? "" : new String(st.readAllBytes(), StandardCharsets.UTF_8));
        } finally {
            conn.disconnect();
        }
    }

    private static HttpRes httpPost(String url, String json) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) URI.create(url).toURL().openConnection();
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setDoOutput(true);
        conn.setConnectTimeout(2000);
        conn.setReadTimeout(15_000);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(json.getBytes(StandardCharsets.UTF_8));
        }
        try {
            int code = conn.getResponseCode();
            var st = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            return new HttpRes(code, st == null ? "" : new String(st.readAllBytes(), StandardCharsets.UTF_8));
        } finally {
            conn.disconnect();
        }
    }

    private void loadIfPresent() {
        if (!Files.isRegularFile(configFile)) return;
        try {
            JSONObject obj = new JSONObject(Files.readString(configFile, StandardCharsets.UTF_8));
            if (obj.has("videoStudioUrl")) videoStudioUrl = NomadBridgeV2.validateLoopbackUrl(obj.getString("videoStudioUrl"));
            if (obj.has("nodularUrl")) nodularUrl = NomadBridgeV2.validateLoopbackUrl(obj.getString("nodularUrl"));
            if (obj.has("chandraUrl")) chandraUrl = NomadBridgeV2.validateLoopbackUrl(obj.getString("chandraUrl"));
        } catch (Exception ignored) {}
    }

    private void save() throws IOException {
        Path tmp = configFile.resolveSibling("studios-config." + UUID.randomUUID() + ".tmp");
        Files.writeString(tmp, configJson().toString(2), StandardCharsets.UTF_8);
        Files.move(tmp, configFile, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }
}
