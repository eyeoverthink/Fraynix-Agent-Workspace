package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Dynamic, capability-scoped tool registry for Fraynix v2 offline agency.
 * Supports built-in tool packs (fs, git, shell, rag) and live local MCP servers
 * with JSON Schema validation, tiered approvals, and SHA-256 audit receipts.
 */
final class ToolRegistryV2 {
    @FunctionalInterface
    interface ToolHandler {
        JSONObject execute(JSONObject args) throws Exception;
    }

    record ToolSpec(
        String name,
        String category,
        String description,
        AgencyPermissionPolicy.RiskTier riskTier,
        JSONObject parametersSchema,
        ToolHandler handler
    ) {
        JSONObject toMetadataJson() {
            return new JSONObject()
                .put("name", name)
                .put("category", category)
                .put("description", description)
                .put("riskTier", riskTier.name())
                .put("parameters", new JSONObject(parametersSchema.toString()));
        }

        JSONObject toModelToolJson() {
            return new JSONObject()
                .put("type", "function")
                .put("function", new JSONObject()
                    .put("name", name.replace('.', '_'))
                    .put("description", description)
                    .put("parameters", new JSONObject(parametersSchema.toString())));
        }
    }

    private final AgencyPermissionPolicy policy;
    private final EventStreamBus eventBus;
    private final Map<String, ToolSpec> tools = new ConcurrentHashMap<>();
    private volatile CheckpointStoreV2 checkpoints;

    ToolRegistryV2(AgencyPermissionPolicy policy, EventStreamBus eventBus) {
        this.policy = policy;
        this.eventBus = eventBus;
        registerMetaTools();
    }

    void attachCheckpoints(CheckpointStoreV2 checkpoints) {
        this.checkpoints = checkpoints;
    }

    private void registerMetaTools() {
        register(new ToolSpec(
            "tools.search",
            "tools",
            "Search available offline workspace, RAG, shell, git, and MCP tools by keyword or category.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("""
                {"type":"object","properties":{"query":{"type":"string"},"category":{"type":"string"}},"additionalProperties":false}
                """),
            args -> {
                String q = args.optString("query", "").trim().toLowerCase(Locale.ROOT);
                String cat = args.optString("category", "").trim().toLowerCase(Locale.ROOT);
                JSONArray matches = new JSONArray();
                for (ToolSpec spec : sortedSpecs()) {
                    if (!cat.isEmpty() && !spec.category().toLowerCase(Locale.ROOT).equals(cat)) continue;
                    if (!q.isEmpty()) {
                        String hay = (spec.name() + " " + spec.category() + " " + spec.description()).toLowerCase(Locale.ROOT);
                        if (!hay.contains(q)) continue;
                    }
                    matches.put(spec.toMetadataJson());
                }
                return new JSONObject().put("count", matches.length()).put("tools", matches);
            }
        ));
    }

    void register(ToolSpec spec) {
        if (spec == null || spec.name() == null || spec.name().isBlank()) {
            throw new IllegalArgumentException("Tool name is required");
        }
        tools.put(spec.name(), spec);
    }

    void unregisterByPrefix(String prefix) {
        tools.keySet().removeIf(name -> name.startsWith(prefix));
    }

    ToolSpec get(String name) {
        if (name == null) return null;
        ToolSpec direct = tools.get(name);
        if (direct != null) return direct;
        return tools.get(name.replace('_', '.'));
    }

    List<ToolSpec> sortedSpecs() {
        List<ToolSpec> list = new ArrayList<>(tools.values());
        list.sort(Comparator.comparing(ToolSpec::name));
        return list;
    }

    JSONArray listMetadataJson() {
        JSONArray out = new JSONArray();
        for (ToolSpec spec : sortedSpecs()) out.put(spec.toMetadataJson());
        return out;
    }

    JSONArray toModelTools(Set<String> allowNames) {
        JSONArray out = new JSONArray();
        for (ToolSpec spec : sortedSpecs()) {
            if (allowNames != null && !allowNames.isEmpty() && !allowNames.contains(spec.name())) continue;
            out.put(spec.toModelToolJson());
        }
        return out;
    }

    /**
     * Executes a tool with schema validation, permission enforcement, and SHA-256 auditing.
     * Returns either {status: "ok", tool, result, receipt} or {status: "approval_required", ...}.
     */
    JSONObject execute(String toolName, JSONObject rawArgs, boolean preApproved, String approvalId) throws Exception {
        ToolSpec spec = get(toolName);
        if (spec == null) throw new IllegalArgumentException("Unknown v2 tool: " + toolName);
        JSONObject args = rawArgs == null ? new JSONObject() : new JSONObject(rawArgs.toString());
        ToolSchema043.validate(spec.parametersSchema(), args);

        if (!preApproved) {
            String decision = policy.decisionFor(spec.name(), spec.category(), spec.riskTier());
            if ("deny".equals(decision)) {
                policy.appendAudit(spec.name(), spec.riskTier(), args, new JSONObject().put("denied", true), "", "denied", 0);
                throw new SecurityException("Tool execution denied by workspace permission policy: " + spec.name());
            }
            if ("approve".equals(decision)) {
                String preview = buildPreview(spec, args);
                AgencyPermissionPolicy.PendingApproval pa = policy.createApproval(spec.name(), spec.riskTier(), args, preview);
                JSONObject payload = pa.toJson();
                if (checkpoints != null) {
                    JSONObject diff = checkpoints.previewForApproval(spec.name(), args);
                    if (diff != null) payload.put("diff", diff);
                }
                if (eventBus != null) eventBus.publish("agency.approval", payload);
                return payload.put("status", "approval_required");
            }
        }

        long start = System.nanoTime();
        try {
            JSONObject result = spec.handler().execute(args);
            long elapsed = (System.nanoTime() - start) / 1_000_000;
            policy.appendAudit(spec.name(), spec.riskTier(), args, result, approvalId, "ok", elapsed);
            JSONObject receipt = new JSONObject()
                .put("tool", spec.name())
                .put("riskTier", spec.riskTier().name())
                .put("argsSha256", WorldFrames.hash(args))
                .put("resultSha256", WorldFrames.hash(result))
                .put("durationMs", elapsed);
            if (approvalId != null && !approvalId.isBlank()) receipt.put("approvalId", approvalId);
            if (eventBus != null) {
                eventBus.publish("agency.tool", new JSONObject()
                    .put("tool", spec.name()).put("status", "ok").put("durationMs", elapsed));
            }
            return new JSONObject()
                .put("status", "ok")
                .put("tool", spec.name())
                .put("result", result)
                .put("receipt", receipt);
        } catch (Exception error) {
            long elapsed = (System.nanoTime() - start) / 1_000_000;
            policy.appendAudit(spec.name(), spec.riskTier(), args, new JSONObject().put("error", String.valueOf(error.getMessage())), approvalId, "error", elapsed);
            if (eventBus != null) {
                eventBus.publish("agency.tool", new JSONObject()
                    .put("tool", spec.name()).put("status", "error").put("error", String.valueOf(error.getMessage())));
            }
            throw error;
        }
    }

    JSONObject resolveApproval(String approvalId, String expectedSha256, String decision) throws Exception {
        String d = decision == null ? "" : decision.trim().toLowerCase(Locale.ROOT);
        if ("deny".equals(d)) {
            var pa = policy.denyApproval(approvalId);
            policy.appendAudit(pa.tool(), pa.riskTier(), pa.args(), new JSONObject().put("deniedByUser", true), pa.id(), "denied", 0);
            if (eventBus != null) eventBus.publish("agency.approval.resolved", new JSONObject().put("approvalId", pa.id()).put("decision", "deny"));
            return new JSONObject().put("status", "denied").put("approvalId", pa.id()).put("tool", pa.tool());
        }
        if (!Set.of("approve", "approve_session").contains(d)) {
            throw new IllegalArgumentException("decision must be approve, approve_session, or deny");
        }
        var pa = policy.consumeApproval(approvalId, expectedSha256, "approve_session".equals(d));
        if (eventBus != null) eventBus.publish("agency.approval.resolved", new JSONObject().put("approvalId", pa.id()).put("decision", d));
        return execute(pa.tool(), pa.args(), true, pa.id());
    }

    private static String buildPreview(ToolSpec spec, JSONObject args) {
        return switch (spec.name()) {
            case "fs.write" -> "Write " + args.optString("content", "").length() + " chars to " + args.optString("path");
            case "fs.patch" -> "Patch " + args.optString("path") + " (" + args.optString("target", "").length() + " -> " + args.optString("replacement", "").length() + " chars)";
            case "shell.exec" -> "Run shell command in " + args.optString("cwd", ".") + ": " + args.optString("command");
            default -> spec.name() + " " + args.toString();
        };
    }
}
