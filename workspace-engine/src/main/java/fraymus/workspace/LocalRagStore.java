package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Persistent local hybrid RAG index (dense local embeddings + lexical BM25-like scoring).
 * Uses installed local embedding models (e.g., nomic-embed-text:v1.5 via Ollama /api/embed
 * or OpenAI-compatible /v1/embeddings) with graceful pure-lexical fallback when model-free.
 */
final class LocalRagStore {
    @FunctionalInterface
    interface EmbeddingProvider {
        EmbeddingBatch embed(List<String> texts) throws Exception;
    }

    record EmbeddingBatch(String modelName, List<double[]> vectors) {}

    private static final class Chunk {
        final String path;
        final String fileSha256;
        final int startLine;
        final int endLine;
        final String text;
        final double[] vector;
        final Map<String, Integer> terms;

        Chunk(String path, String fileSha256, int startLine, int endLine, String text, double[] vector) {
            this.path = path;
            this.fileSha256 = fileSha256;
            this.startLine = startLine;
            this.endLine = endLine;
            this.text = text;
            this.vector = vector;
            this.terms = tokenize(text);
        }

        JSONObject toJson() {
            JSONObject obj = new JSONObject()
                .put("path", path)
                .put("fileSha256", fileSha256)
                .put("startLine", startLine)
                .put("endLine", endLine)
                .put("text", text);
            if (vector != null && vector.length > 0) {
                JSONArray vec = new JSONArray();
                for (double v : vector) vec.put(v);
                obj.put("vector", vec);
            }
            return obj;
        }

        static Chunk fromJson(JSONObject obj) {
            double[] vec = null;
            JSONArray rawVec = obj.optJSONArray("vector");
            if (rawVec != null && !rawVec.isEmpty()) {
                vec = new double[rawVec.length()];
                for (int i = 0; i < rawVec.length(); i++) vec[i] = rawVec.getDouble(i);
            }
            return new Chunk(
                obj.getString("path"),
                obj.optString("fileSha256", ""),
                obj.optInt("startLine", 1),
                obj.optInt("endLine", 1),
                obj.getString("text"),
                vec
            );
        }
    }

    private static final Set<String> SKIP_DIRS = Set.of(".git", "node_modules", "build", "dist", "target", "__pycache__", ".gradle", ".venv");
    private static final Set<String> INDEXABLE_EXT = Set.of(
        "md", "txt", "pdf", "java", "js", "mjs", "cjs", "ts", "tsx", "jsx", "py", "json", "yaml", "yml",
        "toml", "xml", "html", "css", "sql", "sh", "ps1", "bat", "gradle", "c", "cpp", "h", "rs", "go", "csv"
    );
    private static final Pattern WORD_PATTERN = Pattern.compile("[a-z0-9_]{2,}");
    private static final int MAX_CHUNKS = 4000;
    private static final int CHUNK_CHARS = 1000;
    private static final int OVERLAP_CHARS = 150;

    private final Path indexFile;
    private final AgencyPermissionPolicy policy;
    private final EmbeddingProvider embedder;
    private final List<Chunk> chunks = new ArrayList<>();
    private final Map<String, String> indexedFileHashes = new LinkedHashMap<>();
    private String activeEmbeddingModel = "";
    private int vectorDimensions = 0;
    private String updatedAt = "";

    LocalRagStore(Path project, AgencyPermissionPolicy policy, EmbeddingProvider embedder) throws IOException {
        Path v2Dir = project.resolve("runtime-v2");
        Files.createDirectories(v2Dir);
        this.indexFile = v2Dir.resolve("rag-index.json");
        this.policy = policy;
        this.embedder = embedder;
        loadIfPresent();
    }

    void registerTools(ToolRegistryV2 registry) {
        registry.register(new ToolRegistryV2.ToolSpec(
            "rag.status",
            "rag",
            "Read local hybrid RAG index statistics, indexed file count, chunk count, and active embedding model.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("{\"type\":\"object\",\"properties\":{},\"additionalProperties\":false}"),
            args -> status()
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "rag.index",
            "rag",
            "Index text/code/markdown files inside a granted workspace directory into the local offline RAG index.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("""
                {"type":"object","properties":{"path":{"type":"string"},"maxFiles":{"type":"integer","minimum":1,"maximum":500}},"additionalProperties":false}
                """),
            this::indexPath
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "rag.query",
            "rag",
            "Run hybrid semantic + lexical search across locally indexed workspace files.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("""
                {"type":"object","properties":{"query":{"type":"string"},"topK":{"type":"integer","minimum":1,"maximum":20}},"required":["query"],"additionalProperties":false}
                """),
            this::query
        ));
    }

    private void loadIfPresent() {
        if (!Files.isRegularFile(indexFile)) return;
        try {
            JSONObject envelope = AgentFiles042.read(indexFile, 64_000_000);
            JSONObject data = envelope.getJSONObject("data");
            if (!"java-agent-042-v1".equals(envelope.getString("format")) || !WorldFrames.hash(data).equals(envelope.getString("sha256"))) {
                return;
            }
            activeEmbeddingModel = data.optString("embeddingModel", "");
            vectorDimensions = data.optInt("dimensions", 0);
            updatedAt = data.optString("updatedAt", "");
            JSONArray rawChunks = data.optJSONArray("chunks");
            if (rawChunks != null) {
                for (int i = 0; i < rawChunks.length(); i++) {
                    Chunk c = Chunk.fromJson(rawChunks.getJSONObject(i));
                    chunks.add(c);
                    if (!c.fileSha256.isEmpty()) indexedFileHashes.put(c.path, c.fileSha256);
                }
            }
        } catch (Exception ignored) {
            // Start fresh if index file is incompatible.
        }
    }

    private void saveUnlocked() throws IOException {
        JSONArray arr = new JSONArray();
        for (Chunk c : chunks) arr.put(c.toJson());
        JSONObject data = new JSONObject()
            .put("embeddingModel", activeEmbeddingModel)
            .put("dimensions", vectorDimensions)
            .put("updatedAt", updatedAt)
            .put("chunks", arr);
        // RAG index with dense vectors can exceed 4MB; use direct atomic write + sha256 envelope
        AgentFiles042.write(indexFile, new JSONObject()
            .put("format", "java-agent-042-v1")
            .put("sha256", WorldFrames.hash(data))
            .put("data", data));
    }

    synchronized JSONObject status() {
        return new JSONObject()
            .put("files", indexedFileHashes.size())
            .put("chunks", chunks.size())
            .put("embeddingModel", activeEmbeddingModel)
            .put("dimensions", vectorDimensions)
            .put("updatedAt", updatedAt);
    }

    synchronized JSONObject indexPath(JSONObject args) throws Exception {
        Path root = policy.resolveScopedPath(args == null ? "." : args.optString("path", "."), false);
        int maxFiles = args == null ? 200 : args.optInt("maxFiles", 200);
        List<Path> files = new ArrayList<>();

        if (Files.isRegularFile(root)) {
            files.add(root);
        } else {
            Files.walkFileTree(root, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                    if (!dir.equals(root) && SKIP_DIRS.contains(dir.getFileName().toString())) return FileVisitResult.SKIP_SUBTREE;
                    return FileVisitResult.CONTINUE;
                }
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                    if (files.size() >= maxFiles) return FileVisitResult.TERMINATE;
                    long maxSize = file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".pdf") ? 16_000_000L : 512_000L;
                    if (attrs.size() > 0 && attrs.size() <= maxSize && isIndexable(file)) {
                        files.add(file);
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
        }

        int indexedNow = 0;
        int skippedUnchanged = 0;
        int newChunksCount = 0;

        for (Path file : files) {
            if (chunks.size() >= MAX_CHUNKS) break;
            byte[] bytes = Files.readAllBytes(file);
            boolean isPdf = file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".pdf");
            if (!isPdf && WorkspaceFsTools.looksBinary(bytes)) continue;
            String sha = WorkspaceFsTools.sha256(bytes);
            String key = file.toString();
            if (sha.equals(indexedFileHashes.get(key))) {
                skippedUnchanged++;
                continue;
            }
            String content = isPdf ? extractPdfText(file, bytes) : new String(bytes, StandardCharsets.UTF_8);
            if (content == null || content.isBlank()) continue;
            // Replace old chunks for this file
            chunks.removeIf(c -> c.path.equals(key));
            List<RawChunk> rawChunks = chunkFile(content);
            if (rawChunks.isEmpty()) continue;

            List<String> texts = new ArrayList<>(rawChunks.size());
            for (RawChunk rc : rawChunks) texts.add(rc.text);

            List<double[]> vectors = null;
            if (embedder != null) {
                try {
                    EmbeddingBatch batch = embedder.embed(texts);
                    if (batch != null && batch.vectors().size() == texts.size()) {
                        vectors = batch.vectors();
                        activeEmbeddingModel = batch.modelName();
                        if (!vectors.isEmpty()) vectorDimensions = vectors.get(0).length;
                    }
                } catch (Exception ignored) {
                    // Graceful fallback to pure lexical indexing if no embedding model is online.
                }
            }

            for (int i = 0; i < rawChunks.size() && chunks.size() < MAX_CHUNKS; i++) {
                RawChunk rc = rawChunks.get(i);
                double[] vec = vectors != null ? vectors.get(i) : null;
                chunks.add(new Chunk(key, sha, rc.startLine, rc.endLine, rc.text, vec));
                newChunksCount++;
            }
            indexedFileHashes.put(key, sha);
            indexedNow++;
        }

        updatedAt = Instant.now().toString();
        saveUnlocked();
        return status()
            .put("indexedFiles", indexedNow)
            .put("skippedUnchanged", skippedUnchanged)
            .put("addedChunks", newChunksCount)
            .put("root", root.toString());
    }

    synchronized JSONObject query(JSONObject args) {
        String q = args.getString("query").trim();
        if (q.isEmpty()) throw new IllegalArgumentException("Query cannot be empty");
        int topK = args.optInt("topK", 6);

        double[] queryVec = null;
        boolean usedDense = false;
        if (embedder != null && vectorDimensions > 0) {
            try {
                EmbeddingBatch batch = embedder.embed(List.of(q));
                if (batch != null && !batch.vectors().isEmpty() && batch.vectors().get(0).length == vectorDimensions) {
                    queryVec = batch.vectors().get(0);
                    usedDense = true;
                }
            } catch (Exception ignored) {}
        }

        Map<String, Integer> qTerms = tokenize(q);
        record Scored(Chunk chunk, double score, double denseScore, double lexicalScore) {}
        List<Scored> scored = new ArrayList<>(chunks.size());

        for (Chunk c : chunks) {
            double lex = lexicalScore(qTerms, c.terms);
            double dense = (usedDense && c.vector != null && c.vector.length == queryVec.length)
                ? Math.max(0.0, cosine(queryVec, c.vector))
                : 0.0;
            double combined = usedDense ? (0.72 * dense + 0.28 * lex) : lex;
            if (combined > 0.01) {
                scored.add(new Scored(c, combined, dense, lex));
            }
        }
        scored.sort(Comparator.comparingDouble((Scored s) -> s.score).reversed());

        JSONArray hits = new JSONArray();
        for (int i = 0; i < Math.min(topK, scored.size()); i++) {
            Scored s = scored.get(i);
            hits.put(new JSONObject()
                .put("path", s.chunk.path)
                .put("startLine", s.chunk.startLine)
                .put("endLine", s.chunk.endLine)
                .put("score", Math.round(s.score * 10000.0) / 10000.0)
                .put("denseScore", Math.round(s.denseScore * 10000.0) / 10000.0)
                .put("lexicalScore", Math.round(s.lexicalScore * 10000.0) / 10000.0)
                .put("fileSha256", s.chunk.fileSha256)
                .put("text", s.chunk.text));
        }

        return new JSONObject()
            .put("query", q)
            .put("mode", usedDense ? "hybrid-dense+lexical" : "lexical-only")
            .put("embeddingModel", activeEmbeddingModel)
            .put("totalChunks", chunks.size())
            .put("hits", hits);
    }

    private record RawChunk(int startLine, int endLine, String text) {}

    private static List<RawChunk> chunkFile(String content) {
        String[] lines = content.split("\r?\n", -1);
        List<RawChunk> out = new ArrayList<>();
        int lineIdx = 0;
        while (lineIdx < lines.length) {
            int startLine = lineIdx + 1;
            StringBuilder sb = new StringBuilder();
            while (lineIdx < lines.length && sb.length() < CHUNK_CHARS) {
                if (sb.length() > 0) sb.append('\n');
                sb.append(lines[lineIdx]);
                lineIdx++;
            }
            String chunkText = sb.toString().trim();
            if (!chunkText.isEmpty()) {
                out.add(new RawChunk(startLine, lineIdx, chunkText));
            }
            if (lineIdx < lines.length && OVERLAP_CHARS > 0) {
                // Step back a few lines for overlap
                int backChars = 0;
                int backLines = 0;
                while (lineIdx - backLines > startLine && backChars < OVERLAP_CHARS) {
                    backLines++;
                    backChars += lines[lineIdx - backLines].length() + 1;
                }
                lineIdx -= backLines;
            }
        }
        return out;
    }

    private static String extractPdfText(Path file, byte[] bytes) {
        try {
            String extracted = new brain_architecture.kernel.OptionalPdfTextExtractor().extractAll(file);
            if (extracted != null && !extracted.isBlank()) return extracted;
        } catch (Exception ignored) {}
        // Pure-Java offline fallback for uncompressed PDF literal text strings: (Hello) Tj
        String latin = new String(bytes, StandardCharsets.ISO_8859_1);
        Matcher m = Pattern.compile("\\(([^()\\\\]{3,200})\\)\\s*Tj").matcher(latin);
        StringBuilder sb = new StringBuilder();
        while (m.find() && sb.length() < 200_000) {
            String text = m.group(1).replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]", " ").trim();
            if (!text.isEmpty()) sb.append(text).append('\n');
        }
        return sb.toString();
    }

    private static boolean isIndexable(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        int dot = name.lastIndexOf('.');
        if (dot < 0) return name.equals("readme") || name.equals("makefile") || name.equals("dockerfile");
        return INDEXABLE_EXT.contains(name.substring(dot + 1));
    }

    private static Map<String, Integer> tokenize(String text) {
        Map<String, Integer> map = new HashMap<>();
        Matcher m = WORD_PATTERN.matcher(text.toLowerCase(Locale.ROOT));
        while (m.find()) {
            map.merge(m.group(), 1, Integer::sum);
        }
        return map;
    }

    private static double lexicalScore(Map<String, Integer> query, Map<String, Integer> doc) {
        if (query.isEmpty() || doc.isEmpty()) return 0.0;
        double hits = 0.0;
        Set<String> seen = new HashSet<>(query.keySet());
        for (String term : seen) {
            int tf = doc.getOrDefault(term, 0);
            if (tf > 0) {
                hits += 1.0 + Math.min(1.0, Math.log1p(tf) / 3.0);
            }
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
