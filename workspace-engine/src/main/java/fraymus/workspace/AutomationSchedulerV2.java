package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Offline local automation scheduler supporting interval schedules and granted-folder
 * change watchers. Executes rag_index, declarative skill_workflow, or skill_playbook actions
 * with SHA-256 run receipts and live SSE notifications.
 */
final class AutomationSchedulerV2 implements AutoCloseable {
    @FunctionalInterface
    interface ActionRunner {
        JSONObject run(JSONObject automation) throws Exception;
    }

    private static final Set<String> SKIP_DIRS = Set.of(".git", "node_modules", "build", "dist", "target", ".gradle", ".venv");

    private final Path configFile;
    private final Path runsFile;
    private final AgencyPermissionPolicy policy;
    private final EventStreamBus eventBus;
    private final ActionRunner runner;
    private final Map<String, JSONObject> automations = new LinkedHashMap<>();
    private final Map<String, Long> lastTickMs = new LinkedHashMap<>();
    private final Map<String, String> folderFingerprints = new LinkedHashMap<>();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "fraynix-automations-v2");
        t.setDaemon(true);
        return t;
    });
    private volatile boolean closed;

    AutomationSchedulerV2(Path project, AgencyPermissionPolicy policy, EventStreamBus eventBus, ActionRunner runner) throws IOException {
        Path v2Dir = project.resolve("runtime-v2");
        Files.createDirectories(v2Dir);
        this.configFile = v2Dir.resolve("automations.json");
        this.runsFile = v2Dir.resolve("automation-runs.jsonl");
        this.policy = policy;
        this.eventBus = eventBus;
        this.runner = runner;
        loadIfPresent();
        scheduler.scheduleWithFixedDelay(this::tick, 5, 5, TimeUnit.SECONDS);
    }

    private void loadIfPresent() {
        if (!Files.isRegularFile(configFile)) return;
        try {
            JSONObject data = AgentFiles042.loadChecked(configFile);
            JSONArray arr = data.optJSONArray("automations");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject item = arr.getJSONObject(i);
                    automations.put(item.getString("id"), item);
                }
            }
        } catch (Exception ignored) {}
    }

    private void saveUnlocked() throws IOException {
        JSONArray arr = new JSONArray();
        for (JSONObject item : automations.values()) arr.put(item);
        AgentFiles042.saveChecked(configFile, new JSONObject().put("automations", arr));
    }

    synchronized JSONObject list() {
        JSONArray arr = new JSONArray();
        for (JSONObject item : automations.values()) arr.put(new JSONObject(item.toString()));
        return new JSONObject().put("count", arr.length()).put("automations", arr);
    }

    synchronized JSONObject save(JSONObject input) throws IOException {
        String id = input.optString("id", "").trim();
        if (id.isEmpty()) id = "auto-" + UUID.randomUUID().toString().substring(0, 8);
        String name = input.getString("name").trim();
        if (name.isEmpty()) throw new IllegalArgumentException("Automation name is required");
        String trigger = input.optString("trigger", "interval").trim().toLowerCase(Locale.ROOT);
        if (!Set.of("interval", "folder_watch").contains(trigger)) {
            throw new IllegalArgumentException("trigger must be 'interval' or 'folder_watch'");
        }
        String action = input.optString("action", "rag_index").trim().toLowerCase(Locale.ROOT);
        if (!Set.of("rag_index", "skill_workflow", "skill_playbook").contains(action)) {
            throw new IllegalArgumentException("action must be rag_index, skill_workflow, or skill_playbook");
        }
        int intervalSeconds = Math.min(86_400, Math.max(10, input.optInt("intervalSeconds", 300)));
        String watchPath = input.optString("watchPath", ".").trim();
        if (watchPath.isEmpty()) watchPath = ".";
        if ("folder_watch".equals(trigger)) {
            // Verify watchPath is inside granted workspace roots right away
            policy.resolveScopedPath(watchPath, false);
        }
        String skillSlug = input.optString("skillSlug", "").trim();
        if (!"rag_index".equals(action) && skillSlug.isEmpty()) {
            throw new IllegalArgumentException("skillSlug is required for " + action);
        }
        boolean enabled = input.optBoolean("enabled", true);
        JSONObject existing = automations.get(id);
        JSONObject item = new JSONObject()
            .put("id", id)
            .put("name", name)
            .put("trigger", trigger)
            .put("intervalSeconds", intervalSeconds)
            .put("watchPath", watchPath)
            .put("action", action)
            .put("skillSlug", skillSlug)
            .put("model", input.optString("model", "").trim())
            .put("enabled", enabled)
            .put("runCount", existing == null ? 0 : existing.optInt("runCount", 0))
            .put("lastRunAt", existing == null ? "" : existing.optString("lastRunAt", ""))
            .put("lastStatus", existing == null ? "idle" : existing.optString("lastStatus", "idle"))
            .put("lastSummary", existing == null ? "" : existing.optString("lastSummary", ""))
            .put("updatedAt", Instant.now().toString());
        automations.put(id, item);
        lastTickMs.put(id, System.currentTimeMillis());
        if ("folder_watch".equals(trigger)) {
            try { folderFingerprints.put(id, fingerprintFolder(policy.resolveScopedPath(watchPath, false))); }
            catch (Exception ignored) {}
        }
        saveUnlocked();
        publishUpdated();
        return new JSONObject(item.toString());
    }

    synchronized JSONObject toggle(String id, boolean enabled) throws IOException {
        JSONObject item = automations.get(id);
        if (item == null) throw new IllegalArgumentException("Unknown automation: " + id);
        item.put("enabled", enabled).put("updatedAt", Instant.now().toString());
        lastTickMs.put(id, System.currentTimeMillis());
        saveUnlocked();
        publishUpdated();
        return new JSONObject(item.toString());
    }

    synchronized JSONObject delete(String id) throws IOException {
        if (automations.remove(id) == null) throw new IllegalArgumentException("Unknown automation: " + id);
        lastTickMs.remove(id);
        folderFingerprints.remove(id);
        saveUnlocked();
        publishUpdated();
        return new JSONObject().put("deleted", id);
    }

    JSONObject runNow(String id) throws Exception {
        JSONObject snapshot;
        synchronized (this) {
            JSONObject item = automations.get(id);
            if (item == null) throw new IllegalArgumentException("Unknown automation: " + id);
            snapshot = new JSONObject(item.toString());
        }
        return executeAutomation(snapshot, "manual");
    }

    private void tick() {
        if (closed) return;
        List<JSONObject> due = new ArrayList<>();
        long now = System.currentTimeMillis();
        synchronized (this) {
            for (JSONObject item : automations.values()) {
                if (!item.optBoolean("enabled", false)) continue;
                String id = item.getString("id");
                String trigger = item.optString("trigger", "interval");
                if ("interval".equals(trigger)) {
                    long last = lastTickMs.getOrDefault(id, 0L);
                    if (now - last >= item.optInt("intervalSeconds", 300) * 1000L) {
                        lastTickMs.put(id, now);
                        due.add(new JSONObject(item.toString()));
                    }
                } else if ("folder_watch".equals(trigger)) {
                    try {
                        Path dir = policy.resolveScopedPath(item.optString("watchPath", "."), false);
                        String fp = fingerprintFolder(dir);
                        String prev = folderFingerprints.put(id, fp);
                        if (prev != null && !prev.equals(fp)) {
                            due.add(new JSONObject(item.toString()));
                        }
                    } catch (Exception ignored) {}
                }
            }
        }
        for (JSONObject item : due) {
            try { executeAutomation(item, item.optString("trigger")); }
            catch (Exception ignored) {}
        }
    }

    private JSONObject executeAutomation(JSONObject item, String reason) {
        String id = item.getString("id");
        long start = System.nanoTime();
        String status = "ok";
        String summary = "";
        JSONObject output = new JSONObject();
        try {
            output = runner.run(item);
            status = output.optString("status", "ok");
            summary = output.toString();
            if (summary.length() > 240) summary = summary.substring(0, 240) + "…";
        } catch (Exception err) {
            status = "error";
            summary = String.valueOf(err.getMessage());
            output = new JSONObject().put("error", summary);
        }
        long elapsed = (System.nanoTime() - start) / 1_000_000;
        String at = Instant.now().toString();
        JSONObject receipt = new JSONObject()
            .put("automationId", id)
            .put("name", item.optString("name"))
            .put("reason", reason)
            .put("status", status)
            .put("durationMs", elapsed)
            .put("at", at)
            .put("outputSha256", WorldFrames.hash(output))
            .put("output", output);

        synchronized (this) {
            JSONObject live = automations.get(id);
            if (live != null) {
                live.put("runCount", live.optInt("runCount", 0) + 1)
                    .put("lastRunAt", at)
                    .put("lastStatus", status)
                    .put("lastSummary", summary);
                try { saveUnlocked(); } catch (IOException ignored) {}
            }
            try {
                Files.writeString(runsFile, receipt + "\n", StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException ignored) {}
        }
        if (eventBus != null) {
            eventBus.publish("automation.run", receipt);
            publishUpdated();
        }
        return receipt;
    }

    private void publishUpdated() {
        if (eventBus != null) eventBus.publish("automations.updated", list());
    }

    static String fingerprintFolder(Path root) throws IOException {
        List<String> rows = new ArrayList<>();
        Files.walkFileTree(root, Set.of(), 4, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                if (!dir.equals(root) && SKIP_DIRS.contains(dir.getFileName().toString())) return FileVisitResult.SKIP_SUBTREE;
                return FileVisitResult.CONTINUE;
            }
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                if (rows.size() >= 1000) return FileVisitResult.TERMINATE;
                rows.add(root.relativize(file) + "|" + attrs.size() + "|" + attrs.lastModifiedTime().toMillis());
                return FileVisitResult.CONTINUE;
            }
        });
        rows.sort(String::compareTo);
        return WorkspaceFsTools.sha256(String.join("\n", rows).getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public void close() {
        closed = true;
        scheduler.shutdownNow();
    }
}
