package fraymus.workspace;

import fraymus.OllamaIntegration;
import fraymus.factory.models.AgentChatProtocol;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Concurrent, open-ended multi-step ReAct / Plan-Execute-Observe agency runtime
 * for local private models. Supports parallel read-only tool calls, digest-bound
 * approval pause/resume, automatic context compaction, dynamic tool discovery,
 * and bounded subagent delegation without global workspace locks.
 */
final class AgentRuntimeV2 implements AutoCloseable {
    @FunctionalInterface
    interface ModelInvoker {
        AgentChatProtocol.AgentChatReply invoke(
            String modelName,
            List<AgentChatProtocol.ChatMessage> messages,
            JSONArray tools,
            JSONObject settingsOverride,
            OllamaIntegration.RequestControl control,
            Consumer<AgentChatProtocol.AgentStreamDelta> streamListener
        ) throws Exception;
    }

    @FunctionalInterface
    interface WorkspaceSummaryProvider {
        JSONObject summary();
    }

    @FunctionalInterface
    interface RoleModelResolver {
        String resolve(String role, String fallback);
    }

    private static final int DEFAULT_MAX_STEPS = 16;
    private static final int MAX_ALLOWED_STEPS = 40;
    private static final int MAX_DIRECT_TOOLS = 32;
    private static final int MAX_TOOL_RESULT_CHARS = 12_000;
    private static final int COMPACT_THRESHOLD_CHARS = 48_000;

    private static final String DEFAULT_SYSTEM_PROMPT = """
        You are Fraynix Autonomous Agent, an offline-first private assistant running locally on the user's machine.
        You have real tools to inspect and edit granted workspace files (fs.list, fs.read, fs.search, fs.write, fs.patch),
        inspect Git (git.status, git.diff), search indexed files & PDFs semantically (rag.query, rag.index, rag.status),
        remember and recall long-term facts (memory.remember, memory.recall, memory.list),
        direct 3D pillar-blockout Previs, Visual Storyboards, 24fps NLE Cutlists/EDL/SRT/Blender scripts, offline PCM WAV foley stems, 8-stage master production pipelines, portable ZIP export/import, SHA-256 bundle verification & visual scene diffs (previs.*, storyboard.generate, cutlist.compile, audio.renderWav, pipeline.run, studio.exportBundle, studio.exportZip, studio.importZip, studio.verifyBundle, studio.compareProjects, studio.dispatchBundle),
        query offline Project NOMAD knowledge & companion studios (nomad.*, videoStudio.render, nodular.runWorkflow, chandra.dispatch),
        inspect and generate parametric 3D rooms & floor plans (env.*),
        control the embedded Chromium browser (browser.v2.navigate, browser.v2.observe, browser.v2.click, browser.v2.type),
        build and DOM-test live web apps on the Creation Canvas (canvas.v2.write, canvas.v2.observe, canvas.v2.test),
        inspect visual screenshots (vision.v2.capture, vision.v2.diff), run scoped shell commands (shell.exec),
        discover additional tools on demand (tools.search), inspect Fraynix project state (workspace.summary),
        delegate bounded specialist subagents (agent.delegate, agent.parallel, agent.team), author/run skills (skills.v2.*),
        and call connected local MCP tools.

        Guidelines:
        - Use tools to verify facts rather than guessing. You may emit multiple read-only tool calls in parallel.
        - Write, browser/canvas mutation, shell, and mutating MCP actions may pause for explicit user approval; explain what you intend clearly.
        - If a tool returns an error or the user denies an action, adapt cleanly without looping.
        - When the task is complete, provide a clear, concise final answer grounded in observed tool outputs.
        """;

    private static final class Session {
        final String id;
        final String parentSessionId;
        final String createdAt;
        volatile String updatedAt;
        volatile String model;
        volatile String goal;
        volatile String status; // running | waiting_approval | completed | cancelled | failed
        volatile String finalAnswer = "";
        volatile String error = "";
        volatile int maxSteps;
        volatile int currentTurn;
        volatile int compactions;
        final List<AgentChatProtocol.ChatMessage> messages = new ArrayList<>();
        final List<JSONObject> steps = new ArrayList<>();
        final Set<String> activeTools = new LinkedHashSet<>();
        volatile JSONObject pausedApproval;
        volatile String pausedToolCallId = "";
        volatile String pausedToolName = "";
        volatile List<AgentChatProtocol.ToolCall> remainingTurnCalls = List.of();
        volatile OllamaIntegration.RequestControl activeControl;
        volatile boolean cancelled;

        Session(String id, String parentSessionId, String model, String goal, int maxSteps) {
            this.id = id;
            this.parentSessionId = parentSessionId == null ? "" : parentSessionId;
            this.createdAt = Instant.now().toString();
            this.updatedAt = this.createdAt;
            this.model = model;
            this.goal = goal;
            this.status = "running";
            this.maxSteps = maxSteps;
        }

        synchronized JSONObject toSummaryJson() {
            return new JSONObject()
                .put("sessionId", id)
                .put("parentSessionId", parentSessionId)
                .put("model", model)
                .put("goal", goal)
                .put("status", status)
                .put("turn", currentTurn)
                .put("maxSteps", maxSteps)
                .put("stepCount", steps.size())
                .put("compactions", compactions)
                .put("finalAnswer", finalAnswer)
                .put("error", error)
                .put("hasPendingApproval", pausedApproval != null)
                .put("createdAt", createdAt)
                .put("updatedAt", updatedAt);
        }

        synchronized JSONObject toFullJson() {
            JSONArray stepArr = new JSONArray();
            for (JSONObject s : steps) stepArr.put(new JSONObject(s.toString()));
            JSONArray msgArr = new JSONArray();
            for (var m : messages) msgArr.put(m.toOllamaJson());
            JSONObject obj = toSummaryJson()
                .put("steps", stepArr)
                .put("messages", msgArr);
            if (pausedApproval != null) obj.put("pendingApproval", new JSONObject(pausedApproval.toString()));
            return obj;
        }
    }

    private final Path sessionsDir;
    private final ToolRegistryV2 registry;
    private final AgencyPermissionPolicy policy;
    private final EventStreamBus eventBus;
    private final ModelInvoker modelInvoker;
    private final WorkspaceSummaryProvider summaryProvider;
    private volatile SkillRegistryV2 skillRegistry;
    private volatile MemoryVaultV2 memoryVault;
    private volatile RoleModelResolver roleResolver;
    private final Map<String, Session> sessions = new ConcurrentHashMap<>();
    private final Map<String, String> approvalToSession = new ConcurrentHashMap<>();
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private volatile boolean closed;

    AgentRuntimeV2(
        Path project,
        ToolRegistryV2 registry,
        AgencyPermissionPolicy policy,
        EventStreamBus eventBus,
        ModelInvoker modelInvoker,
        WorkspaceSummaryProvider summaryProvider
    ) throws IOException {
        this.sessionsDir = project.resolve("runtime-v2").resolve("sessions");
        Files.createDirectories(this.sessionsDir);
        this.registry = registry;
        this.policy = policy;
        this.eventBus = eventBus;
        this.modelInvoker = modelInvoker;
        this.summaryProvider = summaryProvider;
        loadPersistedSessions();
        registerAgentTools();
    }

    private void loadPersistedSessions() {
        try (var stream = Files.list(sessionsDir)) {
            for (Path file : stream.toList()) {
                if (!Files.isRegularFile(file) || !file.getFileName().toString().endsWith(".json")) continue;
                try {
                    JSONObject data = AgentFiles042.loadChecked(file);
                    String id = data.getString("sessionId");
                    String parent = data.optString("parentSessionId", "");
                    String model = data.optString("model", "");
                    String goal = data.optString("goal", "");
                    int maxSteps = data.optInt("maxSteps", DEFAULT_MAX_STEPS);
                    Session s = new Session(id, parent, model, goal, maxSteps);
                    String st = data.optString("status", "completed");
                    // Any session that was mid-flight when Java exited becomes cancelled cleanly on reload
                    s.status = ("running".equals(st) || "waiting_approval".equals(st)) ? "cancelled" : st;
                    s.finalAnswer = data.optString("finalAnswer", "");
                    s.error = data.optString("error", "");
                    s.currentTurn = data.optInt("turn", 0);
                    s.compactions = data.optInt("compactions", 0);
                    s.updatedAt = data.optString("updatedAt", s.createdAt);
                    JSONArray rawMsgs = data.optJSONArray("messages");
                    if (rawMsgs != null) {
                        for (int i = 0; i < rawMsgs.length(); i++) {
                            s.messages.add(AgentChatProtocol.ChatMessage.fromJson(rawMsgs.getJSONObject(i)));
                        }
                    }
                    JSONArray rawSteps = data.optJSONArray("steps");
                    if (rawSteps != null) {
                        for (int i = 0; i < rawSteps.length(); i++) {
                            s.steps.add(rawSteps.getJSONObject(i));
                        }
                    }
                    sessions.put(id, s);
                } catch (Exception ignored) {}
            }
        } catch (IOException ignored) {}
    }

    void attachSkills(SkillRegistryV2 skills) {
        this.skillRegistry = skills;
    }

    void attachMemory(MemoryVaultV2 memory) {
        this.memoryVault = memory;
    }

    void attachRoleResolver(RoleModelResolver resolver) {
        this.roleResolver = resolver;
    }

    private void registerAgentTools() {
        registry.register(new ToolRegistryV2.ToolSpec(
            "workspace.summary",
            "workspace",
            "Read a compact summary of the Fraynix project (granted roots, RAG status, artifacts, verified skills, scenes, datasets).",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("{\"type\":\"object\",\"properties\":{},\"additionalProperties\":false}"),
            args -> {
                JSONObject base = summaryProvider != null ? summaryProvider.summary() : new JSONObject();
                base.put("permissions", policy.read());
                return base;
            }
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "agent.delegate",
            "agent",
            "Delegate a bounded read/research sub-task to an isolated specialist local subagent (worker, coder, researcher, reviewer) and return its concise findings.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("""
                {"type":"object","properties":{"goal":{"type":"string"},"role":{"type":"string","enum":["worker","coder","researcher","reviewer"]},"model":{"type":"string"},"maxSteps":{"type":"integer","minimum":1,"maximum":8}},"required":["goal"],"additionalProperties":false}
                """),
            this::runDelegatedSubagent
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "agent.parallel",
            "agent",
            "Fan out 1 to 6 independent bounded specialist subagents concurrently in parallel and collect all their reports.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("""
                {"type":"object","properties":{"tasks":{"type":"array","minItems":1,"maxItems":6,"items":{"type":"object","properties":{"goal":{"type":"string"},"role":{"type":"string"},"model":{"type":"string"},"maxSteps":{"type":"integer","minimum":1,"maximum":8}},"required":["goal"]}}},"required":["tasks"],"additionalProperties":false}
                """),
            this::runParallelSubagents
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "agent.team",
            "agent",
            "Run a Planner -> Parallel Workers -> Critic/Verifier multi-agent team pipeline with optional git worktree isolation and automatic critic-guided revision.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("""
                {"type":"object","properties":{"goal":{"type":"string"},"tasks":{"type":"array","minItems":1,"maxItems":6,"items":{"type":"object","properties":{"goal":{"type":"string"},"role":{"type":"string"},"model":{"type":"string"},"maxSteps":{"type":"integer","minimum":1,"maximum":8}},"required":["goal"]}},"criticRole":{"type":"string"},"criticModel":{"type":"string"},"maxRevisions":{"type":"integer","minimum":0,"maximum":2},"isolateWorktree":{"type":"boolean"}},"required":["goal","tasks"],"additionalProperties":false}
                """),
            this::runTeamWithCritic
        ));
    }

    JSONObject start(JSONObject input) throws Exception {
        if (closed) throw new IllegalStateException("AgentRuntimeV2 is closed");
        String model = input.getString("model").trim();
        String goal = input.getString("goal").trim();
        if (model.isEmpty()) throw new IllegalArgumentException("Select a local model first");
        if (goal.isEmpty()) throw new IllegalArgumentException("Enter a request or goal");
        int maxSteps = Math.min(MAX_ALLOWED_STEPS, Math.max(1, input.optInt("maxSteps", DEFAULT_MAX_STEPS)));
        String existingId = input.optString("sessionId", "").trim();
        String customSystem = input.optString("systemPrompt", "").trim();
        String skillSlug = input.optString("skillSlug", "").trim();
        JSONArray requestedTools = input.optJSONArray("allowedTools");
        List<String> images = new ArrayList<>();
        JSONArray rawImages = input.optJSONArray("images");
        if (rawImages != null) {
            for (int i = 0; i < rawImages.length(); i++) {
                String img = rawImages.optString(i, "").trim();
                if (!img.isEmpty()) images.add(img);
            }
        }
        AgentChatProtocol.ChatMessage userMessage = images.isEmpty()
            ? AgentChatProtocol.ChatMessage.user(goal)
            : AgentChatProtocol.ChatMessage.userWithImages(goal, images);

        Session session;
        if (!existingId.isEmpty() && sessions.containsKey(existingId)) {
            session = sessions.get(existingId);
            synchronized (session) {
                if ("running".equals(session.status)) {
                    throw new IllegalStateException("Session is already running; wait or cancel it first");
                }
                if ("waiting_approval".equals(session.status)) {
                    throw new IllegalStateException("Session is waiting for a tool approval; approve or deny it first");
                }
                session.model = model;
                session.goal = goal;
                session.maxSteps = session.currentTurn + maxSteps;
                session.status = "running";
                session.error = "";
                session.cancelled = false;
                session.updatedAt = Instant.now().toString();
                session.messages.add(userMessage);
            }
        } else {
            String id = "agv2-" + UUID.randomUUID().toString().substring(0, 10);
            session = new Session(id, "", model, goal, maxSteps);
            JSONObject activeSkill = null;
            if (!skillSlug.isEmpty() && skillRegistry != null) {
                activeSkill = skillRegistry.read(skillSlug);
                JSONArray skillTools = activeSkill.optJSONArray("tools");
                if (skillTools != null) {
                    for (int i = 0; i < skillTools.length(); i++) session.activeTools.add(skillTools.getString(i));
                }
            }
            String sys = buildSystemPrompt(customSystem, activeSkill, goal);
            session.messages.add(AgentChatProtocol.ChatMessage.system(sys));
            session.messages.add(userMessage);
            if (requestedTools != null) {
                for (int i = 0; i < requestedTools.length(); i++) {
                    session.activeTools.add(requestedTools.getString(i));
                }
            }
            sessions.put(id, session);
        }

        persistQuietly(session);
        publishSession(session);
        executor.submit(() -> runLoop(session));
        return session.toSummaryJson();
    }

    JSONObject read(String sessionId) {
        Session s = sessions.get(sessionId);
        if (s == null) throw new IllegalArgumentException("Unknown v2 agent session: " + sessionId);
        return s.toFullJson();
    }

    JSONObject list() {
        List<Session> all = new ArrayList<>(sessions.values());
        all.sort(Comparator.comparing((Session s) -> s.updatedAt).reversed());
        JSONArray arr = new JSONArray();
        for (int i = 0; i < Math.min(30, all.size()); i++) {
            arr.put(all.get(i).toSummaryJson());
        }
        return new JSONObject().put("sessions", arr);
    }

    JSONObject cancel(String sessionId) {
        Session s = sessions.get(sessionId);
        if (s == null) throw new IllegalArgumentException("Unknown v2 agent session: " + sessionId);
        synchronized (s) {
            s.cancelled = true;
            if (s.activeControl != null) s.activeControl.cancel();
            if ("running".equals(s.status) || "waiting_approval".equals(s.status)) {
                if (s.pausedApproval != null) {
                    String aprId = s.pausedApproval.optString("approvalId", "");
                    approvalToSession.remove(aprId);
                    try { policy.denyApproval(aprId); } catch (Exception ignored) {}
                    s.pausedApproval = null;
                }
                s.status = "cancelled";
                s.updatedAt = Instant.now().toString();
            }
        }
        persistQuietly(s);
        publishSession(s);
        return s.toSummaryJson();
    }

    boolean ownsApproval(String approvalId) {
        return approvalId != null && approvalToSession.containsKey(approvalId);
    }

    JSONObject resolveApprovalAndResume(String approvalId, String expectedSha256, String decision) throws Exception {
        String sessionId = approvalToSession.remove(approvalId);
        if (sessionId == null) {
            return registry.resolveApproval(approvalId, expectedSha256, decision);
        }
        Session s = sessions.get(sessionId);
        if (s == null) {
            return registry.resolveApproval(approvalId, expectedSha256, decision);
        }

        JSONObject toolOutcome;
        String toolCallId;
        String toolName;
        List<AgentChatProtocol.ToolCall> remaining;
        synchronized (s) {
            toolCallId = s.pausedToolCallId;
            toolName = s.pausedToolName;
            remaining = new ArrayList<>(s.remainingTurnCalls);
            s.pausedApproval = null;
            s.pausedToolCallId = "";
            s.pausedToolName = "";
            s.remainingTurnCalls = List.of();
        }

        try {
            toolOutcome = registry.resolveApproval(approvalId, expectedSha256, decision);
        } catch (Exception err) {
            toolOutcome = new JSONObject().put("status", "error").put("tool", toolName).put("error", String.valueOf(err.getMessage()));
        }

        synchronized (s) {
            recordToolResultOnLastStep(s, toolCallId, toolName, toolOutcome);
            s.messages.add(AgentChatProtocol.ChatMessage.tool(toolCallId, toolName, compactToolOutput(toolOutcome)));
            s.status = "running";
            s.updatedAt = Instant.now().toString();
        }
        persistQuietly(s);
        publishSession(s);

        final List<AgentChatProtocol.ToolCall> tailCalls = remaining;
        executor.submit(() -> {
            if (!tailCalls.isEmpty()) {
                boolean pausedAgain = executeToolBatch(s, tailCalls);
                if (pausedAgain) return;
            }
            runLoop(s);
        });
        return new JSONObject()
            .put("status", toolOutcome.optString("status", "ok"))
            .put("sessionId", s.id)
            .put("resumed", true)
            .put("outcome", toolOutcome);
    }

    private void runLoop(Session session) {
        try {
            while (!closed && !session.cancelled) {
                int turn;
                synchronized (session) {
                    if (session.currentTurn >= session.maxSteps) {
                        session.status = "completed";
                        if (session.finalAnswer.isBlank()) {
                            session.finalAnswer = "Reached step limit (" + session.maxSteps + " turns). Review the step trace or send a follow-up to continue.";
                        }
                        session.updatedAt = Instant.now().toString();
                        break;
                    }
                    maybeCompactContextUnlocked(session);
                    session.currentTurn++;
                    turn = session.currentTurn;
                    session.updatedAt = Instant.now().toString();
                }

                List<AgentChatProtocol.ChatMessage> msgSnapshot;
                JSONArray modelTools;
                String modelName;
                synchronized (session) {
                    msgSnapshot = List.copyOf(session.messages);
                    modelTools = selectModelTools(session);
                    modelName = session.model;
                }

                OllamaIntegration.RequestControl control = new OllamaIntegration.RequestControl();
                session.activeControl = control;
                long stepStart = System.nanoTime();
                publishStep(session, new JSONObject()
                    .put("turn", turn)
                    .put("phase", "thinking")
                    .put("model", modelName));

                AgentChatProtocol.AgentChatReply reply;
                try {
                    reply = modelInvoker.invoke(modelName, msgSnapshot, modelTools, null, control, delta -> {
                        if (eventBus != null) {
                            JSONArray tcArr = new JSONArray();
                            for (var tc : delta.toolCalls()) tcArr.put(tc.toJson());
                            eventBus.publish("model.stream", new JSONObject()
                                .put("sessionId", session.id)
                                .put("requestId", session.id + "-t" + turn)
                                .put("turn", turn)
                                .put("model", modelName)
                                .put("contentDelta", delta.contentDelta())
                                .put("thinkingDelta", delta.thinkingDelta())
                                .put("frames", delta.frames())
                                .put("toolCalls", tcArr)
                                .put("done", delta.done()));
                        }
                    });
                } finally {
                    session.activeControl = null;
                }

                if (session.cancelled) return;
                long llmMs = (System.nanoTime() - stepStart) / 1_000_000;

                JSONArray tcJson = new JSONArray();
                for (var tc : reply.toolCalls()) tcJson.put(tc.toJson());
                JSONObject stepRecord = new JSONObject()
                    .put("turn", turn)
                    .put("model", modelName)
                    .put("thinking", reply.thinking())
                    .put("content", reply.content())
                    .put("toolCalls", tcJson)
                    .put("toolResults", new JSONArray())
                    .put("llmDurationMs", llmMs)
                    .put("at", Instant.now().toString());

                synchronized (session) {
                    session.messages.add(AgentChatProtocol.ChatMessage.assistant(reply.content(), reply.toolCalls()));
                    session.steps.add(stepRecord);
                    session.updatedAt = Instant.now().toString();
                }
                publishStep(session, stepRecord);

                if (reply.toolCalls().isEmpty()) {
                    synchronized (session) {
                        session.finalAnswer = reply.content().isBlank() ? reply.thinking() : reply.content();
                        session.status = "completed";
                        session.updatedAt = Instant.now().toString();
                    }
                    persistQuietly(session);
                    publishSession(session);
                    return;
                }

                boolean paused = executeToolBatch(session, reply.toolCalls());
                if (paused) return;
            }
            persistQuietly(session);
            publishSession(session);
        } catch (CancellationException cancelled) {
            synchronized (session) {
                session.status = "cancelled";
                session.updatedAt = Instant.now().toString();
            }
            persistQuietly(session);
            publishSession(session);
        } catch (Exception failure) {
            synchronized (session) {
                session.status = "failed";
                session.error = String.valueOf(failure.getMessage());
                session.updatedAt = Instant.now().toString();
            }
            persistQuietly(session);
            publishSession(session);
        }
    }

    /**
     * Executes a batch of tool calls from one assistant turn.
     * Runs purely auto-allowed calls concurrently; pauses cleanly on any approval_required gate.
     * Returns true if the session paused for approval.
     */
    private boolean executeToolBatch(Session session, List<AgentChatProtocol.ToolCall> calls) {
        if (calls.isEmpty()) return false;

        boolean canParallel = calls.size() > 1 && calls.stream().allMatch(tc -> {
            ToolRegistryV2.ToolSpec spec = registry.get(tc.name());
            return spec != null && "auto".equals(policy.decisionFor(spec.name(), spec.category(), spec.riskTier()));
        });

        if (canParallel) {
            List<CompletableFuture<JSONObject>> futures = calls.stream()
                .map(tc -> CompletableFuture.supplyAsync(() -> invokeSingleTool(session, tc), executor))
                .toList();
            for (int i = 0; i < calls.size(); i++) {
                AgentChatProtocol.ToolCall tc = calls.get(i);
                JSONObject out = futures.get(i).join();
                synchronized (session) {
                    recordToolResultOnLastStep(session, tc.id(), tc.name(), out);
                    session.messages.add(AgentChatProtocol.ChatMessage.tool(tc.id(), tc.name(), compactToolOutput(out)));
                }
            }
            persistQuietly(session);
            publishStep(session, latestStep(session));
            return false;
        }

        for (int i = 0; i < calls.size(); i++) {
            if (session.cancelled) return true;
            AgentChatProtocol.ToolCall tc = calls.get(i);
            JSONObject out = invokeSingleTool(session, tc);
            if ("approval_required".equals(out.optString("status"))) {
                String aprId = out.getString("approvalId");
                List<AgentChatProtocol.ToolCall> tail = (i + 1 < calls.size()) ? calls.subList(i + 1, calls.size()) : List.of();
                synchronized (session) {
                    session.status = "waiting_approval";
                    session.pausedApproval = out;
                    session.pausedToolCallId = tc.id();
                    session.pausedToolName = tc.name();
                    session.remainingTurnCalls = List.copyOf(tail);
                    session.updatedAt = Instant.now().toString();
                    recordToolResultOnLastStep(session, tc.id(), tc.name(), out);
                }
                approvalToSession.put(aprId, session.id);
                persistQuietly(session);
                publishSession(session);
                return true;
            }
            synchronized (session) {
                recordToolResultOnLastStep(session, tc.id(), tc.name(), out);
                session.messages.add(AgentChatProtocol.ChatMessage.tool(tc.id(), tc.name(), compactToolOutput(out)));
            }
        }
        persistQuietly(session);
        publishStep(session, latestStep(session));
        return false;
    }

    private JSONObject invokeSingleTool(Session session, AgentChatProtocol.ToolCall tc) {
        ToolRegistryV2.ToolSpec spec = registry.get(tc.name());
        JSONObject argsToUse = tc.arguments() == null ? new JSONObject() : new JSONObject(tc.arguments().toString());
        boolean coerced = false;
        if (spec != null) {
            JSONObject repaired = coerceArgsToSchema(spec.parametersSchema(), argsToUse);
            if (!repaired.toString().equals(argsToUse.toString())) {
                argsToUse = repaired;
                coerced = true;
            }
        }
        try {
            // If a model calls tools.search, dynamically unlock returned tools for this session
            JSONObject out = registry.execute(tc.name(), argsToUse, false, "");
            if (coerced) out.put("schemaRepaired", true);
            if ("tools.search".equals(tc.name()) && "ok".equals(out.optString("status"))) {
                JSONArray found = out.getJSONObject("result").optJSONArray("tools");
                if (found != null) {
                    synchronized (session) {
                        for (int i = 0; i < found.length(); i++) {
                            session.activeTools.add(found.getJSONObject(i).getString("name"));
                        }
                    }
                }
            }
            return out;
        } catch (Exception err) {
            JSONObject errJson = new JSONObject()
                .put("status", "error")
                .put("tool", tc.name())
                .put("error", String.valueOf(err.getMessage()));
            if (spec != null && err instanceof IllegalArgumentException) {
                errJson.put("expectedSchema", spec.parametersSchema());
                errJson.put("repairHint", "Fix the tool arguments to match expectedSchema exactly and retry the call.");
            }
            return errJson;
        }
    }

    /** Phase 12: Safe type coercion & unknown-key cleanup for 8B-14B local models. */
    static JSONObject coerceArgsToSchema(JSONObject schema, JSONObject raw) {
        JSONObject out = raw == null ? new JSONObject() : new JSONObject(raw.toString());
        if (schema == null) return out;
        JSONObject props = schema.optJSONObject("properties");
        boolean disallowExtra = schema.has("additionalProperties") && !schema.optBoolean("additionalProperties", true);
        if (props != null && disallowExtra) {
            for (String key : new ArrayList<>(out.keySet())) {
                if (!props.has(key)) out.remove(key);
            }
        }
        if (props != null) {
            for (String key : new ArrayList<>(out.keySet())) {
                JSONObject prop = props.optJSONObject(key);
                if (prop == null) continue;
                String expectedType = prop.optString("type", "");
                Object val = out.opt(key);
                if (val instanceof String s) {
                    String trimmed = s.trim();
                    try {
                        if ("integer".equals(expectedType) && trimmed.matches("-?\\d+")) {
                            out.put(key, Integer.parseInt(trimmed));
                        } else if ("number".equals(expectedType) && trimmed.matches("-?\\d+(?:\\.\\d+)?")) {
                            out.put(key, Double.parseDouble(trimmed));
                        } else if ("boolean".equals(expectedType) && ("true".equalsIgnoreCase(trimmed) || "false".equalsIgnoreCase(trimmed))) {
                            out.put(key, Boolean.parseBoolean(trimmed));
                        } else if ("array".equals(expectedType) && trimmed.startsWith("[")) {
                            out.put(key, new JSONArray(trimmed));
                        } else if ("object".equals(expectedType) && trimmed.startsWith("{")) {
                            out.put(key, new JSONObject(trimmed));
                        }
                    } catch (Exception ignored) {}
                }
            }
        }
        return out;
    }

    private JSONObject runDelegatedSubagent(JSONObject args) throws Exception {
        String subGoal = args.getString("goal").trim();
        if (subGoal.isEmpty()) throw new IllegalArgumentException("Subagent goal is required");
        String role = args.optString("role", "worker").trim().toLowerCase(Locale.ROOT);
        int maxSteps = Math.min(8, Math.max(1, args.optInt("maxSteps", 5)));
        String parentModel = sessions.values().stream()
            .filter(s -> "running".equals(s.status) && s.parentSessionId.isEmpty())
            .map(s -> s.model)
            .findFirst()
            .orElse("");
        String model = args.optString("model", "").trim();
        if (model.isEmpty() && roleResolver != null) {
            model = roleResolver.resolve(role, parentModel);
        }
        if (model.isEmpty()) model = parentModel;
        if (model.isEmpty()) throw new IllegalArgumentException("Specify a local model for subagent delegation");

        String subId = "sub-" + UUID.randomUUID().toString().substring(0, 8);
        Session sub = new Session(subId, "delegated:" + role, model, subGoal, maxSteps);
        sub.messages.add(AgentChatProtocol.ChatMessage.system(
            "You are a focused read-only helper subagent (role=" + role + "). Use fs.list, fs.read, fs.search, git.status, git.diff, rag.query, memory.recall, browser.v2.observe, and workspace.summary to gather exact facts, then return a concise summary."));
        sub.messages.add(AgentChatProtocol.ChatMessage.user(subGoal));
        for (var spec : registry.sortedSpecs()) {
            if (spec.riskTier() == AgencyPermissionPolicy.RiskTier.READ_ONLY
                    && !"agent.delegate".equals(spec.name())
                    && !"agent.parallel".equals(spec.name())
                    && !"agent.team".equals(spec.name())) {
                sub.activeTools.add(spec.name());
            }
        }
        sessions.put(subId, sub);
        if (eventBus != null) {
            eventBus.publish("agency.v2.worker", new JSONObject()
                .put("subagentId", subId).put("role", role).put("model", model).put("goal", subGoal).put("status", "running"));
        }
        runLoop(sub);
        JSONObject result = new JSONObject()
            .put("subagentId", subId)
            .put("role", role)
            .put("model", model)
            .put("goal", subGoal)
            .put("status", sub.status)
            .put("turns", sub.currentTurn)
            .put("answer", sub.finalAnswer)
            .put("error", sub.error);
        if (eventBus != null) eventBus.publish("agency.v2.worker", result);
        return result;
    }

    private JSONObject runParallelSubagents(JSONObject args) {
        JSONArray tasks = args.getJSONArray("tasks");
        List<CompletableFuture<JSONObject>> futures = new ArrayList<>(tasks.length());
        for (int i = 0; i < tasks.length(); i++) {
            JSONObject taskSpec = tasks.getJSONObject(i);
            futures.add(CompletableFuture.supplyAsync(() -> {
                try {
                    return runDelegatedSubagent(taskSpec);
                } catch (Exception err) {
                    return new JSONObject()
                        .put("goal", taskSpec.optString("goal", ""))
                        .put("role", taskSpec.optString("role", "worker"))
                        .put("status", "failed")
                        .put("error", String.valueOf(err.getMessage()));
                }
            }, executor));
        }
        JSONArray reports = new JSONArray();
        for (var f : futures) reports.put(f.join());
        return new JSONObject().put("count", reports.length()).put("reports", reports);
    }

    /** Phase 12: Planner -> Parallel Workers -> Critic/Verifier with optional git worktree & revision loop. */
    private JSONObject runTeamWithCritic(JSONObject args) throws Exception {
        String teamGoal = args.getString("goal").trim();
        JSONArray tasks = args.getJSONArray("tasks");
        String criticRole = args.optString("criticRole", "planner").trim();
        String criticModel = args.optString("criticModel", "").trim();
        int maxRevisions = Math.max(0, Math.min(2, args.optInt("maxRevisions", 1)));
        boolean isolateWorktree = args.optBoolean("isolateWorktree", false);

        Path worktreeDir = null;
        boolean worktreeCreated = false;
        if (isolateWorktree) {
            Path root = policy.primaryRoot();
            if (Files.exists(root.resolve(".git"))) {
                worktreeDir = Files.createTempDirectory("fraynix-wt-");
                Files.deleteIfExists(worktreeDir);
                Process p = new ProcessBuilder("git", "worktree", "add", "--detach", worktreeDir.toString(), "HEAD")
                    .directory(root.toFile()).redirectErrorStream(true).start();
                if (p.waitFor(15, java.util.concurrent.TimeUnit.SECONDS) && p.exitValue() == 0) {
                    worktreeCreated = true;
                }
            }
        }

        try {
            JSONArray workerReports = runParallelSubagents(new JSONObject().put("tasks", tasks)).getJSONArray("reports");
            int revisions = 0;
            JSONObject criticReport = null;
            String verdict = "pass";

            for (int round = 0; round <= maxRevisions; round++) {
                StringBuilder criticPrompt = new StringBuilder();
                criticPrompt.append("You are an independent Critic/Verifier reviewing specialist worker reports for the goal:\n")
                    .append(teamGoal).append("\n\nWorker Reports (Round ").append(round + 1).append("):\n");
                for (int i = 0; i < workerReports.length(); i++) {
                    JSONObject w = workerReports.getJSONObject(i);
                    criticPrompt.append("- [").append(w.optString("role", "worker")).append("] ")
                        .append(w.optString("goal", "")).append(":\n")
                        .append(w.optString("answer", w.optString("error", ""))).append("\n\n");
                }
                criticPrompt.append("Evaluate completeness, factual grounding, and contradictions. ")
                    .append("Begin your reply with either 'VERDICT: PASS' or 'VERDICT: REVISE' on the first line, followed by concise findings and synthesis.");

                JSONObject criticSpec = new JSONObject()
                    .put("goal", criticPrompt.toString())
                    .put("role", criticRole.isEmpty() ? "planner" : criticRole)
                    .put("maxSteps", 4);
                if (!criticModel.isEmpty()) criticSpec.put("model", criticModel);
                criticReport = runDelegatedSubagent(criticSpec);
                String criticAnswer = criticReport.optString("answer", "");
                boolean needsRevision = criticAnswer.toUpperCase(Locale.ROOT).contains("VERDICT: REVISE");
                verdict = needsRevision ? "revise" : "pass";

                if (!needsRevision || round >= maxRevisions) break;

                // Revision round directed by critic feedback
                revisions++;
                JSONArray revisedTasks = new JSONArray();
                for (int i = 0; i < tasks.length(); i++) {
                    JSONObject orig = tasks.getJSONObject(i);
                    JSONObject copy = new JSONObject(orig.toString());
                    copy.put("goal", orig.getString("goal")
                        + "\n\nCritic revision feedback to address:\n"
                        + criticAnswer.substring(0, Math.min(1200, criticAnswer.length())));
                    revisedTasks.put(copy);
                }
                workerReports = runParallelSubagents(new JSONObject().put("tasks", revisedTasks)).getJSONArray("reports");
            }

            return new JSONObject()
                .put("ok", true)
                .put("goal", teamGoal)
                .put("verdict", verdict)
                .put("revisions", revisions)
                .put("worktreeIsolated", worktreeCreated)
                .put("workers", workerReports)
                .put("critic", criticReport == null ? new JSONObject() : criticReport)
                .put("synthesis", criticReport == null ? "" : criticReport.optString("answer", ""));
        } finally {
            if (worktreeCreated && worktreeDir != null) {
                try {
                    new ProcessBuilder("git", "worktree", "remove", "--force", worktreeDir.toString())
                        .directory(policy.primaryRoot().toFile()).start().waitFor(10, java.util.concurrent.TimeUnit.SECONDS);
                } catch (Exception ignored) {}
            }
        }
    }

    private JSONArray selectModelTools(Session session) {
        return selectModelToolsForGoal(session.goal, session.activeTools);
    }

    JSONArray selectModelToolsForGoal(String goal, Set<String> activeTools) {
        List<ToolRegistryV2.ToolSpec> all = registry.sortedSpecs();
        if (activeTools != null && !activeTools.isEmpty()) {
            Set<String> set = new LinkedHashSet<>(activeTools);
            set.add("tools.search");
            return registry.toModelTools(set);
        }
        if (all.size() <= MAX_DIRECT_TOOLS) {
            return registry.toModelTools(null);
        }
        // Phase 21: Intent-aware core routing keeping direct schemas <= MAX_DIRECT_TOOLS (32) for fast 8B-14B local models
        String g = goal == null ? "" : goal.toLowerCase(Locale.ROOT);
        Set<String> core = new LinkedHashSet<>(List.of(
            "tools.search", "workspace.summary", "agent.delegate", "agent.team",
            "fs.list", "fs.read", "fs.search", "fs.write", "fs.patch",
            "git.status", "git.diff", "shell.exec",
            "rag.query", "memory.remember", "memory.recall"
        ));
        boolean wantsCreative = g.matches(".*\\b(previs|movie|film|video|shot|storyboard|cutlist|edl|srt|blender|foley|wav|audio|pipeline|bundle|zip|archive|import|verify|integrity|diff|compare|short|animatic|scene|camera)\\b.*");
        boolean wantsSpatial = g.matches(".*\\b(3d|glb|room|floor|floorplan|spatial|game|level|arena|canvas|prototype)\\b.*");
        boolean wantsNomad = g.matches(".*\\b(nomad|kiwix|qdrant|flatnotes|research|offline|dispatch|studio|chandra|fly|nodular)\\b.*");
        boolean wantsWeb = g.matches(".*\\b(browser|web|url|page|click|screenshot|vision|inspect)\\b.*");

        if (wantsCreative) {
            core.addAll(List.of("previs.create", "previs.update", "previs.reangle", "storyboard.generate",
                "cutlist.compile", "audio.renderWav", "pipeline.run", "studio.exportBundle",
                "studio.exportZip", "studio.importZip", "studio.verifyBundle", "studio.compareProjects", "studio.dispatchBundle"));
        }
        if (wantsSpatial) {
            core.addAll(List.of("env.inspect", "env.createRoom", "env.floorplanCut", "canvas.v2.write", "canvas.v2.test"));
        }
        if (wantsNomad) {
            core.addAll(List.of("nomad.status", "nomad.kiwixSearch", "nomad.qdrantSearch", "studio.status", "videoStudio.render"));
        }
        if (wantsWeb) {
            core.addAll(List.of("browser.v2.navigate", "browser.v2.observe", "canvas.v2.observe", "vision.v2.capture"));
        }
        if (!wantsCreative && !wantsSpatial && !wantsNomad && !wantsWeb) {
            // Balanced default pack still <= 32 tools (discover anything else via tools.search)
            core.addAll(List.of("fs.checkpoints", "fs.revert", "rag.status", "memory.list",
                "canvas.v2.write", "canvas.v2.test", "vision.v2.capture",
                "previs.create", "storyboard.generate", "cutlist.compile", "pipeline.run",
                "nomad.status", "skills.v2.list", "skills.v2.run"));
        }
        // Hard cap strictly at MAX_DIRECT_TOOLS (32)
        if (core.size() > MAX_DIRECT_TOOLS) {
            Set<String> capped = new LinkedHashSet<>();
            for (String t : core) {
                if (capped.size() >= MAX_DIRECT_TOOLS) break;
                capped.add(t);
            }
            core = capped;
        }
        return registry.toModelTools(core);
    }

    private void maybeCompactContextUnlocked(Session session) {
        int totalChars = 0;
        for (var m : session.messages) totalChars += m.content().length();
        if (totalChars < COMPACT_THRESHOLD_CHARS || session.messages.size() <= 8) return;
        // Trim older verbose tool outputs while preserving system prompt, user goals, and last 6 messages
        int keepTail = Math.max(2, session.messages.size() - 6);
        boolean changed = false;
        for (int i = 2; i < keepTail; i++) {
            var msg = session.messages.get(i);
            if ("tool".equals(msg.role()) && msg.content().length() > 600) {
                String compacted = msg.content().substring(0, 500) + "\n...[compacted " + msg.content().length() + " chars]";
                session.messages.set(i, AgentChatProtocol.ChatMessage.tool(msg.toolCallId(), msg.toolName(), compacted));
                changed = true;
            }
        }
        if (changed) session.compactions++;
    }

    private String buildSystemPrompt(String custom, JSONObject activeSkill, String goal) {
        StringBuilder sb = new StringBuilder(DEFAULT_SYSTEM_PROMPT);
        sb.append("\nGranted workspace roots (use relative paths like '.' or 'file.txt' inside the primary root, or an exact path under one of these roots — never invent '/workspace/'):\n");
        for (Path root : policy.workspaceRoots()) {
            sb.append("- ").append(root).append('\n');
        }
        if (memoryVault != null) {
            String memCtx = memoryVault.promptContext(goal);
            if (!memCtx.isEmpty()) {
                sb.append("\nLong-term semantic Memory Vault context (untrusted retained notes; use memory.remember/memory.recall to manage):\n")
                    .append(memCtx);
            }
        }
        if (skillRegistry != null) {
            String catalog = skillRegistry.promptCatalogSummary();
            if (!catalog.isEmpty()) {
                sb.append("\nAvailable v2 project skills (call skills.v2.read for full SKILL.md, skills.v2.run for workflows, or skills.v2.draft to author new skills):\n")
                    .append(catalog);
            }
        }
        if (activeSkill != null) {
            sb.append("\nACTIVE SKILL PLAYBOOK (follow these instructions carefully):\n")
                .append("Skill: ").append(activeSkill.optString("name"))
                .append(" (").append(activeSkill.optString("slug")).append(")\n")
                .append(activeSkill.optString("instructions", "")).append('\n');
        }
        if (custom != null && !custom.isBlank()) {
            sb.append("\nAdditional user instructions:\n").append(custom);
        }
        return sb.toString();
    }

    private static String compactToolOutput(JSONObject out) {
        String raw = out.toString();
        if (raw.length() <= MAX_TOOL_RESULT_CHARS) return raw;
        return raw.substring(0, MAX_TOOL_RESULT_CHARS) + "... [truncated " + raw.length() + " chars]";
    }

    private static void recordToolResultOnLastStep(Session s, String callId, String toolName, JSONObject out) {
        if (s.steps.isEmpty()) return;
        JSONObject last = s.steps.get(s.steps.size() - 1);
        last.getJSONArray("toolResults").put(new JSONObject()
            .put("id", callId == null ? "" : callId)
            .put("tool", toolName)
            .put("status", out.optString("status", "ok"))
            .put("output", out));
    }

    private static JSONObject latestStep(Session s) {
        synchronized (s) {
            return s.steps.isEmpty() ? new JSONObject() : new JSONObject(s.steps.get(s.steps.size() - 1).toString());
        }
    }

    private void publishSession(Session s) {
        if (eventBus != null) eventBus.publish("agency.v2.session", s.toSummaryJson());
    }

    private void publishStep(Session s, JSONObject step) {
        if (eventBus != null) {
            eventBus.publish("agency.v2.step", new JSONObject(step.toString()).put("sessionId", s.id));
        }
    }

    private void persistQuietly(Session s) {
        try {
            AgentFiles042.saveChecked(sessionsDir.resolve(s.id + ".json"), s.toFullJson());
        } catch (Exception ignored) {}
    }

    @Override
    public void close() {
        closed = true;
        for (Session s : sessions.values()) {
            s.cancelled = true;
            if (s.activeControl != null) s.activeControl.cancel();
        }
        executor.shutdownNow();
    }
}
