package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Unified, bytecode-decoupled v2 Skill Registry supporting:
 * 1. Portable SKILL.md instruction playbooks (YAML frontmatter + Markdown body)
 * 2. N-step declarative tool workflows across any ToolRegistryV2 tools (fs, git, rag, shell, mcp)
 * 3. Agent-authored skill drafting with digest-bound human promotion
 */
final class SkillRegistryV2 {
    private static final Pattern TEMPLATE_VAR = Pattern.compile("\\{\\{\\s*([a-zA-Z0-9_.-]+)\\s*\\}\\}");
    private static final int MAX_WORKFLOW_STEPS = 20;

    private final Path skillsRoot;
    private final ToolRegistryV2 registry;
    private final EventStreamBus eventBus;

    SkillRegistryV2(Path project, ToolRegistryV2 registry, EventStreamBus eventBus) throws IOException {
        this.skillsRoot = project.resolve("runtime-v2").resolve("skills");
        Files.createDirectories(this.skillsRoot);
        this.registry = registry;
        this.eventBus = eventBus;
        seedStarterSkillsIfEmpty();
        registerSkillTools();
    }

    private void seedStarterSkillsIfEmpty() {
        try (var stream = Files.list(skillsRoot)) {
            if (stream.findAny().isPresent()) return;
        } catch (IOException ignored) {
            return;
        }
        try {
            save(new JSONObject()
                .put("slug", "codebase-audit")
                .put("name", "Offline Codebase Audit")
                .put("kind", "playbook")
                .put("description", "Inspect a granted local repository using fs.list, fs.search, git.status, and rag.query, then summarize architecture and risks.")
                .put("tools", new JSONArray(List.of("fs.list", "fs.read", "fs.search", "git.status", "rag.query", "workspace.summary")))
                .put("tags", new JSONArray(List.of("code", "audit", "offline")))
                .put("promoted", true)
                .put("instructions", """
                    # Offline Codebase Audit

                    1. Call `fs.list` on `.` and `git.status` in parallel to map the repository layout and working tree state.
                    2. Use `fs.search` or `rag.query` to locate entry points, configuration files, and tests.
                    3. Read key source files with `fs.read` to verify claims directly — never guess file contents.
                    4. Deliver a concise markdown report covering architecture, key files, risks, and concrete next steps.
                    """));

            save(new JSONObject()
                .put("slug", "workspace-snapshot")
                .put("name", "Workspace Snapshot Workflow")
                .put("kind", "workflow")
                .put("description", "3-step declarative pipeline collecting workspace summary, file listing, and local RAG index status.")
                .put("tags", new JSONArray(List.of("workflow", "diagnostics")))
                .put("promoted", true)
                .put("instructions", "Runs workspace.summary, fs.list, and rag.status in sequence with SHA-256 receipts.")
                .put("steps", new JSONArray()
                    .put(new JSONObject().put("id", "summary").put("tool", "workspace.summary").put("args", new JSONObject()))
                    .put(new JSONObject().put("id", "files").put("tool", "fs.list").put("args", new JSONObject().put("path", "{{input.path}}").put("maxDepth", 2)))
                    .put(new JSONObject().put("id", "rag").put("tool", "rag.status").put("args", new JSONObject()))));

            save(new JSONObject()
                .put("slug", "previs-film-director")
                .put("name", "AI Film & Short Previs Director")
                .put("kind", "playbook")
                .put("description", "Turn a rough story/video idea into a 3D pillar-blockout previs (4-10s beats, multi-angle POV + 2x2 quad view, 480p proxy -> 1080p/4K master) wired to fraymus-video-studio and fraymus-fly-io.")
                .put("tools", new JSONArray(List.of("previs.create", "previs.addShot", "previs.reangle", "previs.update", "previs.exportBrief", "storyboard.generate", "cutlist.compile", "audio.renderWav", "studio.exportBundle", "studio.dispatchBundle", "pipeline.run", "videoStudio.render", "nodular.runWorkflow")))
                .put("tags", new JSONArray(List.of("film", "previs", "video", "creative")))
                .put("promoted", true)
                .put("instructions", """
                    # AI Film & Short Previs Director (Local-First Tactics)

                    1. Never generate 30s unbroken shots — break the concept into 4-10 second beats with distinct framing.
                    2. Keep 3D blockout cast silhouettes intentionally simple (clean color-coded pillars/capsules) so video generators inherit pure camera motion & staging.
                    3. Call `previs.create` to build the multi-shot interactive 3D Previs Dashboard with Director, Actor A POV, Actor B POV, Overhead Route, and 2x2 Quad Split cameras.
                    4. Use `previs.reangle` whenever the user wants an alternate POV of a locked beat.
                    5. Verify framing at 480p proxy first (`previs.exportBrief`), then dispatch locked shots to `videoStudio.render` (fraymus-video-studio Cast Sheet / cartoon-director) or `nodular.runWorkflow` (fraymus-fly-io FLUX/upscaler).
                    """));

            save(new JSONObject()
                .put("slug", "game-vertical-slice")
                .put("name", "Game Level & Vertical Slice Builder")
                .put("kind", "playbook")
                .put("description", "Design parametric 3D rooms (.glb), 2D floor plans, blocking previs, and runnable HTML5/Three.js game prototypes on the Creation Canvas.")
                .put("tools", new JSONArray(List.of("env.createRoom", "env.floorplanCut", "previs.create", "previs.update", "pipeline.run", "canvas.v2.write", "canvas.v2.test", "vision.v2.diff")))
                .put("tags", new JSONArray(List.of("game", "3d", "canvas", "spatial")))
                .put("promoted", true)
                .put("instructions", """
                    # Game Level & Vertical Slice Builder

                    1. Build the spatial level layout first with `env.createRoom` (parametric walls, doorways, partitions) and verify clearances with `env.floorplanCut`.
                    2. Prototype gameplay loop and camera angles via `previs.create` or a runnable interactive artifact via `canvas.v2.write`.
                    3. Test interactive controls using `canvas.v2.test` and verify visual polish with `vision.v2.diff`.
                    """));

            save(new JSONObject()
                .put("slug", "nomad-media-producer")
                .put("name", "Project NOMAD Research-to-Media Producer")
                .put("kind", "playbook")
                .put("description", "Research grounded facts offline via Project NOMAD (Kiwix/Qdrant/FlatNotes), verify with Critic teams, and turn findings into an explainer or short via Previs + fraymus-video-studio.")
                .put("tools", new JSONArray(List.of("nomad.status", "nomad.kiwixSearch", "nomad.kiwixRead", "nomad.qdrantSearch", "agent.team", "previs.create", "storyboard.generate", "cutlist.compile", "audio.renderWav", "studio.exportBundle", "studio.dispatchBundle", "videoStudio.render")))
                .put("tags", new JSONArray(List.of("nomad", "research", "media", "offline")))
                .put("promoted", true)
                .put("instructions", """
                    # Project NOMAD Research-to-Media Producer

                    1. Probe local NOMAD services with `nomad.status` and gather cited offline facts via `nomad.kiwixSearch`, `nomad.kiwixRead`, `nomad.qdrantSearch`, or `rag.query`.
                    2. Optionally synthesize multi-angle research with `agent.team` (Parallel Workers + Critic verification).
                    3. Convert verified findings into a 4-10s beat-sheet via `previs.create` + `previs.exportBrief` and render locally via `videoStudio.render`.
                    """));
        } catch (Exception ignored) {}
    }

    private void registerSkillTools() {
        registry.register(new ToolRegistryV2.ToolSpec(
            "skills.v2.list",
            "skills",
            "List unified v2 SKILL.md playbooks and declarative N-step workflows in this project.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("{\"type\":\"object\",\"properties\":{\"kind\":{\"type\":\"string\",\"enum\":[\"playbook\",\"workflow\"]}},\"additionalProperties\":false}"),
            args -> list(args.optString("kind", ""))
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "skills.v2.read",
            "skills",
            "Read a v2 skill's full SKILL.md instructions, preferred tools, workflow steps, and SHA-256 digest.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("{\"type\":\"object\",\"properties\":{\"slug\":{\"type\":\"string\"}},\"required\":[\"slug\"],\"additionalProperties\":false}"),
            args -> read(args.getString("slug"))
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "skills.v2.draft",
            "skills",
            "Draft or update a reusable SKILL.md playbook or declarative N-step workflow skill (saved as draft for user promotion).",
            AgencyPermissionPolicy.RiskTier.WORKSPACE_WRITE,
            new JSONObject("""
                {"type":"object","properties":{"slug":{"type":"string"},"name":{"type":"string"},"kind":{"type":"string","enum":["playbook","workflow"]},"description":{"type":"string"},"instructions":{"type":"string"},"tools":{"type":"array","items":{"type":"string"}},"tags":{"type":"array","items":{"type":"string"}},"steps":{"type":"array","items":{"type":"object"}}},"required":["name","kind","description","instructions"],"additionalProperties":false}
                """),
            args -> {
                JSONObject draft = new JSONObject(args.toString());
                draft.put("promoted", false);
                draft.put("authoredBy", "agent");
                return save(draft);
            }
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "skills.v2.run",
            "skills",
            "Execute a saved declarative N-step workflow skill with optional template inputs.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("""
                {"type":"object","properties":{"slug":{"type":"string"},"inputs":{"type":"object"}},"required":["slug"],"additionalProperties":false}
                """),
            args -> runWorkflow(args.getString("slug"), args.optJSONObject("inputs"))
        ));
    }

    synchronized JSONObject list(String kindFilter) throws IOException {
        List<JSONObject> items = new ArrayList<>();
        String filter = kindFilter == null ? "" : kindFilter.trim().toLowerCase(Locale.ROOT);
        try (var stream = Files.list(skillsRoot)) {
            for (Path dir : stream.toList()) {
                if (!Files.isDirectory(dir)) continue;
                Path metaFile = dir.resolve("skill.json");
                if (!Files.isRegularFile(metaFile)) continue;
                try {
                    JSONObject skill = loadSkillUnlocked(dir);
                    if (!filter.isEmpty() && !filter.equals(skill.optString("kind"))) continue;
                    items.add(toSummary(skill));
                } catch (Exception ignored) {}
            }
        }
        items.sort(Comparator.comparing((JSONObject o) -> !o.optBoolean("promoted", false))
            .thenComparing(o -> o.optString("name", ""), String.CASE_INSENSITIVE_ORDER));
        return new JSONObject().put("count", items.size()).put("skills", new JSONArray(items));
    }

    synchronized JSONObject read(String slug) throws IOException {
        String clean = sanitizeSlug(slug);
        Path dir = skillsRoot.resolve(clean);
        if (!Files.isDirectory(dir) || !Files.isRegularFile(dir.resolve("skill.json"))) {
            throw new IllegalArgumentException("Skill not found: " + clean);
        }
        return loadSkillUnlocked(dir);
    }

    synchronized JSONObject save(JSONObject input) throws IOException {
        String name = input.getString("name").trim();
        if (name.isEmpty()) throw new IllegalArgumentException("Skill name is required");
        String rawSlug = input.optString("slug", "").trim();
        String slug = sanitizeSlug(rawSlug.isEmpty() ? name : rawSlug);
        String kind = input.optString("kind", "playbook").trim().toLowerCase(Locale.ROOT);
        if (!Set.of("playbook", "workflow").contains(kind)) {
            throw new IllegalArgumentException("Skill kind must be 'playbook' or 'workflow'");
        }
        String description = input.optString("description", "").trim();
        if (description.isEmpty()) throw new IllegalArgumentException("Skill description is required");
        String instructions = input.optString("instructions", "").trim();

        List<String> tools = toStringList(input.optJSONArray("tools"));
        List<String> tags = toStringList(input.optJSONArray("tags"));
        JSONArray steps = input.optJSONArray("steps") == null ? new JSONArray() : new JSONArray(input.getJSONArray("steps").toString());
        if ("workflow".equals(kind)) {
            if (steps.isEmpty()) throw new IllegalArgumentException("Workflow skills require at least one step");
            if (steps.length() > MAX_WORKFLOW_STEPS) throw new IllegalArgumentException("Workflow exceeds max " + MAX_WORKFLOW_STEPS + " steps");
            for (int i = 0; i < steps.length(); i++) {
                JSONObject step = steps.getJSONObject(i);
                if (step.optString("tool", "").isBlank()) throw new IllegalArgumentException("Step " + (i + 1) + " missing tool");
                if (step.optString("id", "").isBlank()) step.put("id", "step" + (i + 1));
                if (!step.has("args")) step.put("args", new JSONObject());
            }
        }

        Path dir = skillsRoot.resolve(slug);
        int version = 1;
        String createdAt = Instant.now().toString();
        boolean promoted = input.optBoolean("promoted", false);
        if (Files.isRegularFile(dir.resolve("skill.json"))) {
            try {
                JSONObject prev = loadSkillUnlocked(dir);
                version = prev.optInt("version", 0) + 1;
                createdAt = prev.optString("createdAt", createdAt);
                if (!input.has("promoted")) promoted = false; // edits reset promotion unless explicitly preserved
            } catch (Exception ignored) {}
        }

        String updatedAt = Instant.now().toString();
        String authoredBy = input.optString("authoredBy", "user");

        JSONObject meta = new JSONObject()
            .put("slug", slug)
            .put("name", name)
            .put("kind", kind)
            .put("version", version)
            .put("description", description)
            .put("tools", new JSONArray(tools))
            .put("tags", new JSONArray(tags))
            .put("steps", steps)
            .put("promoted", promoted)
            .put("status", promoted ? "promoted" : "draft")
            .put("authoredBy", authoredBy)
            .put("createdAt", createdAt)
            .put("updatedAt", updatedAt);

        String skillMd = renderSkillMarkdown(meta, instructions);
        meta.put("skillMdSha256", WorkspaceFsTools.sha256(skillMd.getBytes(StandardCharsets.UTF_8)));

        Files.createDirectories(dir);
        Path mdTarget = dir.resolve("SKILL.md");
        Path mdTmp = dir.resolve("SKILL.md." + java.util.UUID.randomUUID() + ".tmp");
        Files.writeString(mdTmp, skillMd, StandardCharsets.UTF_8);
        Files.move(mdTmp, mdTarget, java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        AgentFiles042.saveChecked(dir.resolve("skill.json"), meta);

        JSONObject full = loadSkillUnlocked(dir);
        publishUpdated();
        return full;
    }

    synchronized JSONObject promote(String slug, String expectedSha256) throws IOException {
        JSONObject skill = read(slug);
        String actualSha = skill.getString("sha256");
        if (expectedSha256 != null && !expectedSha256.isBlank() && !expectedSha256.equals(actualSha)) {
            throw new SecurityException("Skill digest mismatch; review latest skill content before promoting");
        }
        skill.put("promoted", true);
        skill.put("status", "promoted");
        return save(skill);
    }

    synchronized JSONObject delete(String slug) throws IOException {
        String clean = sanitizeSlug(slug);
        Path dir = skillsRoot.resolve(clean);
        if (!Files.isDirectory(dir)) throw new IllegalArgumentException("Skill not found: " + clean);
        Files.deleteIfExists(dir.resolve("SKILL.md"));
        Files.deleteIfExists(dir.resolve("skill.json"));
        Files.deleteIfExists(dir);
        publishUpdated();
        return new JSONObject().put("deleted", clean);
    }

    /**
     * Executes a declarative N-step workflow skill through ToolRegistryV2.
     * Supports {{input.key}} and {{steps.<stepId>.<path>}} variable substitution.
     * Pauses and returns status="approval_required" if any step hits an approval gate.
     */
    JSONObject runWorkflow(String slug, JSONObject inputs) throws Exception {
        JSONObject skill = read(slug);
        if (!"workflow".equals(skill.getString("kind"))) {
            throw new IllegalArgumentException("Skill '" + slug + "' is a playbook, not a declarative workflow. Run it with Autonomous Agent (v2).");
        }
        JSONObject safeInputs = inputs == null ? new JSONObject() : new JSONObject(inputs.toString());
        if (!safeInputs.has("path")) safeInputs.put("path", ".");

        JSONArray steps = skill.getJSONArray("steps");
        Map<String, JSONObject> stepOutputs = new LinkedHashMap<>();
        JSONArray trace = new JSONArray();
        long start = System.nanoTime();

        for (int i = 0; i < steps.length(); i++) {
            JSONObject step = steps.getJSONObject(i);
            String stepId = step.optString("id", "step" + (i + 1));
            String tool = step.getString("tool");
            JSONObject rawArgs = step.optJSONObject("args");
            JSONObject resolvedArgs = (JSONObject) resolveTemplates(rawArgs == null ? new JSONObject() : rawArgs, safeInputs, stepOutputs);
            boolean continueOnError = "continue".equalsIgnoreCase(step.optString("onError", "stop"));

            try {
                JSONObject out = registry.execute(tool, resolvedArgs, false, "");
                if ("approval_required".equals(out.optString("status"))) {
                    trace.put(new JSONObject().put("id", stepId).put("tool", tool).put("status", "approval_required").put("approval", out));
                    return new JSONObject()
                        .put("status", "approval_required")
                        .put("slug", skill.getString("slug"))
                        .put("stoppedAtStep", stepId)
                        .put("pendingApproval", out)
                        .put("steps", trace);
                }
                stepOutputs.put(stepId, out);
                trace.put(new JSONObject().put("id", stepId).put("tool", tool).put("status", "ok").put("output", out));
            } catch (Exception err) {
                JSONObject errObj = new JSONObject().put("status", "error").put("error", String.valueOf(err.getMessage()));
                stepOutputs.put(stepId, errObj);
                trace.put(new JSONObject().put("id", stepId).put("tool", tool).put("status", "error").put("error", String.valueOf(err.getMessage())));
                if (!continueOnError) {
                    return new JSONObject()
                        .put("status", "failed")
                        .put("slug", skill.getString("slug"))
                        .put("failedStep", stepId)
                        .put("error", String.valueOf(err.getMessage()))
                        .put("durationMs", (System.nanoTime() - start) / 1_000_000)
                        .put("steps", trace);
                }
            }
        }

        return new JSONObject()
            .put("status", "completed")
            .put("slug", skill.getString("slug"))
            .put("version", skill.getInt("version"))
            .put("durationMs", (System.nanoTime() - start) / 1_000_000)
            .put("steps", trace);
    }

    /**
     * Compact catalog summary injected into AgentRuntimeV2's system prompt
     * so private local models know which SKILL.md playbooks and workflows are available.
     */
    synchronized String promptCatalogSummary() {
        try {
            JSONArray skills = list("").getJSONArray("skills");
            if (skills.isEmpty()) return "";
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < Math.min(20, skills.length()); i++) {
                JSONObject s = skills.getJSONObject(i);
                sb.append("- ").append(s.getString("slug"))
                    .append(" [").append(s.getString("kind")).append(", ").append(s.getString("status")).append("]: ")
                    .append(s.getString("description")).append('\n');
            }
            return sb.toString();
        } catch (Exception ignored) {
            return "";
        }
    }

    private JSONObject loadSkillUnlocked(Path dir) throws IOException {
        JSONObject meta = AgentFiles042.loadChecked(dir.resolve("skill.json"));
        Path mdPath = dir.resolve("SKILL.md");
        String rawMd = Files.isRegularFile(mdPath) ? Files.readString(mdPath, StandardCharsets.UTF_8) : "";
        String instructions = stripFrontmatter(rawMd);
        String fullSha = WorldFrames.hash(new JSONObject().put("meta", meta).put("markdown", rawMd));
        return new JSONObject(meta.toString())
            .put("instructions", instructions)
            .put("skillMd", rawMd)
            .put("sha256", fullSha)
            .put("path", mdPath.toString());
    }

    private static JSONObject toSummary(JSONObject full) {
        return new JSONObject()
            .put("slug", full.getString("slug"))
            .put("name", full.getString("name"))
            .put("kind", full.getString("kind"))
            .put("version", full.getInt("version"))
            .put("description", full.getString("description"))
            .put("tools", full.optJSONArray("tools") == null ? new JSONArray() : full.getJSONArray("tools"))
            .put("tags", full.optJSONArray("tags") == null ? new JSONArray() : full.getJSONArray("tags"))
            .put("stepCount", full.optJSONArray("steps") == null ? 0 : full.getJSONArray("steps").length())
            .put("promoted", full.optBoolean("promoted", false))
            .put("status", full.optString("status", "draft"))
            .put("authoredBy", full.optString("authoredBy", "user"))
            .put("sha256", full.getString("sha256"))
            .put("updatedAt", full.optString("updatedAt", ""));
    }

    private static String renderSkillMarkdown(JSONObject meta, String instructions) {
        StringBuilder sb = new StringBuilder();
        sb.append("---\n");
        sb.append("name: ").append(meta.getString("name")).append('\n');
        sb.append("slug: ").append(meta.getString("slug")).append('\n');
        sb.append("kind: ").append(meta.getString("kind")).append('\n');
        sb.append("version: ").append(meta.getInt("version")).append('\n');
        sb.append("status: ").append(meta.getString("status")).append('\n');
        sb.append("description: ").append(meta.getString("description").replace('\n', ' ')).append('\n');
        List<String> tools = toStringList(meta.optJSONArray("tools"));
        if (!tools.isEmpty()) sb.append("tools: [").append(String.join(", ", tools)).append("]\n");
        List<String> tags = toStringList(meta.optJSONArray("tags"));
        if (!tags.isEmpty()) sb.append("tags: [").append(String.join(", ", tags)).append("]\n");
        sb.append("---\n\n");
        sb.append(instructions == null ? "" : instructions.trim()).append('\n');
        return sb.toString();
    }

    private static String stripFrontmatter(String md) {
        if (md == null) return "";
        String normalized = md.replace("\r\n", "\n");
        if (normalized.startsWith("---\n")) {
            int end = normalized.indexOf("\n---\n", 4);
            if (end > 0) return normalized.substring(end + 5).trim();
        }
        return normalized.trim();
    }

    private static Object resolveTemplates(Object node, JSONObject inputs, Map<String, JSONObject> stepOutputs) {
        if (node instanceof JSONObject obj) {
            JSONObject out = new JSONObject();
            for (String k : obj.keySet()) {
                out.put(k, resolveTemplates(obj.get(k), inputs, stepOutputs));
            }
            return out;
        }
        if (node instanceof JSONArray arr) {
            JSONArray out = new JSONArray();
            for (int i = 0; i < arr.length(); i++) {
                out.put(resolveTemplates(arr.get(i), inputs, stepOutputs));
            }
            return out;
        }
        if (node instanceof String str) {
            Matcher m = TEMPLATE_VAR.matcher(str);
            StringBuilder sb = new StringBuilder();
            while (m.find()) {
                String expr = m.group(1);
                String replacement = lookupExpr(expr, inputs, stepOutputs);
                m.appendReplacement(sb, Matcher.quoteReplacement(replacement));
            }
            m.appendTail(sb);
            return sb.toString();
        }
        return node;
    }

    private static String lookupExpr(String expr, JSONObject inputs, Map<String, JSONObject> stepOutputs) {
        if (expr.startsWith("input.")) {
            Object val = walkJson(inputs, expr.substring(6));
            return val == null ? "" : String.valueOf(val);
        }
        if (expr.startsWith("steps.")) {
            String rest = expr.substring(6);
            int dot = rest.indexOf('.');
            String stepId = dot < 0 ? rest : rest.substring(0, dot);
            JSONObject stepObj = stepOutputs.get(stepId);
            if (stepObj == null) return "";
            if (dot < 0) return stepObj.toString();
            Object val = walkJson(stepObj, rest.substring(dot + 1));
            return val == null ? "" : String.valueOf(val);
        }
        return "";
    }

    private static Object walkJson(Object current, String dottedPath) {
        Object node = current;
        for (String part : dottedPath.split("\\.")) {
            if (node instanceof JSONObject obj && obj.has(part)) {
                node = obj.get(part);
            } else {
                return null;
            }
        }
        return node;
    }

    private static List<String> toStringList(JSONArray arr) {
        List<String> out = new ArrayList<>();
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                String v = arr.optString(i, "").trim();
                if (!v.isEmpty()) out.add(v);
            }
        }
        return out;
    }

    private static String sanitizeSlug(String raw) {
        String clean = (raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT))
            .replaceAll("[^a-z0-9-]+", "-")
            .replaceAll("^-+|-+$", "");
        if (clean.isEmpty()) throw new IllegalArgumentException("Invalid skill slug");
        return clean;
    }

    private void publishUpdated() {
        if (eventBus != null) {
            try { eventBus.publish("skills.updated", list("")); } catch (Exception ignored) {}
        }
    }
}
