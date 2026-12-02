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
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Phase 11: Automatic pre-edit file snapshots, unified line-by-line diffs for approval cards,
 * and one-click atomic rollback checkpoints under runtime-v2/checkpoints/.
 */
final class CheckpointStoreV2 {
    private static final int MAX_CHECKPOINTS = 100;
    private static final int MAX_DIFF_LINES = 160;
    private static final int MAX_DIFF_INPUT_LINES = 1200;

    private final Path checkpointsDir;
    private final AgencyPermissionPolicy policy;
    private final EventStreamBus eventBus;

    CheckpointStoreV2(Path project, AgencyPermissionPolicy policy, EventStreamBus eventBus) throws IOException {
        this.checkpointsDir = project.resolve("runtime-v2").resolve("checkpoints");
        this.policy = policy;
        this.eventBus = eventBus;
        Files.createDirectories(this.checkpointsDir);
    }

    void registerTools(ToolRegistryV2 registry) {
        registry.register(new ToolRegistryV2.ToolSpec(
            "fs.checkpoints",
            "workspace-fs",
            "List recent automatic pre-edit file checkpoints available for one-click rollback.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject().put("type", "object").put("properties", new JSONObject()
                .put("limit", new JSONObject().put("type", "integer").put("minimum", 1).put("maximum", 100))),
            args -> list(args.optInt("limit", 25))
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "fs.revert",
            "workspace-fs",
            "Restore a workspace file to its exact pre-edit checkpoint snapshot (or remove a newly created file).",
            AgencyPermissionPolicy.RiskTier.WORKSPACE_WRITE,
            new JSONObject().put("type", "object")
                .put("properties", new JSONObject()
                    .put("checkpointId", new JSONObject().put("type", "string").put("description", "Checkpoint ID from fs.write/fs.patch or fs.checkpoints")))
                .put("required", new JSONArray().put("checkpointId")),
            args -> revert(args.getString("checkpointId"))
        ));
    }

    /** Computes a live green/red diff preview for a pending fs.write or fs.patch approval. */
    JSONObject previewForApproval(String toolName, JSONObject args) {
        try {
            if ("fs.write".equals(toolName)) {
                Path target = policy.resolveScopedPath(args.getString("path"), true);
                String before = Files.isRegularFile(target) ? Files.readString(target, StandardCharsets.UTF_8) : "";
                String after = args.optString("content", "");
                return computeDiff(before, after, target.getFileName().toString())
                    .put("existedBefore", Files.isRegularFile(target))
                    .put("path", target.toString());
            }
            if ("fs.patch".equals(toolName)) {
                Path target = policy.resolveScopedPath(args.getString("path"), false);
                if (!Files.isRegularFile(target)) return null;
                String before = Files.readString(target, StandardCharsets.UTF_8);
                String find = args.optString("target", "");
                String repl = args.optString("replacement", "");
                boolean all = args.optBoolean("replaceAll", false);
                String after = find.isEmpty() ? before : (all ? before.replace(find, repl) : replaceFirstLiteral(before, find, repl));
                return computeDiff(before, after, target.getFileName().toString())
                    .put("existedBefore", true)
                    .put("path", target.toString());
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    /** Captures the pre-edit state of a file immediately before fs.write / fs.patch executes. */
    synchronized JSONObject captureBefore(Path file, String tool, String summary) throws IOException {
        Files.createDirectories(checkpointsDir);
        String id = "cp-" + Instant.now().toEpochMilli() + "-" + UUID.randomUUID().toString().substring(0, 6);
        boolean existed = Files.isRegularFile(file);
        String beforeSha = "";
        int beforeBytes = 0;
        if (existed) {
            byte[] data = Files.readAllBytes(file);
            beforeBytes = data.length;
            beforeSha = WorkspaceFsTools.sha256(data);
            Files.write(checkpointsDir.resolve(id + ".before"), data);
        }
        JSONObject meta = new JSONObject()
            .put("id", id)
            .put("path", file.toAbsolutePath().normalize().toString())
            .put("fileName", file.getFileName().toString())
            .put("tool", tool)
            .put("summary", summary == null ? "" : summary)
            .put("existedBefore", existed)
            .put("beforeSha256", beforeSha)
            .put("beforeBytes", beforeBytes)
            .put("afterSha256", "")
            .put("reverted", false)
            .put("createdAt", Instant.now().toString());
        saveMeta(id, meta);
        pruneOld();
        return meta;
    }

    synchronized void recordAfter(String id, Path file, String afterSha, JSONObject diff) {
        try {
            Path metaPath = checkpointsDir.resolve(id + ".json");
            if (!Files.isRegularFile(metaPath)) return;
            JSONObject meta = new JSONObject(Files.readString(metaPath, StandardCharsets.UTF_8));
            meta.put("afterSha256", afterSha == null ? "" : afterSha);
            if (diff != null) {
                meta.put("addedLines", diff.optInt("addedLines", 0));
                meta.put("removedLines", diff.optInt("removedLines", 0));
            }
            saveMeta(id, meta);
            if (eventBus != null) {
                eventBus.publish("agency.v2.checkpoint", new JSONObject()
                    .put("action", "created")
                    .put("checkpoint", meta));
            }
        } catch (Exception ignored) {
        }
    }

    synchronized JSONObject list(int limit) throws IOException {
        int cap = Math.max(1, Math.min(MAX_CHECKPOINTS, limit));
        List<JSONObject> items = new ArrayList<>();
        if (Files.isDirectory(checkpointsDir)) {
            try (Stream<Path> s = Files.list(checkpointsDir)) {
                s.filter(p -> p.getFileName().toString().endsWith(".json"))
                 .sorted(Comparator.comparing((Path p) -> p.getFileName().toString()).reversed())
                 .limit(cap)
                 .forEach(p -> {
                     try {
                         items.add(new JSONObject(Files.readString(p, StandardCharsets.UTF_8)));
                     } catch (Exception ignored) {}
                 });
            }
        }
        return new JSONObject().put("ok", true).put("checkpoints", new JSONArray(items));
    }

    synchronized JSONObject revert(String checkpointId) throws IOException {
        String safeId = checkpointId == null ? "" : checkpointId.trim();
        if (!safeId.matches("cp-[0-9]+-[a-f0-9]{6}")) {
            throw new IllegalArgumentException("Invalid checkpointId: " + safeId);
        }
        Path metaPath = checkpointsDir.resolve(safeId + ".json");
        if (!Files.isRegularFile(metaPath)) {
            throw new IllegalArgumentException("Checkpoint not found: " + safeId);
        }
        JSONObject meta = new JSONObject(Files.readString(metaPath, StandardCharsets.UTF_8));
        Path target = policy.resolveScopedPath(meta.getString("path"), true);
        boolean existedBefore = meta.optBoolean("existedBefore", false);
        String action;
        if (existedBefore) {
            Path blob = checkpointsDir.resolve(safeId + ".before");
            if (!Files.isRegularFile(blob)) {
                throw new IOException("Checkpoint snapshot payload missing for " + safeId);
            }
            byte[] original = Files.readAllBytes(blob);
            String actualSha = WorkspaceFsTools.sha256(original);
            String expectedSha = meta.optString("beforeSha256", "");
            if (!expectedSha.isEmpty() && !expectedSha.equals(actualSha)) {
                throw new IOException("Checkpoint payload integrity mismatch for " + safeId);
            }
            if (target.getParent() != null) Files.createDirectories(target.getParent());
            Path tmp = target.resolveSibling(target.getFileName() + "." + UUID.randomUUID() + ".tmp");
            Files.write(tmp, original);
            Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            action = "restored";
        } else {
            Files.deleteIfExists(target);
            action = "deleted_new_file";
        }
        meta.put("reverted", true).put("revertedAt", Instant.now().toString());
        saveMeta(safeId, meta);
        if (eventBus != null) {
            eventBus.publish("agency.v2.checkpoint", new JSONObject()
                .put("action", "reverted")
                .put("checkpointId", safeId)
                .put("path", target.toString()));
        }
        return new JSONObject()
            .put("ok", true)
            .put("checkpointId", safeId)
            .put("action", action)
            .put("path", target.toString())
            .put("restoredSha256", meta.optString("beforeSha256", ""));
    }

    /** Pure-Java LCS line diff capped cleanly for approval previews. */
    static JSONObject computeDiff(String beforeText, String afterText, String label) {
        String[] a = beforeText == null || beforeText.isEmpty() ? new String[0] : beforeText.split("\r?\n", -1);
        String[] b = afterText == null || afterText.isEmpty() ? new String[0] : afterText.split("\r?\n", -1);

        JSONArray lines = new JSONArray();
        int added = 0;
        int removed = 0;
        boolean truncated = false;

        if (a.length <= MAX_DIFF_INPUT_LINES && b.length <= MAX_DIFF_INPUT_LINES && (long) a.length * b.length <= 250_000L) {
            int n = a.length, m = b.length;
            int[][] dp = new int[n + 1][m + 1];
            for (int i = n - 1; i >= 0; i--) {
                for (int j = m - 1; j >= 0; j--) {
                    dp[i][j] = a[i].equals(b[j]) ? dp[i + 1][j + 1] + 1 : Math.max(dp[i + 1][j], dp[i][j + 1]);
                }
            }
            List<JSONObject> allOps = new ArrayList<>();
            int i = 0, j = 0;
            while (i < n && j < m) {
                if (a[i].equals(b[j])) {
                    allOps.add(new JSONObject().put("op", " ").put("oldLine", i + 1).put("newLine", j + 1).put("text", a[i]));
                    i++; j++;
                } else if (dp[i + 1][j] >= dp[i][j + 1]) {
                    allOps.add(new JSONObject().put("op", "-").put("oldLine", i + 1).put("text", a[i]));
                    removed++; i++;
                } else {
                    allOps.add(new JSONObject().put("op", "+").put("newLine", j + 1).put("text", b[j]));
                    added++; j++;
                }
            }
            while (i < n) {
                allOps.add(new JSONObject().put("op", "-").put("oldLine", i + 1).put("text", a[i]));
                removed++; i++;
            }
            while (j < m) {
                allOps.add(new JSONObject().put("op", "+").put("newLine", j + 1).put("text", b[j]));
                added++; j++;
            }

            // Keep changed lines plus +/- 2 lines of surrounding context
            boolean[] keep = new boolean[allOps.size()];
            for (int k = 0; k < allOps.size(); k++) {
                if (!" ".equals(allOps.get(k).getString("op"))) {
                    for (int c = Math.max(0, k - 2); c <= Math.min(allOps.size() - 1, k + 2); c++) keep[c] = true;
                }
            }
            int lastKept = -1;
            for (int k = 0; k < allOps.size(); k++) {
                if (!keep[k]) continue;
                if (lastKept >= 0 && k > lastKept + 1) {
                    if (lines.length() < MAX_DIFF_LINES) {
                        lines.put(new JSONObject().put("op", "@").put("text", "..."));
                    }
                }
                if (lines.length() < MAX_DIFF_LINES) {
                    lines.put(allOps.get(k));
                } else {
                    truncated = true;
                }
                lastKept = k;
            }
        } else {
            // Large file fallback: compare prefix/suffix
            int prefix = 0;
            int minLen = Math.min(a.length, b.length);
            while (prefix < minLen && a[prefix].equals(b[prefix])) prefix++;
            int suffix = 0;
            while (suffix < (minLen - prefix) && a[a.length - 1 - suffix].equals(b[b.length - 1 - suffix])) suffix++;
            removed = a.length - prefix - suffix;
            added = b.length - prefix - suffix;
            for (int i = prefix; i < a.length - suffix && lines.length() < MAX_DIFF_LINES / 2; i++) {
                lines.put(new JSONObject().put("op", "-").put("oldLine", i + 1).put("text", a[i]));
            }
            for (int j = prefix; j < b.length - suffix && lines.length() < MAX_DIFF_LINES; j++) {
                lines.put(new JSONObject().put("op", "+").put("newLine", j + 1).put("text", b[j]));
            }
            truncated = (added + removed) > lines.length();
        }

        return new JSONObject()
            .put("label", label == null ? "" : label)
            .put("addedLines", added)
            .put("removedLines", removed)
            .put("truncated", truncated)
            .put("summary", "+" + added + " / -" + removed + " lines")
            .put("lines", lines);
    }

    private void saveMeta(String id, JSONObject meta) throws IOException {
        Path dest = checkpointsDir.resolve(id + ".json");
        Path tmp = checkpointsDir.resolve(id + "." + UUID.randomUUID() + ".tmp");
        Files.writeString(tmp, meta.toString(2), StandardCharsets.UTF_8);
        Files.move(tmp, dest, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    private void pruneOld() {
        try (Stream<Path> s = Files.list(checkpointsDir)) {
            List<Path> metas = s.filter(p -> p.getFileName().toString().endsWith(".json"))
                .sorted(Comparator.comparing((Path p) -> p.getFileName().toString()).reversed())
                .toList();
            for (int i = MAX_CHECKPOINTS; i < metas.size(); i++) {
                Path m = metas.get(i);
                String base = m.getFileName().toString().replace(".json", "");
                Files.deleteIfExists(m);
                Files.deleteIfExists(checkpointsDir.resolve(base + ".before"));
            }
        } catch (Exception ignored) {
        }
    }

    private static String replaceFirstLiteral(String source, String target, String replacement) {
        int idx = source.indexOf(target);
        if (idx < 0) return source;
        return source.substring(0, idx) + replacement + source.substring(idx + target.length());
    }
}
