package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Persistent long-term semantic Memory Vault for offline private models.
 * Backed by dense local embeddings (e.g. nomic-embed-text:v1.5) + lexical hybrid scoring,
 * with atomic SHA-256 checked persistence and pin/forget controls.
 */
final class MemoryVaultV2 {
    private static final Pattern WORD = Pattern.compile("[a-z0-9_]{2,}");
    private static final int MAX_MEMORIES = 2000;

    private static final class Entry {
        final String id;
        String title;
        String content;
        List<String> tags;
        String source;
        boolean pinned;
        int importance;
        String createdAt;
        String updatedAt;
        double[] vector;
        Map<String, Integer> terms;

        Entry(String id, String title, String content, List<String> tags, String source,
              boolean pinned, int importance, String createdAt, String updatedAt, double[] vector) {
            this.id = id;
            this.title = title;
            this.content = content;
            this.tags = List.copyOf(tags);
            this.source = source;
            this.pinned = pinned;
            this.importance = importance;
            this.createdAt = createdAt;
            this.updatedAt = updatedAt;
            this.vector = vector;
            this.terms = tokenize(title + " " + content + " " + String.join(" ", tags));
        }

        JSONObject toSummaryJson() {
            return new JSONObject()
                .put("id", id)
                .put("title", title)
                .put("content", content)
                .put("tags", new JSONArray(tags))
                .put("source", source)
                .put("pinned", pinned)
                .put("importance", importance)
                .put("hasVector", vector != null && vector.length > 0)
                .put("createdAt", createdAt)
                .put("updatedAt", updatedAt);
        }

        JSONObject toStorageJson() {
            JSONObject obj = toSummaryJson();
            if (vector != null && vector.length > 0) {
                JSONArray vec = new JSONArray();
                for (double v : vector) vec.put(v);
                obj.put("vector", vec);
            }
            return obj;
        }

        static Entry fromJson(JSONObject obj) {
            List<String> tags = new ArrayList<>();
            JSONArray rawTags = obj.optJSONArray("tags");
            if (rawTags != null) for (int i = 0; i < rawTags.length(); i++) tags.add(rawTags.optString(i, ""));
            double[] vec = null;
            JSONArray rawVec = obj.optJSONArray("vector");
            if (rawVec != null && !rawVec.isEmpty()) {
                vec = new double[rawVec.length()];
                for (int i = 0; i < rawVec.length(); i++) vec[i] = rawVec.getDouble(i);
            }
            return new Entry(
                obj.getString("id"),
                obj.optString("title", ""),
                obj.getString("content"),
                tags,
                obj.optString("source", "user"),
                obj.optBoolean("pinned", false),
                obj.optInt("importance", 3),
                obj.optString("createdAt", ""),
                obj.optString("updatedAt", ""),
                vec
            );
        }
    }

    private final Path vaultFile;
    private final LocalRagStore.EmbeddingProvider embedder;
    private final EventStreamBus eventBus;
    private final List<Entry> entries = new ArrayList<>();
    private String activeEmbeddingModel = "";
    private int dimensions = 0;

    MemoryVaultV2(Path project, LocalRagStore.EmbeddingProvider embedder, EventStreamBus eventBus) throws IOException {
        Path v2Dir = project.resolve("runtime-v2");
        Files.createDirectories(v2Dir);
        this.vaultFile = v2Dir.resolve("memory-vault.json");
        this.embedder = embedder;
        this.eventBus = eventBus;
        loadIfPresent();
    }

    void registerTools(ToolRegistryV2 registry) {
        registry.register(new ToolRegistryV2.ToolSpec(
            "memory.remember",
            "memory",
            "Persist a durable fact, decision, user preference, or project finding into the long-term semantic Memory Vault.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("""
                {"type":"object","properties":{"title":{"type":"string"},"content":{"type":"string"},"tags":{"type":"array","items":{"type":"string"}},"pinned":{"type":"boolean"},"importance":{"type":"integer","minimum":1,"maximum":5}},"required":["content"],"additionalProperties":false}
                """),
            args -> remember(args, "agent")
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "memory.recall",
            "memory",
            "Semantically search the long-term Memory Vault for relevant prior facts, preferences, and project knowledge.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("""
                {"type":"object","properties":{"query":{"type":"string"},"topK":{"type":"integer","minimum":1,"maximum":20}},"required":["query"],"additionalProperties":false}
                """),
            this::recall
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "memory.list",
            "memory",
            "List stored long-term memories (optionally filtered by tag or pinned status).",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("""
                {"type":"object","properties":{"tag":{"type":"string"},"pinnedOnly":{"type":"boolean"}},"additionalProperties":false}
                """),
            this::list
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "memory.forget",
            "memory",
            "Delete a stored memory entry by its ID.",
            AgencyPermissionPolicy.RiskTier.WORKSPACE_WRITE,
            new JSONObject("{\"type\":\"object\",\"properties\":{\"id\":{\"type\":\"string\"}},\"required\":[\"id\"],\"additionalProperties\":false}"),
            args -> forget(args.getString("id"))
        ));
    }

    private void loadIfPresent() {
        if (!Files.isRegularFile(vaultFile)) return;
        try {
            JSONObject env = AgentFiles042.read(vaultFile, 64_000_000);
            JSONObject data = env.getJSONObject("data");
            if (!"java-agent-042-v1".equals(env.getString("format")) || !WorldFrames.hash(data).equals(env.getString("sha256"))) {
                return;
            }
            activeEmbeddingModel = data.optString("embeddingModel", "");
            dimensions = data.optInt("dimensions", 0);
            JSONArray raw = data.optJSONArray("entries");
            if (raw != null) {
                for (int i = 0; i < raw.length(); i++) entries.add(Entry.fromJson(raw.getJSONObject(i)));
            }
        } catch (Exception ignored) {}
    }

    private void saveUnlocked() throws IOException {
        JSONArray arr = new JSONArray();
        for (Entry e : entries) arr.put(e.toStorageJson());
        JSONObject data = new JSONObject()
            .put("embeddingModel", activeEmbeddingModel)
            .put("dimensions", dimensions)
            .put("entries", arr);
        AgentFiles042.write(vaultFile, new JSONObject()
            .put("format", "java-agent-042-v1")
            .put("sha256", WorldFrames.hash(data))
            .put("data", data));
    }

    synchronized JSONObject remember(JSONObject input, String defaultSource) throws IOException {
        String content = input.getString("content").trim();
        if (content.isEmpty()) throw new IllegalArgumentException("Memory content cannot be empty");
        if (content.length() > 8000) throw new IllegalArgumentException("Memory content exceeds 8000 chars");
        String title = input.optString("title", "").trim();
        if (title.isEmpty()) title = content.length() > 56 ? content.substring(0, 56) + "…" : content;
        List<String> tags = new ArrayList<>();
        JSONArray rawTags = input.optJSONArray("tags");
        if (rawTags != null) {
            for (int i = 0; i < rawTags.length(); i++) {
                String t = rawTags.optString(i, "").trim().toLowerCase(Locale.ROOT);
                if (!t.isEmpty()) tags.add(t);
            }
        }
        boolean pinned = input.optBoolean("pinned", false);
        int importance = Math.min(5, Math.max(1, input.optInt("importance", 3)));
        String source = input.optString("source", defaultSource);
        String now = Instant.now().toString();

        double[] vec = null;
        if (embedder != null) {
            try {
                var batch = embedder.embed(List.of(title + "\n" + content));
                if (batch != null && !batch.vectors().isEmpty()) {
                    vec = batch.vectors().get(0);
                    activeEmbeddingModel = batch.modelName();
                    dimensions = vec.length;
                }
            } catch (Exception ignored) {}
        }

        if (entries.size() >= MAX_MEMORIES) {
            // Evict oldest unpinned entry
            entries.stream().filter(e -> !e.pinned).findFirst().ifPresent(entries::remove);
        }
        Entry created = new Entry("mem-" + UUID.randomUUID().toString().substring(0, 10),
            title, content, tags, source, pinned, importance, now, now, vec);
        entries.add(created);
        saveUnlocked();
        publishUpdated();
        return created.toSummaryJson();
    }

    synchronized JSONObject list(JSONObject filter) {
        String tag = filter == null ? "" : filter.optString("tag", "").trim().toLowerCase(Locale.ROOT);
        boolean pinnedOnly = filter != null && filter.optBoolean("pinnedOnly", false);
        List<Entry> matched = new ArrayList<>();
        for (Entry e : entries) {
            if (pinnedOnly && !e.pinned) continue;
            if (!tag.isEmpty() && !e.tags.contains(tag)) continue;
            matched.add(e);
        }
        matched.sort(Comparator.comparing((Entry e) -> !e.pinned)
            .thenComparing((Entry e) -> e.updatedAt, Comparator.reverseOrder()));
        JSONArray out = new JSONArray();
        for (Entry e : matched) out.put(e.toSummaryJson());
        return new JSONObject()
            .put("count", out.length())
            .put("embeddingModel", activeEmbeddingModel)
            .put("dimensions", dimensions)
            .put("memories", out);
    }

    synchronized JSONObject pin(String id, boolean pinned) throws IOException {
        Entry target = entries.stream().filter(e -> e.id.equals(id)).findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Memory not found: " + id));
        target.pinned = pinned;
        target.updatedAt = Instant.now().toString();
        saveUnlocked();
        publishUpdated();
        return target.toSummaryJson();
    }

    synchronized JSONObject forget(String id) throws IOException {
        boolean removed = entries.removeIf(e -> e.id.equals(id));
        if (!removed) throw new IllegalArgumentException("Memory not found: " + id);
        saveUnlocked();
        publishUpdated();
        return new JSONObject().put("deleted", id).put("remaining", entries.size());
    }

    synchronized JSONObject recall(JSONObject input) {
        String query = input.getString("query").trim();
        if (query.isEmpty()) throw new IllegalArgumentException("Recall query cannot be empty");
        int topK = Math.min(20, Math.max(1, input.optInt("topK", 5)));

        double[] qVec = null;
        boolean usedDense = false;
        if (embedder != null && dimensions > 0) {
            try {
                var batch = embedder.embed(List.of(query));
                if (batch != null && !batch.vectors().isEmpty() && batch.vectors().get(0).length == dimensions) {
                    qVec = batch.vectors().get(0);
                    usedDense = true;
                }
            } catch (Exception ignored) {}
        }

        Map<String, Integer> qTerms = tokenize(query);
        record Scored(Entry entry, double score) {}
        List<Scored> scored = new ArrayList<>();
        for (Entry e : entries) {
            double lex = lexical(qTerms, e.terms);
            double dense = (usedDense && e.vector != null && e.vector.length == qVec.length)
                ? Math.max(0.0, cosine(qVec, e.vector)) : 0.0;
            double boost = (e.pinned ? 0.08 : 0.0) + (e.importance * 0.01);
            double total = (usedDense ? (0.72 * dense + 0.28 * lex) : lex) + boost;
            if (total > 0.05 || e.pinned) scored.add(new Scored(e, total));
        }
        scored.sort(Comparator.comparingDouble((Scored s) -> s.score).reversed());

        JSONArray hits = new JSONArray();
        for (int i = 0; i < Math.min(topK, scored.size()); i++) {
            Scored s = scored.get(i);
            hits.put(s.entry.toSummaryJson().put("score", Math.round(s.score * 10000.0) / 10000.0));
        }
        return new JSONObject()
            .put("query", query)
            .put("mode", usedDense ? "hybrid-dense+lexical" : "lexical-only")
            .put("embeddingModel", activeEmbeddingModel)
            .put("hits", hits);
    }

    synchronized String promptContext(String goal) {
        if (entries.isEmpty()) return "";
        JSONArray hits = (goal == null || goal.isBlank())
            ? list(new JSONObject().put("pinnedOnly", true)).getJSONArray("memories")
            : recall(new JSONObject().put("query", goal).put("topK", 5)).getJSONArray("hits");
        if (hits.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < hits.length(); i++) {
            JSONObject h = hits.getJSONObject(i);
            sb.append("- [").append(h.getString("id")).append(h.optBoolean("pinned") ? " PINNED" : "").append("] ")
                .append(h.optString("title")).append(": ").append(h.optString("content")).append('\n');
        }
        return sb.toString();
    }

    private void publishUpdated() {
        if (eventBus != null) eventBus.publish("memory.updated", list(new JSONObject()));
    }

    private static Map<String, Integer> tokenize(String text) {
        Map<String, Integer> m = new HashMap<>();
        Matcher matcher = WORD.matcher(text.toLowerCase(Locale.ROOT));
        while (matcher.find()) m.merge(matcher.group(), 1, Integer::sum);
        return m;
    }

    private static double lexical(Map<String, Integer> q, Map<String, Integer> d) {
        if (q.isEmpty() || d.isEmpty()) return 0.0;
        double hits = 0;
        Set<String> seen = new HashSet<>(q.keySet());
        for (String term : seen) {
            int tf = d.getOrDefault(term, 0);
            if (tf > 0) hits += 1.0 + Math.min(1.0, Math.log1p(tf) / 3.0);
        }
        return Math.min(1.0, hits / (seen.size() * 1.5));
    }

    private static double cosine(double[] a, double[] b) {
        double dot = 0, na = 0, nb = 0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            na += a[i] * a[i];
            nb += b[i] * b[i];
        }
        double denom = Math.sqrt(na) * Math.sqrt(nb);
        return denom == 0 ? 0.0 : dot / denom;
    }
}
