package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Persistent, atomic capability & approval policy for offline private-model agency.
 * Governs granted workspace roots, three-tier approval modes (ask/auto/deny),
 * digest-bound pending approvals, and an append-only SHA-256 tool audit ledger.
 */
final class AgencyPermissionPolicy {
    enum RiskTier { READ_ONLY, WORKSPACE_WRITE, EXECUTION }

    record PendingApproval(
        String id,
        String tool,
        RiskTier riskTier,
        JSONObject args,
        String approvalSha256,
        String preview,
        String createdAt
    ) {
        JSONObject toJson() {
            return new JSONObject()
                .put("approvalId", id)
                .put("tool", tool)
                .put("riskTier", riskTier.name())
                .put("args", new JSONObject(args.toString()))
                .put("approvalSha256", approvalSha256)
                .put("preview", preview)
                .put("createdAt", createdAt);
        }
    }

    private final Path configFile;
    private final Path auditFile;
    private final Path defaultWorkspaceDir;
    private List<Path> workspaceRoots;
    private String readMode;   // auto | approve | deny
    private String writeMode;  // auto | approve | deny
    private String shellMode;  // auto | approve | deny
    private String mcpMode;    // auto | approve | deny
    private int shellTimeoutSeconds;

    private final Map<String, PendingApproval> pendingApprovals = new ConcurrentHashMap<>();
    private final Set<String> sessionApprovedTools = ConcurrentHashMap.newKeySet();

    AgencyPermissionPolicy(Path project) throws IOException {
        Path v2Dir = project.resolve("runtime-v2");
        Files.createDirectories(v2Dir);
        this.configFile = v2Dir.resolve("permissions.json");
        this.auditFile = v2Dir.resolve("tool-audit.jsonl");
        this.defaultWorkspaceDir = project.resolve("workspace-files").toAbsolutePath().normalize();
        Files.createDirectories(this.defaultWorkspaceDir);
        this.workspaceRoots = new ArrayList<>(List.of(this.defaultWorkspaceDir.toRealPath()));
        this.readMode = "auto";
        this.writeMode = "approve";
        this.shellMode = "approve";
        this.mcpMode = "approve";
        this.shellTimeoutSeconds = 60;
        loadIfPresent();
    }

    private void loadIfPresent() {
        if (!Files.isRegularFile(configFile)) return;
        try {
            applyUnlocked(AgentFiles042.loadChecked(configFile));
        } catch (Exception ignored) {
            // Keep safe defaults if permissions file is missing or corrupt.
        }
    }

    synchronized JSONObject read() {
        JSONArray roots = new JSONArray();
        for (Path p : workspaceRoots) roots.put(p.toString());
        JSONArray pending = new JSONArray();
        for (PendingApproval pa : pendingApprovals.values()) pending.put(pa.toJson());
        return new JSONObject()
            .put("workspaceRoots", roots)
            .put("readMode", readMode)
            .put("writeMode", writeMode)
            .put("shellMode", shellMode)
            .put("mcpMode", mcpMode)
            .put("shellTimeoutSeconds", shellTimeoutSeconds)
            .put("sessionApprovedTools", new JSONArray(sessionApprovedTools))
            .put("pendingApprovals", pending);
    }

    synchronized JSONObject update(JSONObject patch) throws IOException {
        if (patch == null || patch.isEmpty()) return read();
        applyUnlocked(patch);
        AgentFiles042.saveChecked(configFile, snapshotForDiskUnlocked());
        return read();
    }

    private JSONObject snapshotForDiskUnlocked() {
        JSONArray roots = new JSONArray();
        for (Path p : workspaceRoots) roots.put(p.toString());
        return new JSONObject()
            .put("workspaceRoots", roots)
            .put("readMode", readMode)
            .put("writeMode", writeMode)
            .put("shellMode", shellMode)
            .put("mcpMode", mcpMode)
            .put("shellTimeoutSeconds", shellTimeoutSeconds);
    }

    private void applyUnlocked(JSONObject patch) throws IOException {
        if (patch.has("readMode")) this.readMode = validateMode(patch.getString("readMode"), "readMode");
        if (patch.has("writeMode")) this.writeMode = validateMode(patch.getString("writeMode"), "writeMode");
        if (patch.has("shellMode")) this.shellMode = validateMode(patch.getString("shellMode"), "shellMode");
        if (patch.has("mcpMode")) this.mcpMode = validateMode(patch.getString("mcpMode"), "mcpMode");
        if (patch.has("shellTimeoutSeconds")) {
            int val = patch.getInt("shellTimeoutSeconds");
            if (val < 1 || val > 300) throw new IllegalArgumentException("shellTimeoutSeconds must be between 1 and 300");
            this.shellTimeoutSeconds = val;
        }
        if (patch.has("workspaceRoots")) {
            JSONArray raw = patch.getJSONArray("workspaceRoots");
            Set<Path> next = new LinkedHashSet<>();
            for (int i = 0; i < raw.length(); i++) {
                String item = raw.optString(i, "").trim();
                if (item.isEmpty()) continue;
                Path dir = Path.of(item).toAbsolutePath().normalize();
                if (!Files.isDirectory(dir)) throw new IllegalArgumentException("Granted workspace root does not exist or is not a directory: " + dir);
                next.add(dir.toRealPath());
            }
            if (next.isEmpty()) next.add(defaultWorkspaceDir.toRealPath());
            this.workspaceRoots = new ArrayList<>(next);
        }
        if (patch.has("addWorkspaceRoot")) {
            String item = patch.getString("addWorkspaceRoot").trim();
            if (!item.isEmpty()) {
                Path dir = Path.of(item).toAbsolutePath().normalize();
                if (!Files.isDirectory(dir)) throw new IllegalArgumentException("Directory does not exist: " + dir);
                Path real = dir.toRealPath();
                if (!this.workspaceRoots.contains(real)) this.workspaceRoots.add(real);
            }
        }
        if (patch.has("removeWorkspaceRoot")) {
            String item = patch.getString("removeWorkspaceRoot").trim();
            if (!item.isEmpty()) {
                Path target = Path.of(item).toAbsolutePath().normalize();
                this.workspaceRoots.removeIf(p -> p.equals(target) || p.toString().equalsIgnoreCase(item));
                if (this.workspaceRoots.isEmpty()) this.workspaceRoots.add(defaultWorkspaceDir.toRealPath());
            }
        }
        if (patch.has("trustProfile")) {
            String prof = patch.getString("trustProfile").trim().toLowerCase(java.util.Locale.ROOT);
            switch (prof) {
                case "read_only" -> {
                    this.readMode = "auto";
                    this.writeMode = "deny";
                    this.shellMode = "deny";
                    this.sessionApprovedTools.clear();
                }
                case "supervised" -> {
                    this.readMode = "auto";
                    this.writeMode = "approve";
                    this.shellMode = "approve";
                }
                case "autonomous_sandbox" -> {
                    this.readMode = "auto";
                    this.writeMode = "auto";
                    this.shellMode = "approve";
                }
                default -> throw new IllegalArgumentException("trustProfile must be read_only, supervised, or autonomous_sandbox");
            }
        }
        if (patch.optBoolean("clearSessionApprovals", false)) {
            sessionApprovedTools.clear();
        }
    }

    private static String validateMode(String value, String field) {
        String v = value == null ? "" : value.trim().toLowerCase(java.util.Locale.ROOT);
        if (!Set.of("auto", "approve", "deny").contains(v)) {
            throw new IllegalArgumentException(field + " must be auto, approve, or deny");
        }
        return v;
    }

    synchronized List<Path> workspaceRoots() { return List.copyOf(workspaceRoots); }
    synchronized Path primaryRoot() { return workspaceRoots.get(0); }
    synchronized int shellTimeoutSeconds() { return shellTimeoutSeconds; }

    /**
     * Resolves a user/model path strictly inside one of the granted workspace roots.
     * Rejects path traversal ("..") and symlink escapes outside granted roots.
     */
    synchronized Path resolveScopedPath(String rawPath, boolean allowNonExistentLeaf) throws IOException {
        Path candidate;
        if (rawPath == null || rawPath.isBlank() || ".".equals(rawPath.trim())) {
            candidate = primaryRoot();
        } else {
            Path parsed = Path.of(rawPath.trim());
            candidate = parsed.isAbsolute() ? parsed.normalize() : primaryRoot().resolve(parsed).normalize();
        }

        Path canonical;
        if (Files.exists(candidate)) {
            canonical = candidate.toRealPath();
        } else if (allowNonExistentLeaf) {
            Path probe = candidate;
            List<Path> tail = new ArrayList<>();
            while (probe != null && !Files.exists(probe)) {
                Path fileName = probe.getFileName();
                if (fileName == null) break;
                tail.add(0, fileName);
                probe = probe.getParent();
            }
            if (probe == null || !Files.exists(probe)) {
                throw new SecurityException("Target path parent does not exist inside any granted workspace root: " + rawPath);
            }
            Path resolvedParent = probe.toRealPath();
            for (Path part : tail) resolvedParent = resolvedParent.resolve(part);
            canonical = resolvedParent.normalize();
        } else {
            throw new IOException("Path does not exist: " + candidate);
        }

        for (Path root : workspaceRoots) {
            if (canonical.startsWith(root)) return canonical;
        }
        throw new SecurityException("Access denied: path is outside granted workspace roots (" + canonical + ")");
    }

    synchronized String decisionFor(String toolName, String category, RiskTier tier) {
        if (sessionApprovedTools.contains(toolName)) return "auto";
        if ("mcp".equals(category)) {
            if ("deny".equals(mcpMode)) return "deny";
            if (tier == RiskTier.READ_ONLY && "auto".equals(readMode)) return "auto";
            return mcpMode;
        }
        if ("shell".equals(category) || tier == RiskTier.EXECUTION) return shellMode;
        if (tier == RiskTier.WORKSPACE_WRITE) return writeMode;
        return readMode;
    }

    PendingApproval createApproval(String toolName, RiskTier tier, JSONObject args, String preview) {
        JSONObject cleanArgs = args == null ? new JSONObject() : new JSONObject(args.toString());
        String sha = WorldFrames.hash(new JSONObject().put("tool", toolName).put("args", cleanArgs));
        PendingApproval pa = new PendingApproval(
            "apr-" + UUID.randomUUID().toString().substring(0, 12),
            toolName,
            tier,
            cleanArgs,
            sha,
            preview == null ? "" : preview,
            Instant.now().toString()
        );
        pendingApprovals.put(pa.id(), pa);
        return pa;
    }

    PendingApproval consumeApproval(String approvalId, String expectedSha256, boolean approveForSession) {
        PendingApproval pa = pendingApprovals.get(approvalId);
        if (pa == null) throw new IllegalArgumentException("Approval request not found or already resolved: " + approvalId);
        if (expectedSha256 != null && !expectedSha256.isBlank() && !expectedSha256.equals(pa.approvalSha256())) {
            throw new SecurityException("Approval digest mismatch; action refused");
        }
        pendingApprovals.remove(approvalId);
        if (approveForSession) {
            sessionApprovedTools.add(pa.tool());
        }
        return pa;
    }

    PendingApproval denyApproval(String approvalId) {
        PendingApproval pa = pendingApprovals.remove(approvalId);
        if (pa == null) throw new IllegalArgumentException("Approval request not found or already resolved: " + approvalId);
        return pa;
    }

    List<PendingApproval> pendingApprovals() {
        return List.copyOf(pendingApprovals.values());
    }

    synchronized void appendAudit(String tool, RiskTier tier, JSONObject args, JSONObject result, String approvalId, String status, long durationMs) {
        try {
            JSONObject entry = new JSONObject()
                .put("at", Instant.now().toString())
                .put("tool", tool)
                .put("riskTier", tier.name())
                .put("status", status)
                .put("approvalId", approvalId == null ? "" : approvalId)
                .put("argsSha256", WorldFrames.hash(args == null ? new JSONObject() : args))
                .put("resultSha256", WorldFrames.hash(result == null ? new JSONObject() : result))
                .put("durationMs", durationMs);
            Files.writeString(auditFile, entry + "\n", StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException ignored) {
            // Audit log write failure should not mask primary error.
        }
    }
}
