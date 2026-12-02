package fraymus.workspace;

import org.json.JSONObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Approval-gated, workspace-scoped local command runner for offline private models.
 * Scrubs Fraynix bearer tokens, locks working directory inside granted roots,
 * caps stdout/stderr, and enforces strict execution timeouts.
 */
final class SandboxedShellTool {
    private static final int MAX_STDOUT = 65_536;
    private static final int MAX_STDERR = 32_768;

    private SandboxedShellTool() {}

    static void register(ToolRegistryV2 registry, AgencyPermissionPolicy policy) {
        registry.register(new ToolRegistryV2.ToolSpec(
            "shell.exec",
            "shell",
            "Execute a local shell command inside a granted workspace directory with timeout and output capture.",
            AgencyPermissionPolicy.RiskTier.EXECUTION,
            new JSONObject("""
                {"type":"object","properties":{"command":{"type":"string"},"cwd":{"type":"string"},"timeoutSeconds":{"type":"integer","minimum":1,"maximum":300},"shell":{"type":"string","enum":["default","powershell","cmd","sh"]}},"required":["command"],"additionalProperties":false}
                """),
            args -> execute(policy, args)
        ));
    }

    private static JSONObject execute(AgencyPermissionPolicy policy, JSONObject args) throws Exception {
        String command = args.getString("command").trim();
        if (command.isEmpty()) throw new IllegalArgumentException("Command cannot be empty");
        Path cwd = policy.resolveScopedPath(args.optString("cwd", "."), false);
        if (!Files.isDirectory(cwd)) throw new IOException("Working directory does not exist: " + cwd);
        int timeout = Math.min(300, Math.max(1, args.optInt("timeoutSeconds", policy.shellTimeoutSeconds())));
        String requestedShell = args.optString("shell", "default").toLowerCase(Locale.ROOT);
        boolean isWindows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");

        List<String> argv;
        if ("powershell".equals(requestedShell)) {
            argv = List.of("powershell.exe", "-NoProfile", "-NonInteractive", "-Command", command);
        } else if ("cmd".equals(requestedShell) || ("default".equals(requestedShell) && isWindows)) {
            argv = List.of("cmd.exe", "/c", command);
        } else {
            argv = List.of("/bin/sh", "-c", command);
        }

        ProcessBuilder pb = new ProcessBuilder(argv);
        pb.directory(cwd.toFile());
        // Scrub control-plane and cloud credentials from child environment
        for (String secret : List.of("FRAYNIX_WORKSPACE_TOKEN", "FRAYNIX_GAME_TOKEN",
                "OPENAI_API_KEY", "ANTHROPIC_API_KEY", "GEMINI_API_KEY", "GITHUB_TOKEN", "GH_TOKEN", "AWS_SECRET_ACCESS_KEY")) {
            pb.environment().remove(secret);
        }

        long start = System.nanoTime();
        Process proc = pb.start();
        try {
            CompletableFuture<byte[]> stdoutFuture = CompletableFuture.supplyAsync(() -> {
                try (var in = proc.getInputStream()) { return in.readNBytes(MAX_STDOUT); }
                catch (IOException e) { return new byte[0]; }
            });
            CompletableFuture<byte[]> stderrFuture = CompletableFuture.supplyAsync(() -> {
                try (var in = proc.getErrorStream()) { return in.readNBytes(MAX_STDERR); }
                catch (IOException e) { return new byte[0]; }
            });

            boolean finished = proc.waitFor(timeout, TimeUnit.SECONDS);
            if (!finished) {
                proc.descendants().forEach(ProcessHandle::destroyForcibly);
                proc.destroyForcibly();
                throw new IOException("Command timed out after " + timeout + "s");
            }
            long durationMs = (System.nanoTime() - start) / 1_000_000;
            byte[] stdoutBytes = stdoutFuture.get(5, TimeUnit.SECONDS);
            byte[] stderrBytes = stderrFuture.get(5, TimeUnit.SECONDS);
            String stdout = new String(stdoutBytes, StandardCharsets.UTF_8);
            String stderr = new String(stderrBytes, StandardCharsets.UTF_8);

            return new JSONObject()
                .put("command", command)
                .put("cwd", cwd.toString())
                .put("exitCode", proc.exitValue())
                .put("stdout", stdout)
                .put("stderr", stderr)
                .put("stdoutTruncated", stdoutBytes.length >= MAX_STDOUT)
                .put("stderrTruncated", stderrBytes.length >= MAX_STDERR)
                .put("durationMs", durationMs)
                .put("stdoutSha256", WorkspaceFsTools.sha256(stdoutBytes));
        } finally {
            // Ensure no orphaned child processes outlive the bounded command
            proc.descendants().forEach(ProcessHandle::destroyForcibly);
            if (proc.isAlive()) proc.destroyForcibly();
        }
    }
}
