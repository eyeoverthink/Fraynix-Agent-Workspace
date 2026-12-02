package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Phase 13: 100% loopback-only connector for Project NOMAD (Node for Offline Media, Archives, and Data).
 * Bridges private local models in Fraynix to local Kiwix (.ZIM offline Wikipedia/WikiMed/iFixit),
 * Qdrant vector collections, FlatNotes markdown notes, and the NOMAD Command Center.
 */
final class NomadBridgeV2 {
    private static final Set<String> LOOPBACK_HOSTS = Set.of("127.0.0.1", "localhost", "::1", "[::1]");
    private static final Pattern LINK_PATTERN = Pattern.compile("(?is)<a[^>]+href=[\"']([^\"']+)[\"'][^>]*>(.*?)</a>");

    private final Path configFile;
    private final LocalRagStore.EmbeddingProvider embedder;
    private String commandCenterUrl = "http://127.0.0.1:8080";
    private String kiwixUrl = "http://127.0.0.1:8090";
    private String qdrantUrl = "http://127.0.0.1:6333";
    private String flatNotesUrl = "http://127.0.0.1:8085";

    NomadBridgeV2(Path project, LocalRagStore.EmbeddingProvider embedder) throws IOException {
        Path v2Dir = project.resolve("runtime-v2");
        Files.createDirectories(v2Dir);
        this.configFile = v2Dir.resolve("nomad-config.json");
        this.embedder = embedder;
        loadIfPresent();
    }

    void registerTools(ToolRegistryV2 registry) {
        registry.register(new ToolRegistryV2.ToolSpec(
            "nomad.status",
            "nomad",
            "Probe local Project NOMAD loopback services (Command Center, Kiwix ZIM server, Qdrant vector DB, FlatNotes) and list Qdrant collections.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("{\"type\":\"object\",\"properties\":{},\"additionalProperties\":false}"),
            args -> status()
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "nomad.kiwixSearch",
            "nomad",
            "Search local offline Kiwix .ZIM archives (Wikipedia, WikiMed, iFixit, survival/technical manuals) on loopback.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("""
                {"type":"object","properties":{"query":{"type":"string"},"limit":{"type":"integer","minimum":1,"maximum":20}},"required":["query"],"additionalProperties":false}
                """),
            args -> kiwixSearch(args.getString("query"), args.optInt("limit", 8))
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "nomad.kiwixRead",
            "nomad",
            "Fetch and extract clean plain text from a local Kiwix offline article path returned by nomad.kiwixSearch.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("""
                {"type":"object","properties":{"path":{"type":"string"},"maxChars":{"type":"integer","minimum":200,"maximum":20000}},"required":["path"],"additionalProperties":false}
                """),
            args -> kiwixRead(args.getString("path"), args.optInt("maxChars", 6000))
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "nomad.qdrantSearch",
            "nomad",
            "Embed a query locally and run semantic vector search against a loopback Project NOMAD Qdrant collection.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("""
                {"type":"object","properties":{"collection":{"type":"string"},"query":{"type":"string"},"limit":{"type":"integer","minimum":1,"maximum":20}},"required":["collection","query"],"additionalProperties":false}
                """),
            args -> qdrantSearch(args.getString("collection"), args.getString("query"), args.optInt("limit", 6))
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "nomad.notesSearch",
            "nomad",
            "Search local Project NOMAD FlatNotes markdown notes on loopback.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("""
                {"type":"object","properties":{"term":{"type":"string"},"limit":{"type":"integer","minimum":1,"maximum":25}},"required":["term"],"additionalProperties":false}
                """),
            args -> notesSearch(args.getString("term"), args.optInt("limit", 10))
        ));
    }

    synchronized JSONObject configJson() {
        return new JSONObject()
            .put("commandCenterUrl", commandCenterUrl)
            .put("kiwixUrl", kiwixUrl)
            .put("qdrantUrl", qdrantUrl)
            .put("flatNotesUrl", flatNotesUrl);
    }

    synchronized JSONObject updateConfig(JSONObject patch) throws IOException {
        if (patch != null) {
            if (patch.has("commandCenterUrl")) commandCenterUrl = validateLoopbackUrl(patch.getString("commandCenterUrl"));
            if (patch.has("kiwixUrl")) kiwixUrl = validateLoopbackUrl(patch.getString("kiwixUrl"));
            if (patch.has("qdrantUrl")) qdrantUrl = validateLoopbackUrl(patch.getString("qdrantUrl"));
            if (patch.has("flatNotesUrl")) flatNotesUrl = validateLoopbackUrl(patch.getString("flatNotesUrl"));
            save();
        }
        return new JSONObject().put("ok", true).put("config", configJson());
    }

    JSONObject status() {
        JSONObject cfg = configJson();
        boolean ccUp = probe(cfg.getString("commandCenterUrl") + "/");
        boolean kiwixUp = probe(cfg.getString("kiwixUrl") + "/");
        boolean notesUp = probe(cfg.getString("flatNotesUrl") + "/");
        JSONArray collections = new JSONArray();
        boolean qdrantUp = false;
        try {
            HttpResult r = httpGet(cfg.getString("qdrantUrl") + "/collections");
            if (r.status >= 200 && r.status < 300) {
                qdrantUp = true;
                JSONObject parsed = new JSONObject(r.body);
                JSONObject result = parsed.optJSONObject("result");
                JSONArray raw = result == null ? null : result.optJSONArray("collections");
                if (raw != null) {
                    for (int i = 0; i < raw.length(); i++) {
                        JSONObject c = raw.optJSONObject(i);
                        if (c != null) collections.put(c.optString("name", ""));
                    }
                }
            }
        } catch (Exception ignored) {}

        return new JSONObject()
            .put("ok", true)
            .put("config", cfg)
            .put("services", new JSONObject()
                .put("commandCenter", ccUp)
                .put("kiwix", kiwixUp)
                .put("qdrant", qdrantUp)
                .put("flatNotes", notesUp))
            .put("qdrantCollections", collections);
    }

    JSONObject kiwixSearch(String query, int limit) throws IOException {
        String q = query == null ? "" : query.trim();
        if (q.isEmpty()) throw new IllegalArgumentException("query is required");
        String base = configJson().getString("kiwixUrl");
        String url = base + "/search?pattern=" + URLEncoder.encode(q, StandardCharsets.UTF_8) + "&pageLength=" + Math.min(20, Math.max(1, limit));
        HttpResult res = httpGet(url);
        if (res.status < 200 || res.status >= 300) {
            throw new IOException("Kiwix search failed (HTTP " + res.status + ") at " + base);
        }
        JSONArray hits = new JSONArray();
        Matcher m = LINK_PATTERN.matcher(res.body);
        while (m.find() && hits.length() < limit) {
            String href = m.group(1).trim();
            String title = LocalRagStore.stripHtml(m.group(2));
            if (href.isEmpty() || title.isEmpty() || href.startsWith("#") || href.startsWith("http://") || href.startsWith("https://")) continue;
            if (href.contains("/search?") || href.equals("/")) continue;
            hits.put(new JSONObject().put("title", title).put("path", href.startsWith("/") ? href : "/" + href));
        }
        return new JSONObject()
            .put("ok", true)
            .put("query", q)
            .put("count", hits.length())
            .put("hits", hits);
    }

    JSONObject kiwixRead(String path, int maxChars) throws IOException {
        String p = path == null ? "" : path.trim();
        if (p.isEmpty() || p.contains("://") || p.contains("..")) {
            throw new IllegalArgumentException("Provide a relative local Kiwix article path starting with '/'");
        }
        if (!p.startsWith("/")) p = "/" + p;
        String base = configJson().getString("kiwixUrl");
        HttpResult res = httpGet(base + p);
        if (res.status < 200 || res.status >= 300) {
            throw new IOException("Kiwix article read failed (HTTP " + res.status + ") for " + p);
        }
        String text = LocalRagStore.stripHtml(res.body);
        boolean truncated = text.length() > maxChars;
        if (truncated) text = text.substring(0, maxChars);
        return new JSONObject()
            .put("ok", true)
            .put("path", p)
            .put("truncated", truncated)
            .put("text", text);
    }

    JSONObject qdrantSearch(String collection, String query, int limit) throws Exception {
        String col = collection == null ? "" : collection.trim();
        if (!col.matches("[a-zA-Z0-9._-]{1,120}")) {
            throw new IllegalArgumentException("Invalid Qdrant collection name");
        }
        String q = query == null ? "" : query.trim();
        if (q.isEmpty()) throw new IllegalArgumentException("query is required");
        if (embedder == null) throw new IllegalStateException("Local embedding model is not configured");

        LocalRagStore.EmbeddingBatch batch = embedder.embed(List.of(q));
        if (batch == null || batch.vectors().isEmpty()) {
            throw new IllegalStateException("Local embedding model returned no vector for Qdrant query");
        }
        JSONArray vec = new JSONArray();
        for (double v : batch.vectors().get(0)) vec.put(v);
        JSONObject req = new JSONObject()
            .put("vector", vec)
            .put("limit", Math.max(1, Math.min(20, limit)))
            .put("with_payload", true);

        String base = configJson().getString("qdrantUrl");
        HttpResult res = httpPost(base + "/collections/" + URLEncoder.encode(col, StandardCharsets.UTF_8) + "/points/search", req.toString());
        if (res.status < 200 || res.status >= 300) {
            throw new IOException("Qdrant search failed (HTTP " + res.status + "): " + res.body);
        }
        JSONObject parsed = new JSONObject(res.body);
        JSONArray raw = parsed.optJSONArray("result");
        JSONArray hits = new JSONArray();
        if (raw != null) {
            for (int i = 0; i < raw.length(); i++) {
                JSONObject item = raw.optJSONObject(i);
                if (item == null) continue;
                hits.put(new JSONObject()
                    .put("id", item.opt("id"))
                    .put("score", item.optDouble("score", 0.0))
                    .put("payload", item.optJSONObject("payload") != null ? item.getJSONObject("payload") : new JSONObject()));
            }
        }
        return new JSONObject()
            .put("ok", true)
            .put("collection", col)
            .put("embeddingModel", batch.modelName())
            .put("hits", hits);
    }

    JSONObject notesSearch(String term, int limit) throws IOException {
        String t = term == null ? "" : term.trim();
        if (t.isEmpty()) throw new IllegalArgumentException("term is required");
        String base = configJson().getString("flatNotesUrl");
        HttpResult res = httpGet(base + "/api/search?term=" + URLEncoder.encode(t, StandardCharsets.UTF_8) + "&limit=" + Math.min(25, Math.max(1, limit)));
        if (res.status < 200 || res.status >= 300) {
            throw new IOException("FlatNotes search failed (HTTP " + res.status + ") at " + base);
        }
        String trimmed = res.body.trim();
        JSONArray notes = trimmed.startsWith("[") ? new JSONArray(trimmed) : new JSONObject(trimmed).optJSONArray("results", new JSONArray());
        return new JSONObject().put("ok", true).put("term", t).put("count", notes.length()).put("notes", notes);
    }

    static String validateLoopbackUrl(String raw) {
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty()) throw new IllegalArgumentException("Loopback URL cannot be empty");
        URI uri = URI.create(s);
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            throw new IllegalArgumentException("Only http/https loopback URLs are allowed: " + s);
        }
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        if (!LOOPBACK_HOSTS.contains(host)) {
            throw new SecurityException("Refusing non-loopback Project NOMAD URL (offline-only invariant): " + s);
        }
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }

    private boolean probe(String url) {
        try {
            HttpResult r = httpGet(url);
            return r.status >= 200 && r.status < 500;
        } catch (Exception e) {
            return false;
        }
    }

    private record HttpResult(int status, String body) {}

    private static HttpResult httpGet(String url) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) URI.create(url).toURL().openConnection();
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(2000);
        conn.setReadTimeout(4500);
        try {
            int code = conn.getResponseCode();
            var stream = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            String body = stream == null ? "" : new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            return new HttpResult(code, body);
        } finally {
            conn.disconnect();
        }
    }

    private static HttpResult httpPost(String url, String jsonBody) throws IOException {
        HttpURLConnection conn = (HttpURLConnection) URI.create(url).toURL().openConnection();
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setDoOutput(true);
        conn.setConnectTimeout(2000);
        conn.setReadTimeout(6000);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(jsonBody.getBytes(StandardCharsets.UTF_8));
        }
        try {
            int code = conn.getResponseCode();
            var stream = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            String body = stream == null ? "" : new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            return new HttpResult(code, body);
        } finally {
            conn.disconnect();
        }
    }

    private void loadIfPresent() {
        if (!Files.isRegularFile(configFile)) return;
        try {
            JSONObject obj = new JSONObject(Files.readString(configFile, StandardCharsets.UTF_8));
            if (obj.has("commandCenterUrl")) commandCenterUrl = validateLoopbackUrl(obj.getString("commandCenterUrl"));
            if (obj.has("kiwixUrl")) kiwixUrl = validateLoopbackUrl(obj.getString("kiwixUrl"));
            if (obj.has("qdrantUrl")) qdrantUrl = validateLoopbackUrl(obj.getString("qdrantUrl"));
            if (obj.has("flatNotesUrl")) flatNotesUrl = validateLoopbackUrl(obj.getString("flatNotesUrl"));
        } catch (Exception ignored) {}
    }

    private void save() throws IOException {
        Path tmp = configFile.resolveSibling("nomad-config." + UUID.randomUUID() + ".tmp");
        Files.writeString(tmp, configJson().toString(2), StandardCharsets.UTF_8);
        Files.move(tmp, configFile, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }
}
