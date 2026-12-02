package fraymus.workspace;

import fraymus.factory.models.FactoryModelService;
import fraymus.factory.models.ModelRunSettings;
import fraymus.factory.models.OpenAiCompatibleClient;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Persistent, atomic local-model compute & provider profile.
 * Unlocks GPU acceleration, configurable context windows, model keep-alive residency,
 * larger local vision weights, and loopback OpenAI-compatible local providers.
 */
final class LocalComputeConfig {
    private final Path file;
    private boolean cpuOnly;
    private int gpuLayers;
    private int threads;
    private int contextLength;
    private int maxOutputTokens;
    private int keepAliveSeconds;
    private int idleSeconds;
    private double temperature;
    private double repeatPenalty;
    private boolean visionCpuOnly;
    private int visionKeepAliveSeconds;
    private long visionMaxBytes;
    private List<String> openAiEndpoints;

    LocalComputeConfig(Path project) {
        this.file = project.resolve("runtime-v2").resolve("compute-config.json");
        boolean envCpuOnly = "1".equals(System.getenv("FRAYNIX_WORKSPACE_PLAN_CPU_ONLY"));
        this.cpuOnly = envCpuOnly;
        this.gpuLayers = envCpuOnly ? 0 : -1;
        this.threads = envCpuOnly ? 4 : 0;
        this.contextLength = 32768;
        this.maxOutputTokens = 4096;
        this.keepAliveSeconds = envCpuOnly ? 0 : 600;
        this.idleSeconds = envCpuOnly ? 900 : 300;
        this.temperature = 0.15;
        this.repeatPenalty = 1.1;
        this.visionCpuOnly = envCpuOnly;
        this.visionKeepAliveSeconds = envCpuOnly ? 0 : 300;
        this.visionMaxBytes = 32_000_000_000L;
        this.openAiEndpoints = new ArrayList<>();
        String envOai = System.getenv("FRAYNIX_OPENAI_LOCAL_ENDPOINTS");
        if (envOai != null && !envOai.isBlank()) {
            for (String item : envOai.split(",")) {
                if (OpenAiCompatibleClient.isLoopback(item)) {
                    String normalized = OpenAiCompatibleClient.normalizeBase(item);
                    if (!this.openAiEndpoints.contains(normalized)) this.openAiEndpoints.add(normalized);
                }
            }
        }
        loadIfPresent();
    }

    private void loadIfPresent() {
        if (!Files.isRegularFile(file)) return;
        try {
            JSONObject data = AgentFiles042.loadChecked(file);
            applyUnlocked(data);
        } catch (Exception ignored) {
            // Keep safe defaults if config file is missing or corrupt.
        }
    }

    synchronized JSONObject read() {
        return new JSONObject()
            .put("cpuOnly", cpuOnly)
            .put("gpuLayers", gpuLayers)
            .put("threads", threads)
            .put("contextLength", contextLength)
            .put("maxOutputTokens", maxOutputTokens)
            .put("keepAliveSeconds", keepAliveSeconds)
            .put("idleSeconds", idleSeconds)
            .put("temperature", temperature)
            .put("repeatPenalty", repeatPenalty)
            .put("visionCpuOnly", visionCpuOnly)
            .put("visionKeepAliveSeconds", visionKeepAliveSeconds)
            .put("visionMaxBytes", visionMaxBytes)
            .put("openAiEndpoints", new JSONArray(openAiEndpoints));
    }

    synchronized JSONObject update(JSONObject patch) throws IOException {
        if (patch == null || patch.isEmpty()) return read();
        applyUnlocked(patch);
        AgentFiles042.saveChecked(file, read());
        return read();
    }

    private void applyUnlocked(JSONObject patch) {
        if (patch.has("cpuOnly")) {
            boolean nextCpu = patch.getBoolean("cpuOnly");
            this.cpuOnly = nextCpu;
            if (!patch.has("gpuLayers")) this.gpuLayers = nextCpu ? 0 : -1;
            if (!patch.has("threads")) this.threads = nextCpu ? 4 : 0;
            if (!patch.has("keepAliveSeconds")) this.keepAliveSeconds = nextCpu ? 0 : 600;
            if (!patch.has("idleSeconds")) this.idleSeconds = nextCpu ? 900 : 300;
            if (!patch.has("visionCpuOnly")) this.visionCpuOnly = nextCpu;
        }
        if (patch.has("gpuLayers")) {
            int val = patch.getInt("gpuLayers");
            if (val < -1 || val > 1000) throw new IllegalArgumentException("gpuLayers must be between -1 and 1000");
            this.gpuLayers = val;
        }
        if (patch.has("threads")) {
            int val = patch.getInt("threads");
            if (val < 0 || val > 512) throw new IllegalArgumentException("threads must be between 0 and 512");
            this.threads = val;
        }
        if (patch.has("contextLength")) {
            int val = patch.getInt("contextLength");
            if (val < 4096 || val > 262_144) throw new IllegalArgumentException("contextLength must be between 4096 and 262144");
            this.contextLength = val;
        }
        if (patch.has("maxOutputTokens")) {
            int val = patch.getInt("maxOutputTokens");
            if (val < 256 || val > 32768) throw new IllegalArgumentException("maxOutputTokens must be between 256 and 32768");
            this.maxOutputTokens = val;
        }
        if (patch.has("keepAliveSeconds")) {
            int val = patch.getInt("keepAliveSeconds");
            if (val < 0 || val > 86_400) throw new IllegalArgumentException("keepAliveSeconds must be between 0 and 86400");
            this.keepAliveSeconds = val;
        }
        if (patch.has("idleSeconds")) {
            int val = patch.getInt("idleSeconds");
            if (val < 15 || val > 3600) throw new IllegalArgumentException("idleSeconds must be between 15 and 3600");
            this.idleSeconds = val;
        }
        if (patch.has("temperature")) {
            double val = patch.getDouble("temperature");
            if (!Double.isFinite(val) || val < 0 || val > 2) throw new IllegalArgumentException("temperature must be between 0 and 2");
            this.temperature = val;
        }
        if (patch.has("repeatPenalty")) {
            double val = patch.getDouble("repeatPenalty");
            if (!Double.isFinite(val) || val <= 0 || val > 10) throw new IllegalArgumentException("repeatPenalty must be between 0 and 10");
            this.repeatPenalty = val;
        }
        if (patch.has("visionCpuOnly")) this.visionCpuOnly = patch.getBoolean("visionCpuOnly");
        if (patch.has("visionKeepAliveSeconds")) {
            int val = patch.getInt("visionKeepAliveSeconds");
            if (val < 0 || val > 86_400) throw new IllegalArgumentException("visionKeepAliveSeconds must be between 0 and 86400");
            this.visionKeepAliveSeconds = val;
        }
        if (patch.has("visionMaxBytes")) {
            long val = patch.getLong("visionMaxBytes");
            if (val < 1_000_000_000L || val > 256_000_000_000L) throw new IllegalArgumentException("visionMaxBytes must be between 1 GB and 256 GB");
            this.visionMaxBytes = val;
        }
        if (patch.has("openAiEndpoints")) {
            JSONArray raw = patch.getJSONArray("openAiEndpoints");
            Set<String> next = new LinkedHashSet<>();
            for (int i = 0; i < raw.length(); i++) {
                String ep = raw.optString(i, "").trim();
                if (ep.isEmpty()) continue;
                next.add(OpenAiCompatibleClient.normalizeBase(ep));
            }
            this.openAiEndpoints = new ArrayList<>(next);
        }
    }

    synchronized boolean cpuOnly() { return cpuOnly; }
    synchronized boolean visionCpuOnly() { return visionCpuOnly; }
    synchronized int visionKeepAliveSeconds() { return visionKeepAliveSeconds; }
    synchronized long visionMaxBytes() { return visionMaxBytes; }
    synchronized int keepAliveSeconds() { return keepAliveSeconds; }
    synchronized int contextLength() { return contextLength; }
    synchronized List<String> openAiEndpoints() { return List.copyOf(openAiEndpoints); }

    synchronized ModelRunSettings planSettings(FactoryModelService.Model model, boolean creationOutput) {
        int ctx = Math.max(contextLength, model.systemContextEstimate() > 6000 ? 24576 : 16384);
        int out = creationOutput ? Math.max(8192, maxOutputTokens) : maxOutputTokens;
        out = Math.min(out, ctx);
        int effectiveGpu = cpuOnly ? 0 : gpuLayers;
        int effectiveThreads = cpuOnly ? Math.max(1, threads == 0 ? 4 : threads) : threads;
        return new ModelRunSettings(ctx, out, effectiveThreads, effectiveGpu, idleSeconds, keepAliveSeconds, temperature, repeatPenalty, true);
    }

    synchronized ModelRunSettings chatSettings(FactoryModelService.Model model, JSONObject overrides) {
        int ctx = overrides != null && overrides.has("contextLength") ? overrides.getInt("contextLength") : contextLength;
        int out = overrides != null && overrides.has("maxOutputTokens") ? overrides.getInt("maxOutputTokens") : maxOutputTokens;
        double temp = overrides != null && overrides.has("temperature") ? overrides.getDouble("temperature") : temperature;
        int keep = overrides != null && overrides.has("keepAliveSeconds") ? overrides.getInt("keepAliveSeconds") : keepAliveSeconds;
        int effectiveGpu = cpuOnly ? 0 : gpuLayers;
        int effectiveThreads = cpuOnly ? Math.max(1, threads == 0 ? 4 : threads) : threads;
        out = Math.min(out, ctx);
        return new ModelRunSettings(ctx, out, effectiveThreads, effectiveGpu, idleSeconds, keep, temp, repeatPenalty, true);
    }

    synchronized JSONObject visionOptions() {
        JSONObject options = new JSONObject()
            .put("num_ctx", 8192)
            .put("num_predict", 512)
            .put("temperature", 0);
        if (visionCpuOnly) {
            options.put("num_gpu", 0).put("num_thread", Math.max(1, threads == 0 ? 4 : threads));
        } else if (gpuLayers >= 0) {
            options.put("num_gpu", gpuLayers);
        }
        return options;
    }
}
