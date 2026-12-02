package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Scoped workspace filesystem and read-only Git tools for private local models.
 * Every path is canonicalized and verified inside AgencyPermissionPolicy workspaceRoots.
 */
final class WorkspaceFsTools {
    private static final Set<String> SKIP_DIRS = Set.of(".git", "node_modules", "build", "dist", "target", "__pycache__", ".gradle", ".venv");
    private static final int MAX_READ_BYTES = 256_000;
    private static final int MAX_WRITE_BYTES = 1_000_000;

    private WorkspaceFsTools() {}

    static void registerAll(ToolRegistryV2 registry, AgencyPermissionPolicy policy) {
        registerAll(registry, policy, null);
    }

    static void registerAll(ToolRegistryV2 registry, AgencyPermissionPolicy policy, CheckpointStoreV2 checkpoints) {
        registry.register(new ToolRegistryV2.ToolSpec(
            "fs.list",
            "workspace-fs",
            "List files and subdirectories inside a granted workspace directory.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("""
                {"type":"object","properties":{"path":{"type":"string"},"maxDepth":{"type":"integer","minimum":1,"maximum":6},"limit":{"type":"integer","minimum":1,"maximum":500}},"additionalProperties":false}
                """),
            args -> listDir(policy, args)
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "fs.read",
            "workspace-fs",
            "Read UTF-8 text lines from a file inside a granted workspace root, returning line numbers and SHA-256.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("""
                {"type":"object","properties":{"path":{"type":"string"},"startLine":{"type":"integer","minimum":1},"endLine":{"type":"integer","minimum":1}},"required":["path"],"additionalProperties":false}
                """),
            args -> readFile(policy, args)
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "fs.search",
            "workspace-fs",
            "Search UTF-8 files for a literal or regex query inside a granted workspace directory.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("""
                {"type":"object","properties":{"query":{"type":"string"},"path":{"type":"string"},"regex":{"type":"boolean"},"limit":{"type":"integer","minimum":1,"maximum":200}},"required":["query"],"additionalProperties":false}
                """),
            args -> searchFiles(policy, args)
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "fs.write",
            "workspace-fs",
            "Atomically create or overwrite a UTF-8 file inside a granted workspace root with before/after SHA-256 receipts.",
            AgencyPermissionPolicy.RiskTier.WORKSPACE_WRITE,
            new JSONObject("""
                {"type":"object","properties":{"path":{"type":"string"},"content":{"type":"string"},"createParents":{"type":"boolean"}},"required":["path","content"],"additionalProperties":false}
                """),
            args -> writeFile(policy, checkpoints, args)
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "fs.patch",
            "workspace-fs",
            "Replace an exact target text block inside a workspace file with optional expectedSha256 conflict protection.",
            AgencyPermissionPolicy.RiskTier.WORKSPACE_WRITE,
            new JSONObject("""
                {"type":"object","properties":{"path":{"type":"string"},"target":{"type":"string"},"replacement":{"type":"string"},"expectedSha256":{"type":"string"},"replaceAll":{"type":"boolean"}},"required":["path","target","replacement"],"additionalProperties":false}
                """),
            args -> patchFile(policy, checkpoints, args)
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "git.status",
            "git",
            "Run non-interactive git status --short --branch inside a granted workspace directory.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("""
                {"type":"object","properties":{"path":{"type":"string"}},"additionalProperties":false}
                """),
            args -> runGit(policy, args.optString("path", "."), List.of("git", "status", "--short", "--branch"))
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "git.diff",
            "git",
            "Run non-interactive git diff inside a granted workspace directory.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("""
                {"type":"object","properties":{"path":{"type":"string"},"staged":{"type":"boolean"},"file":{"type":"string"}},"additionalProperties":false}
                """),
            args -> {
                List<String> cmd = new ArrayList<>(List.of("git", "diff"));
                if (args.optBoolean("staged", false)) cmd.add("--cached");
                String file = args.optString("file", "").trim();
                if (!file.isEmpty()) {
                    cmd.add("--");
                    cmd.add(file);
                }
                return runGit(policy, args.optString("path", "."), cmd);
            }
        ));
    }

    private static JSONObject listDir(AgencyPermissionPolicy policy, JSONObject args) throws IOException {
        Path root = policy.resolveScopedPath(args.optString("path", "."), false);
        if (!Files.isDirectory(root)) throw new IOException("Not a directory: " + root);
        int maxDepth = args.optInt("maxDepth", 2);
        int limit = args.optInt("limit", 200);
        JSONArray entries = new JSONArray();
        boolean[] truncated = {false};

        Files.walkFileTree(root, Set.of(), maxDepth, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                if (!dir.equals(root)) {
                    String name = dir.getFileName().toString();
                    if (SKIP_DIRS.contains(name)) return FileVisitResult.SKIP_SUBTREE;
                    if (entries.length() >= limit) { truncated[0] = true; return FileVisitResult.TERMINATE; }
                    entries.put(new JSONObject().put("path", root.relativize(dir).toString().replace('\\', '/')).put("type", "dir"));
                }
                return FileVisitResult.CONTINUE;
            }
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                if (entries.length() >= limit) { truncated[0] = true; return FileVisitResult.TERMINATE; }
                entries.put(new JSONObject()
                    .put("path", root.relativize(file).toString().replace('\\', '/'))
                    .put("type", "file")
                    .put("bytes", attrs.size()));
                return FileVisitResult.CONTINUE;
            }
        });
        return new JSONObject()
            .put("root", root.toString())
            .put("count", entries.length())
            .put("truncated", truncated[0])
            .put("entries", entries);
    }

    private static JSONObject readFile(AgencyPermissionPolicy policy, JSONObject args) throws IOException {
        Path file = policy.resolveScopedPath(args.getString("path"), false);
        if (!Files.isRegularFile(file)) throw new IOException("Not a regular file: " + file);
        long size = Files.size(file);
        if (size > MAX_READ_BYTES * 4L) throw new IOException("File exceeds 1 MB read safety limit (" + size + " bytes)");
        byte[] bytes = Files.readAllBytes(file);
        if (looksBinary(bytes)) throw new IOException("Binary file cannot be read as UTF-8 text: " + file);
        String sha = sha256(bytes);
        String text = new String(bytes, StandardCharsets.UTF_8);
        String[] lines = text.split("\r?\n", -1);
        int start = Math.max(1, args.optInt("startLine", 1));
        int end = Math.min(lines.length, args.optInt("endLine", Math.min(lines.length, start + 399)));
        StringBuilder out = new StringBuilder();
        for (int i = start; i <= end; i++) {
            if (out.length() > MAX_READ_BYTES) break;
            out.append(i).append(": ").append(lines[i - 1]).append('\n');
        }
        return new JSONObject()
            .put("path", file.toString())
            .put("sha256", sha)
            .put("bytes", bytes.length)
            .put("totalLines", lines.length)
            .put("startLine", start)
            .put("endLine", end)
            .put("content", out.toString());
    }

    private static JSONObject searchFiles(AgencyPermissionPolicy policy, JSONObject args) throws IOException {
        Path root = policy.resolveScopedPath(args.optString("path", "."), false);
        String query = args.getString("query");
        if (query.isEmpty()) throw new IllegalArgumentException("Search query cannot be empty");
        boolean isRegex = args.optBoolean("regex", false);
        int limit = args.optInt("limit", 80);
        Pattern pattern = isRegex ? Pattern.compile(query, Pattern.CASE_INSENSITIVE) : null;
        String lowerQuery = query.toLowerCase(Locale.ROOT);
        JSONArray hits = new JSONArray();
        boolean[] truncated = {false};

        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                if (!dir.equals(root) && SKIP_DIRS.contains(dir.getFileName().toString())) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                return FileVisitResult.CONTINUE;
            }
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                if (attrs.size() > 512_000) return FileVisitResult.CONTINUE;
                try {
                    byte[] bytes = Files.readAllBytes(file);
                    if (looksBinary(bytes)) return FileVisitResult.CONTINUE;
                    String content = new String(bytes, StandardCharsets.UTF_8);
                    String[] lines = content.split("\r?\n", -1);
                    String rel = root.relativize(file).toString().replace('\\', '/');
                    for (int i = 0; i < lines.length; i++) {
                        String line = lines[i];
                        boolean matched = isRegex
                            ? pattern.matcher(line).find()
                            : line.toLowerCase(Locale.ROOT).contains(lowerQuery);
                        if (matched) {
                            hits.put(new JSONObject()
                                .put("path", rel.isEmpty() ? file.getFileName().toString() : rel)
                                .put("line", i + 1)
                                .put("text", line.length() > 300 ? line.substring(0, 300) + "..." : line));
                            if (hits.length() >= limit) {
                                truncated[0] = true;
                                return FileVisitResult.TERMINATE;
                            }
                        }
                    }
                } catch (Exception ignored) {}
                return FileVisitResult.CONTINUE;
            }
        });
        return new JSONObject()
            .put("root", root.toString())
            .put("query", query)
            .put("count", hits.length())
            .put("truncated", truncated[0])
            .put("hits", hits);
    }

    private static JSONObject writeFile(AgencyPermissionPolicy policy, CheckpointStoreV2 checkpoints, JSONObject args) throws IOException {
        Path file = policy.resolveScopedPath(args.getString("path"), true);
        String content = args.getString("content");
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_WRITE_BYTES) throw new IllegalArgumentException("Content exceeds 1 MB write limit");
        if (args.optBoolean("createParents", true) && file.getParent() != null) {
            Files.createDirectories(file.getParent());
        }
        String beforeText = Files.isRegularFile(file) ? Files.readString(file, StandardCharsets.UTF_8) : "";
        String beforeSha = Files.isRegularFile(file) ? sha256(Files.readAllBytes(file)) : "";
        JSONObject cp = checkpoints == null ? null : checkpoints.captureBefore(file, "fs.write", "Write " + bytes.length + " bytes");
        Path tmp = file.resolveSibling(file.getFileName() + "." + UUID.randomUUID() + ".tmp");
        Files.write(tmp, bytes);
        Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        String afterSha = sha256(bytes);
        JSONObject diff = CheckpointStoreV2.computeDiff(beforeText, content, file.getFileName().toString());
        if (cp != null) checkpoints.recordAfter(cp.getString("id"), file, afterSha, diff);
        JSONObject out = new JSONObject()
            .put("path", file.toString())
            .put("bytes", bytes.length)
            .put("beforeSha256", beforeSha)
            .put("afterSha256", afterSha)
            .put("diff", diff);
        if (cp != null) out.put("checkpointId", cp.getString("id"));
        return out;
    }

    private static JSONObject patchFile(AgencyPermissionPolicy policy, CheckpointStoreV2 checkpoints, JSONObject args) throws IOException {
        Path file = policy.resolveScopedPath(args.getString("path"), false);
        if (!Files.isRegularFile(file)) throw new IOException("File does not exist: " + file);
        byte[] beforeBytes = Files.readAllBytes(file);
        String beforeSha = sha256(beforeBytes);
        String expected = args.optString("expectedSha256", "").trim();
        if (!expected.isEmpty() && !expected.equals(beforeSha)) {
            throw new IllegalStateException("File changed since read (expected " + expected + ", actual " + beforeSha + ")");
        }
        String original = new String(beforeBytes, StandardCharsets.UTF_8);
        String target = args.getString("target");
        String replacement = args.getString("replacement");
        if (target.isEmpty()) throw new IllegalArgumentException("Patch target cannot be empty");
        int count = countOccurrences(original, target);
        if (count == 0) throw new IllegalArgumentException("Patch target not found in " + file.getFileName());
        boolean replaceAll = args.optBoolean("replaceAll", false);
        if (count > 1 && !replaceAll) {
            throw new IllegalArgumentException("Patch target matched " + count + " times; narrow target or set replaceAll: true");
        }
        String updated = replaceAll ? original.replace(target, replacement) : replaceFirstLiteral(original, target, replacement);
        byte[] afterBytes = updated.getBytes(StandardCharsets.UTF_8);
        JSONObject cp = checkpoints == null ? null : checkpoints.captureBefore(file, "fs.patch", "Patch " + file.getFileName());
        Path tmp = file.resolveSibling(file.getFileName() + "." + UUID.randomUUID() + ".tmp");
        Files.write(tmp, afterBytes);
        Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        String afterSha = sha256(afterBytes);
        JSONObject diff = CheckpointStoreV2.computeDiff(original, updated, file.getFileName().toString());
        if (cp != null) checkpoints.recordAfter(cp.getString("id"), file, afterSha, diff);
        JSONObject out = new JSONObject()
            .put("path", file.toString())
            .put("replacements", replaceAll ? count : 1)
            .put("beforeSha256", beforeSha)
            .put("afterSha256", afterSha)
            .put("diff", diff);
        if (cp != null) out.put("checkpointId", cp.getString("id"));
        return out;
    }

    private static JSONObject runGit(AgencyPermissionPolicy policy, String rawPath, List<String> cmd) throws Exception {
        Path cwd = policy.resolveScopedPath(rawPath, false);
        if (!Files.isDirectory(cwd)) cwd = cwd.getParent();
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.directory(cwd.toFile());
        pb.environment().put("GIT_TERMINAL_PROMPT", "0");
        pb.environment().remove("FRAYNIX_WORKSPACE_TOKEN");
        pb.redirectErrorStream(true);
        Process p = pb.start();
        byte[] out;
        try (var in = p.getInputStream()) {
            out = in.readNBytes(65_536);
        }
        if (!p.waitFor(15, TimeUnit.SECONDS)) {
            p.destroyForcibly();
            throw new IOException("git timed out after 15s");
        }
        String text = new String(out, StandardCharsets.UTF_8);
        return new JSONObject()
            .put("cwd", cwd.toString())
            .put("exitCode", p.exitValue())
            .put("output", text)
            .put("sha256", sha256(out));
    }

    private static int countOccurrences(String haystack, String needle) {
        int count = 0, idx = 0;
        while ((idx = haystack.indexOf(needle, idx)) >= 0) { count++; idx += needle.length(); }
        return count;
    }

    private static String replaceFirstLiteral(String haystack, String needle, String replacement) {
        int idx = haystack.indexOf(needle);
        return haystack.substring(0, idx) + replacement + haystack.substring(idx + needle.length());
    }

    static boolean looksBinary(byte[] bytes) {
        int check = Math.min(bytes.length, 4096);
        for (int i = 0; i < check; i++) if (bytes[i] == 0) return true;
        return false;
    }

    static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
