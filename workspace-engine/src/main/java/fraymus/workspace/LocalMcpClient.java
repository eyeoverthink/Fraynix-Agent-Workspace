package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Offline local stdio Model Context Protocol (MCP) JSON-RPC 2.0 host.
 * Spawns configured local stdio MCP servers, discovers their tools via tools/list,
 * registers them dynamically into ToolRegistryV2, and dispatches tools/call with
 * scrubbed environments, timeouts, and clean process teardown.
 */
final class LocalMcpClient implements AutoCloseable {
    record ServerConfig(String id, String name, String command, List<String> args, String cwd, boolean enabled) {
        JSONObject toJson() {
            return new JSONObject()
                .put("id", id)
                .put("name", name)
                .put("command", command)
                .put("args", new JSONArray(args))
                .put("cwd", cwd)
                .put("enabled", enabled);
        }

        static ServerConfig fromJson(JSONObject obj) {
            String rawId = obj.optString("id", "").trim();
            String name = obj.optString("name", rawId).trim();
            String id = sanitizeId(rawId.isEmpty() ? name : rawId);
            String command = obj.getString("command").trim();
            if (command.isEmpty()) throw new IllegalArgumentException("MCP server command is required");
            List<String> args = new ArrayList<>();
            JSONArray rawArgs = obj.optJSONArray("args");
            if (rawArgs != null) {
                for (int i = 0; i < rawArgs.length(); i++) args.add(rawArgs.getString(i));
            }
            String cwd = obj.optString("cwd", "").trim();
            boolean enabled = obj.optBoolean("enabled", true);
            return new ServerConfig(id, name.isEmpty() ? id : name, command, List.copyOf(args), cwd, enabled);
        }
    }

    private final class McpSession implements AutoCloseable {
        final ServerConfig config;
        final Process process;
        final BufferedWriter stdin;
        final Thread readerThread;
        final AtomicLong nextId = new AtomicLong(1);
        final Map<Long, CompletableFuture<JSONObject>> pending = new ConcurrentHashMap<>();
        final List<String> registeredToolNames = new ArrayList<>();
        volatile String serverInfo = "";
        volatile String lastError = "";
        volatile boolean connected;

        McpSession(ServerConfig config, Path defaultCwd) throws IOException {
            this.config = config;
            List<String> argv = new ArrayList<>();
            argv.add(config.command());
            argv.addAll(config.args());
            ProcessBuilder pb = new ProcessBuilder(argv);
            Path workDir = config.cwd().isEmpty() ? defaultCwd : Path.of(config.cwd()).toAbsolutePath().normalize();
            if (Files.isDirectory(workDir)) pb.directory(workDir.toFile());
            pb.environment().remove("FRAYNIX_WORKSPACE_TOKEN");
            pb.environment().remove("FRAYNIX_GAME_TOKEN");
            this.process = pb.start();
            this.stdin = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
            this.readerThread = new Thread(this::readLoop, "fraynix-mcp-" + config.id());
            this.readerThread.setDaemon(true);
            this.readerThread.start();
            // Drain stderr so child process never blocks on full pipe buffer
            Thread errDrainer = new Thread(() -> {
                try (var br = new BufferedReader(new InputStreamReader(process.getErrorStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        if (!line.isBlank()) lastError = line.length() > 300 ? line.substring(0, 300) : line;
                    }
                } catch (Exception ignored) {}
            }, "fraynix-mcp-err-" + config.id());
            errDrainer.setDaemon(true);
            errDrainer.start();
        }

        private void readLoop() {
            try (var br = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    String trimmed = line.trim();
                    if (trimmed.isEmpty() || !trimmed.startsWith("{")) continue;
                    try {
                        JSONObject msg = new JSONObject(trimmed);
                        if (msg.has("id") && !msg.isNull("id")) {
                            long id = msg.getLong("id");
                            CompletableFuture<JSONObject> future = pending.remove(id);
                            if (future != null) future.complete(msg);
                        }
                    } catch (Exception ignored) {}
                }
            } catch (Exception e) {
                lastError = String.valueOf(e.getMessage());
            } finally {
                connected = false;
                for (var entry : pending.entrySet()) {
                    entry.getValue().completeExceptionally(new IOException("MCP server disconnected: " + config.id()));
                }
                pending.clear();
            }
        }

        synchronized void sendRaw(JSONObject payload) throws IOException {
            stdin.write(payload.toString());
            stdin.write('\n');
            stdin.flush();
        }

        JSONObject rpc(String method, JSONObject params, int timeoutSeconds) throws Exception {
            long id = nextId.getAndIncrement();
            CompletableFuture<JSONObject> future = new CompletableFuture<>();
            pending.put(id, future);
            try {
                sendRaw(new JSONObject()
                    .put("jsonrpc", "2.0")
                    .put("id", id)
                    .put("method", method)
                    .put("params", params == null ? new JSONObject() : params));
                JSONObject resp = future.get(timeoutSeconds, TimeUnit.SECONDS);
                if (resp.has("error") && !resp.isNull("error")) {
                    JSONObject err = resp.getJSONObject("error");
                    throw new IOException("MCP " + method + " error: " + err.optString("message", err.toString()));
                }
                return resp.optJSONObject("result") == null ? new JSONObject() : resp.getJSONObject("result");
            } finally {
                pending.remove(id);
            }
        }

        void initializeAndRegister(ToolRegistryV2 registry) throws Exception {
            JSONObject initResult = rpc("initialize", new JSONObject()
                .put("protocolVersion", "2024-11-05")
                .put("capabilities", new JSONObject())
                .put("clientInfo", new JSONObject().put("name", "fraynix-agent-workspace").put("version", "0.2.0")), 15);
            JSONObject info = initResult.optJSONObject("serverInfo");
            if (info != null) {
                serverInfo = info.optString("name", "") + " " + info.optString("version", "");
            }
            sendRaw(new JSONObject().put("jsonrpc", "2.0").put("method", "notifications/initialized").put("params", new JSONObject()));

            JSONObject listResult = rpc("tools/list", new JSONObject(), 15);
            JSONArray remoteTools = listResult.optJSONArray("tools");
            String prefix = "mcp." + config.id() + ".";
            registry.unregisterByPrefix(prefix);
            registeredToolNames.clear();

            if (remoteTools != null) {
                for (int i = 0; i < remoteTools.length(); i++) {
                    JSONObject item = remoteTools.optJSONObject(i);
                    if (item == null) continue;
                    String remoteName = item.optString("name", "").trim();
                    if (remoteName.isEmpty()) continue;
                    String localName = prefix + sanitizeId(remoteName);
                    String desc = item.optString("description", "MCP tool " + remoteName + " from " + config.name());
                    JSONObject schema = sanitizeSchema(item.optJSONObject("inputSchema"));
                    JSONObject annotations = item.optJSONObject("annotations");
                    boolean readOnly = annotations != null && annotations.optBoolean("readOnlyHint", false);
                    AgencyPermissionPolicy.RiskTier tier = readOnly
                        ? AgencyPermissionPolicy.RiskTier.READ_ONLY
                        : AgencyPermissionPolicy.RiskTier.EXECUTION;
                    registry.register(new ToolRegistryV2.ToolSpec(
                        localName,
                        "mcp",
                        "[MCP:" + config.name() + "] " + desc,
                        tier,
                        schema,
                        args -> callTool(remoteName, args)
                    ));
                    registeredToolNames.add(localName);
                }
            }
            connected = true;
            lastError = "";
        }

        JSONObject callTool(String remoteName, JSONObject args) throws Exception {
            if (!process.isAlive()) throw new IOException("MCP server " + config.id() + " is not running; reconnect it first");
            JSONObject result = rpc("tools/call", new JSONObject()
                .put("name", remoteName)
                .put("arguments", args == null ? new JSONObject() : args), 30);
            return new JSONObject()
                .put("serverId", config.id())
                .put("remoteTool", remoteName)
                .put("isError", result.optBoolean("isError", false))
                .put("content", result.optJSONArray("content") == null ? new JSONArray() : result.getJSONArray("content"));
        }

        @Override
        public void close() {
            connected = false;
            try { stdin.close(); } catch (Exception ignored) {}
            process.descendants().forEach(ProcessHandle::destroyForcibly);
            process.destroyForcibly();
        }
    }

    private final Path configFile;
    private final Path defaultCwd;
    private final ToolRegistryV2 registry;
    private final EventStreamBus eventBus;
    private final Map<String, ServerConfig> configs = new LinkedHashMap<>();
    private final Map<String, McpSession> sessions = new ConcurrentHashMap<>();

    LocalMcpClient(Path project, AgencyPermissionPolicy policy, ToolRegistryV2 registry, EventStreamBus eventBus) throws IOException {
        Path v2Dir = project.resolve("runtime-v2");
        Files.createDirectories(v2Dir);
        this.configFile = v2Dir.resolve("mcp-servers.json");
        this.defaultCwd = policy.primaryRoot();
        this.registry = registry;
        this.eventBus = eventBus;
        loadConfigs();
    }

    private void loadConfigs() {
        if (!Files.isRegularFile(configFile)) return;
        try {
            JSONObject data = AgentFiles042.loadChecked(configFile);
            JSONArray list = data.optJSONArray("servers");
            if (list != null) {
                for (int i = 0; i < list.length(); i++) {
                    ServerConfig sc = ServerConfig.fromJson(list.getJSONObject(i));
                    configs.put(sc.id(), sc);
                }
            }
        } catch (Exception ignored) {}
    }

    private void saveConfigsUnlocked() throws IOException {
        JSONArray arr = new JSONArray();
        for (ServerConfig sc : configs.values()) arr.put(sc.toJson());
        AgentFiles042.saveChecked(configFile, new JSONObject().put("servers", arr));
    }

    synchronized void connectEnabledOnStartup() {
        for (ServerConfig sc : configs.values()) {
            if (sc.enabled()) {
                try { connectUnlocked(sc); } catch (Exception ignored) {}
            }
        }
    }

    synchronized JSONObject list() {
        JSONArray out = new JSONArray();
        for (ServerConfig sc : configs.values()) {
            McpSession s = sessions.get(sc.id());
            JSONObject row = sc.toJson()
                .put("connected", s != null && s.connected && s.process.isAlive())
                .put("serverInfo", s == null ? "" : s.serverInfo.trim())
                .put("toolCount", s == null ? 0 : s.registeredToolNames.size())
                .put("tools", s == null ? new JSONArray() : new JSONArray(s.registeredToolNames))
                .put("lastError", s == null ? "" : s.lastError);
            out.put(row);
        }
        return new JSONObject().put("servers", out);
    }

    synchronized JSONObject add(JSONObject raw) throws Exception {
        ServerConfig sc = ServerConfig.fromJson(raw);
        disconnectUnlocked(sc.id());
        configs.put(sc.id(), sc);
        saveConfigsUnlocked();
        String connectError = "";
        if (sc.enabled()) {
            try { connectUnlocked(sc); }
            catch (Exception e) { connectError = String.valueOf(e.getMessage()); }
        }
        publishUpdated();
        return list().put("added", sc.id()).put("connectError", connectError);
    }

    synchronized JSONObject remove(String id) throws IOException {
        String key = sanitizeId(id);
        disconnectUnlocked(key);
        configs.remove(key);
        saveConfigsUnlocked();
        publishUpdated();
        return list().put("removed", key);
    }

    synchronized JSONObject reconnect(String id) throws Exception {
        String key = sanitizeId(id);
        ServerConfig sc = configs.get(key);
        if (sc == null) throw new IllegalArgumentException("Unknown MCP server id: " + id);
        disconnectUnlocked(key);
        connectUnlocked(sc);
        publishUpdated();
        return list();
    }

    private void connectUnlocked(ServerConfig sc) throws Exception {
        McpSession session = new McpSession(sc, defaultCwd);
        try {
            session.initializeAndRegister(registry);
            sessions.put(sc.id(), session);
        } catch (Exception failure) {
            session.close();
            throw failure;
        }
    }

    private void disconnectUnlocked(String id) {
        registry.unregisterByPrefix("mcp." + id + ".");
        McpSession existing = sessions.remove(id);
        if (existing != null) existing.close();
    }

    private void publishUpdated() {
        if (eventBus != null) eventBus.publish("mcp.updated", list());
    }

    @Override
    public synchronized void close() {
        for (String id : new ArrayList<>(sessions.keySet())) {
            disconnectUnlocked(id);
        }
    }

    private static String sanitizeId(String raw) {
        String clean = (raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT)).replaceAll("[^a-z0-9-]+", "-").replaceAll("^-+|-+$", "");
        if (clean.isEmpty()) throw new IllegalArgumentException("Invalid identifier");
        return clean;
    }

    private static JSONObject sanitizeSchema(JSONObject raw) {
        if (raw == null) {
            return new JSONObject("{\"type\":\"object\",\"properties\":{}}");
        }
        JSONObject copy = new JSONObject(raw.toString());
        if (!copy.has("type")) copy.put("type", "object");
        if ("object".equals(copy.optString("type")) && !copy.has("properties")) {
            copy.put("properties", new JSONObject());
        }
        return copy;
    }
}
