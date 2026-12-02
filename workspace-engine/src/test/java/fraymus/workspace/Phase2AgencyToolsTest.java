package fraymus.workspace;

import com.sun.net.httpserver.HttpServer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.Assert.*;

public class Phase2AgencyToolsTest {
    private static final String TOKEN = "b".repeat(64);

    @Test
    public void fsToolsEnforceScopeAndDigestBoundApprovals() throws Exception {
        Path project = Files.createTempDirectory("fraynix-phase2-fs-");
        Path outside = Files.createTempDirectory("fraynix-phase2-outside-");
        Files.writeString(outside.resolve("secret.txt"), "top-secret");

        var policy = new AgencyPermissionPolicy(project);
        var registry = new ToolRegistryV2(policy, null);
        WorkspaceFsTools.registerAll(registry, policy);
        SandboxedShellTool.register(registry, policy);

        // 1. Path traversal outside granted roots is refused
        assertThrows(SecurityException.class, () ->
            registry.execute("fs.read", new JSONObject().put("path", outside.resolve("secret.txt").toString()), false, ""));

        // 2. Write requires approval by default (writeMode = "approve")
        JSONObject pending = registry.execute("fs.write", new JSONObject()
            .put("path", "notes/hello.md")
            .put("content", "# Hello Offline\nLine 2\n"), false, "");
        assertEquals("approval_required", pending.getString("status"));
        String approvalId = pending.getString("approvalId");
        String sha = pending.getString("approvalSha256");

        // Wrong digest must fail while leaving the pending approval intact
        assertThrows(SecurityException.class, () ->
            registry.resolveApproval(approvalId, "deadbeef", "approve"));

        // Approve with exact SHA-256 executes write and returns receipt
        JSONObject written = registry.resolveApproval(approvalId, sha, "approve");
        assertEquals("ok", written.getString("status"));
        String afterSha = written.getJSONObject("result").getString("afterSha256");
        assertFalse(afterSha.isEmpty());

        // 3. Read & search auto-succeed (readMode = "auto")
        JSONObject read = registry.execute("fs.read", new JSONObject().put("path", "notes/hello.md"), false, "");
        assertTrue(read.getJSONObject("result").getString("content").contains("Hello Offline"));

        JSONObject search = registry.execute("fs.search", new JSONObject().put("query", "Offline"), false, "");
        assertEquals(1, search.getJSONObject("result").getInt("count"));

        // 4. Patch with optimistic SHA lock + session approval
        JSONObject patchPending = registry.execute("fs.patch", new JSONObject()
            .put("path", "notes/hello.md")
            .put("target", "Line 2")
            .put("replacement", "Line Two Patched")
            .put("expectedSha256", afterSha), false, "");
        assertEquals("approval_required", patchPending.getString("status"));
        JSONObject patched = registry.resolveApproval(patchPending.getString("approvalId"), patchPending.getString("approvalSha256"), "approve_session");
        assertEquals("ok", patched.getString("status"));
        assertEquals(1, patched.getJSONObject("result").getInt("replacements"));

        // Second fs.patch auto-runs because approve_session granted fs.patch for this session
        JSONObject patchedAgain = registry.execute("fs.patch", new JSONObject()
            .put("path", "notes/hello.md")
            .put("target", "Line Two Patched")
            .put("replacement", "Line Two Final"), false, "");
        assertEquals("ok", patchedAgain.getString("status"));

        // 5. Sandboxed shell scrubs control-plane token and runs inside workspace root
        policy.update(new JSONObject().put("shellMode", "auto"));
        JSONObject shellRes = registry.execute("shell.exec", new JSONObject()
            .put("command", "echo fraynix-shell-ok"), false, "");
        assertEquals(0, shellRes.getJSONObject("result").getInt("exitCode"));
        assertTrue(shellRes.getJSONObject("result").getString("stdout").contains("fraynix-shell-ok"));

        // Audit log recorded entries
        Path audit = project.resolve("runtime-v2").resolve("tool-audit.jsonl");
        assertTrue(Files.isRegularFile(audit));
        assertTrue(Files.readAllLines(audit).size() >= 5);
    }

    @Test
    public void ragStoreHybridDenseAndLexicalSearchWorks() throws Exception {
        Path project = Files.createTempDirectory("fraynix-phase2-rag-");
        var policy = new AgencyPermissionPolicy(project);
        Files.writeString(policy.primaryRoot().resolve("architecture.md"),
            "Fraynix uses Bullet physics and local Ollama models for offline agency.\n");
        Files.writeString(policy.primaryRoot().resolve("cooking.md"),
            "Sourdough bread requires flour, water, salt, and fermentation.\n");

        // Deterministic mock dense embedder (2D vector: [tech, food])
        LocalRagStore.EmbeddingProvider mockEmbed = texts -> {
            List<double[]> vecs = texts.stream().map(t -> {
                String lower = t.toLowerCase();
                double tech = (lower.contains("physics") || lower.contains("ollama") || lower.contains("fraynix") || lower.contains("offline")) ? 1.0 : 0.0;
                double food = (lower.contains("bread") || lower.contains("flour") || lower.contains("sourdough")) ? 1.0 : 0.0;
                return new double[]{tech + 0.01, food + 0.01};
            }).toList();
            return new LocalRagStore.EmbeddingBatch("mock-embed:v1", vecs);
        };

        var rag = new LocalRagStore(project, policy, mockEmbed);
        JSONObject idx = rag.indexPath(new JSONObject());
        assertEquals(2, idx.getInt("indexedFiles"));
        assertEquals("mock-embed:v1", idx.getString("embeddingModel"));
        assertEquals(2, idx.getInt("dimensions"));

        JSONObject q = rag.query(new JSONObject().put("query", "offline physics agency").put("topK", 2));
        assertEquals("hybrid-dense+lexical", q.getString("mode"));
        assertTrue(q.getJSONArray("hits").getJSONObject(0).getString("path").endsWith("architecture.md"));

        // Verify persistence across reload
        var reloaded = new LocalRagStore(project, policy, mockEmbed);
        assertEquals(2, reloaded.status().getInt("files"));
        assertEquals(2, reloaded.status().getInt("chunks"));
    }

    @Test
    public void localStdioMcpServerDiscoversAndExecutesToolsViaWorkspaceServer() throws Exception {
        Path project = Files.createTempDirectory("fraynix-phase2-mcp-");
        // Write a tiny real stdio MCP JSON-RPC 2.0 server in Node.js
        Path mcpScript = project.resolve("mock-mcp-server.cjs");
        Files.writeString(mcpScript, """
            const readline = require('node:readline');
            const rl = readline.createInterface({ input: process.stdin });
            rl.on('line', line => {
              if (!line.trim()) return;
              const msg = JSON.parse(line);
              if (msg.method === 'initialize') {
                process.stdout.write(JSON.stringify({
                  jsonrpc: '2.0', id: msg.id,
                  result: { protocolVersion: '2024-11-05', capabilities: { tools: {} }, serverInfo: { name: 'mock-mcp', version: '1.0' } }
                }) + '\\n');
              } else if (msg.method === 'tools/list') {
                process.stdout.write(JSON.stringify({
                  jsonrpc: '2.0', id: msg.id,
                  result: {
                    tools: [{
                      name: 'echo_upper',
                      description: 'Uppercase text via local stdio MCP',
                      annotations: { readOnlyHint: true },
                      inputSchema: { type: 'object', properties: { text: { type: 'string' } }, required: ['text'] }
                    }]
                  }
                }) + '\\n');
              } else if (msg.method === 'tools/call') {
                const txt = String(msg.params?.arguments?.text || '').toUpperCase();
                const leaked = Boolean(process.env.FRAYNIX_WORKSPACE_TOKEN);
                process.stdout.write(JSON.stringify({
                  jsonrpc: '2.0', id: msg.id,
                  result: { content: [{ type: 'text', text: txt + (leaked ? ':LEAKED' : ':SAFE') }] }
                }) + '\\n');
              }
            });
            """);

        try (WorkspaceServer server = new WorkspaceServer(project, TOKEN)) {
            HttpServer http = server.start();
            String origin = "http://127.0.0.1:" + http.getAddress().getPort();

            // Register & connect local stdio MCP server
            JSONObject added = post(origin + "/api/v2/mcp/add", new JSONObject()
                .put("id", "mock")
                .put("name", "Mock Local MCP")
                .put("command", "node")
                .put("args", new JSONArray().put(mcpScript.toString())));
            assertEquals("", added.getString("connectError"));
            JSONObject serverRow = added.getJSONArray("servers").getJSONObject(0);
            assertTrue(serverRow.getBoolean("connected"));
            assertEquals(1, serverRow.getInt("toolCount"));

            // Execute discovered MCP tool (readOnlyHint -> READ_ONLY -> auto-runs!)
            JSONObject exec = post(origin + "/api/v2/tools/execute", new JSONObject()
                .put("tool", "mcp.mock.echo-upper")
                .put("args", new JSONObject().put("text", "hello mcp")));
            assertEquals("ok", exec.getString("status"));
            String outText = exec.getJSONObject("result").getJSONArray("content").getJSONObject(0).getString("text");
            assertEquals("HELLO MCP:SAFE", outText);

            // Clean removal unregisters tools
            JSONObject removed = post(origin + "/api/v2/mcp/remove", new JSONObject().put("id", "mock"));
            assertEquals(0, removed.getJSONArray("servers").length());
        }
    }

    private static JSONObject post(String url, JSONObject body) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) URI.create(url).toURL().openConnection();
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setRequestProperty("Authorization", "Bearer " + TOKEN);
        conn.setRequestProperty("Content-Type", "application/json");
        try (var out = conn.getOutputStream()) {
            out.write(body.toString().getBytes(StandardCharsets.UTF_8));
        }
        int code = conn.getResponseCode();
        byte[] bytes;
        try (var in = code == 200 ? conn.getInputStream() : conn.getErrorStream()) {
            bytes = in.readAllBytes();
        }
        if (code != 200) throw new AssertionError("HTTP " + code + ": " + new String(bytes, StandardCharsets.UTF_8));
        return new JSONObject(new String(bytes, StandardCharsets.UTF_8));
    }
}
