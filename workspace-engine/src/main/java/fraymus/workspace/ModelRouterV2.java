package fraymus.workspace;

import fraymus.factory.models.FactoryModelService;
import org.json.JSONObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Multi-model role router allowing users to assign specialized local private models
 * per role (planner, worker, coder, vision, embedding) with smart automatic fallbacks.
 */
final class ModelRouterV2 {
    private final Path configFile;
    private String planner = "";
    private String worker = "";
    private String coder = "";
    private String vision = "";
    private String embedding = "";

    ModelRouterV2(Path project) throws IOException {
        Path v2Dir = project.resolve("runtime-v2");
        Files.createDirectories(v2Dir);
        this.configFile = v2Dir.resolve("model-router.json");
        loadIfPresent();
    }

    private void loadIfPresent() {
        if (!Files.isRegularFile(configFile)) return;
        try {
            applyUnlocked(AgentFiles042.loadChecked(configFile));
        } catch (Exception ignored) {}
    }

    synchronized JSONObject read(FactoryModelService.Snapshot snapshot) {
        JSONObject configured = new JSONObject()
            .put("planner", planner)
            .put("worker", worker)
            .put("coder", coder)
            .put("vision", vision)
            .put("embedding", embedding);
        JSONObject resolved = new JSONObject()
            .put("planner", resolve("planner", "", snapshot))
            .put("worker", resolve("worker", "", snapshot))
            .put("coder", resolve("coder", "", snapshot))
            .put("vision", resolve("vision", "", snapshot))
            .put("embedding", resolve("embedding", "", snapshot));
        return new JSONObject().put("configured", configured).put("resolved", resolved);
    }

    synchronized JSONObject update(JSONObject patch, FactoryModelService.Snapshot snapshot) throws IOException {
        if (patch != null && !patch.isEmpty()) {
            applyUnlocked(patch);
            AgentFiles042.saveChecked(configFile, new JSONObject()
                .put("planner", planner)
                .put("worker", worker)
                .put("coder", coder)
                .put("vision", vision)
                .put("embedding", embedding));
        }
        return read(snapshot);
    }

    private void applyUnlocked(JSONObject patch) {
        if (patch.has("planner")) planner = patch.optString("planner", "").trim();
        if (patch.has("worker")) worker = patch.optString("worker", "").trim();
        if (patch.has("coder")) coder = patch.optString("coder", "").trim();
        if (patch.has("vision")) vision = patch.optString("vision", "").trim();
        if (patch.has("embedding")) embedding = patch.optString("embedding", "").trim();
    }

    synchronized String resolve(String role, String explicitFallback, FactoryModelService.Snapshot snapshot) {
        String r = role == null ? "worker" : role.trim().toLowerCase(Locale.ROOT);
        String configured = switch (r) {
            case "planner" -> planner;
            case "coder" -> coder;
            case "vision" -> vision;
            case "embedding" -> embedding;
            default -> worker;
        };
        List<FactoryModelService.Model> all = snapshot == null ? List.of() : snapshot.models();
        if (!configured.isEmpty()) {
            boolean present = all.isEmpty() || all.stream().anyMatch(m -> m.name().equals(configured));
            if (present) return configured;
        }
        if ("embedding".equals(r)) {
            return all.stream()
                .filter(m -> m.name().toLowerCase(Locale.ROOT).contains("nomic-embed"))
                .map(FactoryModelService.Model::name).findFirst()
                .or(() -> all.stream().filter(m -> m.capabilities().contains("embedding") || m.name().toLowerCase(Locale.ROOT).contains("embed"))
                    .map(FactoryModelService.Model::name).findFirst())
                .orElse(explicitFallback == null ? "" : explicitFallback);
        }
        if ("vision".equals(r)) {
            return all.stream()
                .filter(m -> m.available() && m.capabilities().contains("vision"))
                .map(FactoryModelService.Model::name).findFirst()
                .orElse("");
        }
        List<FactoryModelService.Model> toolModels = all.stream()
            .filter(m -> m.available() && m.capabilities().contains("tools"))
            .toList();
        if (toolModels.isEmpty()) return explicitFallback == null ? "" : explicitFallback;
        if ("worker".equals(r) || "researcher".equals(r)) {
            // Prefer fast compact local model (~4-10 GB) for parallel subagent workers
            return toolModels.stream()
                .filter(m -> m.bytes() > 0 && m.bytes() <= 10_000_000_000L)
                .min(Comparator.comparingLong(FactoryModelService.Model::bytes))
                .map(FactoryModelService.Model::name)
                .orElse(explicitFallback != null && !explicitFallback.isEmpty() ? explicitFallback : toolModels.get(0).name());
        }
        if (explicitFallback != null && !explicitFallback.isEmpty()) return explicitFallback;
        // Planner / coder default to largest available tool-capable local model
        return toolModels.stream()
            .max(Comparator.comparingLong(FactoryModelService.Model::bytes))
            .map(FactoryModelService.Model::name)
            .orElse(toolModels.get(0).name());
    }
}
