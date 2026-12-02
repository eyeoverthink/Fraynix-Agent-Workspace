package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Phase 14: 100% offline local voice service (STT via local whisper.cpp / whisper CLI,
 * TTS via local piper CLI or native OS offline speech synthesizer such as Windows SAPI / macOS say / espeak-ng).
 * Zero cloud calls.
 */
final class LocalVoiceServiceV2 {
    private final Path configFile;
    private final AgencyPermissionPolicy policy;
    private String whisperBinary = "";
    private String whisperModelPath = "";
    private String piperBinary = "";
    private String piperVoicePath = "";

    LocalVoiceServiceV2(Path project, AgencyPermissionPolicy policy) throws IOException {
        Path v2Dir = project.resolve("runtime-v2");
        Files.createDirectories(v2Dir);
        this.configFile = v2Dir.resolve("voice-config.json");
        this.policy = policy;
        loadIfPresent();
    }

    void registerTools(ToolRegistryV2 registry) {
        registry.register(new ToolRegistryV2.ToolSpec(
            "voice.status",
            "voice",
            "Inspect available 100% offline local TTS (Piper / native OS speech) and STT (whisper.cpp) backends.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("{\"type\":\"object\",\"properties\":{},\"additionalProperties\":false}"),
            args -> status()
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "voice.speak",
            "voice",
            "Speak a concise status update aloud using 100% local offline text-to-speech (no cloud APIs).",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("""
                {"type":"object","properties":{"text":{"type":"string"},"rate":{"type":"integer","minimum":-5,"maximum":5}},"required":["text"],"additionalProperties":false}
                """),
            args -> speak(args.getString("text"), args.optInt("rate", 0))
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "voice.transcribe",
            "voice",
            "Transcribe a local workspace audio file (.wav/.mp3/.m4a/.ogg) using local offline whisper.cpp CLI.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("""
                {"type":"object","properties":{"path":{"type":"string"}},"required":["path"],"additionalProperties":false}
                """),
            args -> transcribe(args.getString("path"))
        ));
    }

    synchronized JSONObject status() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String detectedWhisper = firstExecutable(whisperBinary, "whisper-cli", "whisper-cli.exe", "whisper", "main.exe");
        String detectedPiper = firstExecutable(piperBinary, "piper", "piper.exe");
        boolean nativeTts = os.contains("win") || os.contains("mac") || !firstExecutable("", "espeak-ng", "espeak").isEmpty();
        String ttsBackend = !detectedPiper.isEmpty() && !piperVoicePath.isEmpty()
            ? "piper"
            : (os.contains("win") ? "windows-sapi-offline" : (os.contains("mac") ? "macos-say-offline" : (nativeTts ? "espeak-offline" : "none")));

        return new JSONObject()
            .put("ok", true)
            .put("offline", true)
            .put("ttsAvailable", nativeTts || !detectedPiper.isEmpty())
            .put("ttsBackend", ttsBackend)
            .put("sttAvailable", !detectedWhisper.isEmpty())
            .put("whisperBinary", detectedWhisper)
            .put("whisperModelPath", whisperModelPath)
            .put("piperBinary", detectedPiper)
            .put("piperVoicePath", piperVoicePath);
    }

    synchronized JSONObject updateConfig(JSONObject patch) throws IOException {
        if (patch != null) {
            if (patch.has("whisperBinary")) whisperBinary = patch.optString("whisperBinary", "").trim();
            if (patch.has("whisperModelPath")) whisperModelPath = patch.optString("whisperModelPath", "").trim();
            if (patch.has("piperBinary")) piperBinary = patch.optString("piperBinary", "").trim();
            if (patch.has("piperVoicePath")) piperVoicePath = patch.optString("piperVoicePath", "").trim();
            save();
        }
        return status();
    }

    JSONObject speak(String rawText, int rate) throws Exception {
        String text = rawText == null ? "" : rawText.replaceAll("[\\r\\n]+", " ").trim();
        if (text.isEmpty()) throw new IllegalArgumentException("text is required");
        if (text.length() > 600) text = text.substring(0, 600);
        int boundedRate = Math.max(-5, Math.min(5, rate));

        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        List<String> cmd = new ArrayList<>();
        String backend;
        if (os.contains("win")) {
            backend = "windows-sapi-offline";
            // Pass text via environment variable to avoid any shell injection
            cmd = List.of("powershell.exe", "-NoProfile", "-NonInteractive", "-Command",
                "Add-Type -AssemblyName System.Speech; $s = New-Object System.Speech.Synthesis.SpeechSynthesizer; "
                + "$s.Rate = " + boundedRate + "; $s.Speak($env:FRAYNIX_TTS_TEXT)");
        } else if (os.contains("mac")) {
            backend = "macos-say-offline";
            cmd = List.of("say", text);
        } else {
            String espeak = firstExecutable("", "espeak-ng", "espeak");
            if (espeak.isEmpty()) throw new IllegalStateException("No offline TTS backend installed (install piper or espeak-ng)");
            backend = "espeak-offline";
            cmd = List.of(espeak, text);
        }

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.environment().put("FRAYNIX_TTS_TEXT", text);
        pb.environment().remove("FRAYNIX_WORKSPACE_TOKEN");
        Process p = pb.start();
        boolean done = p.waitFor(25, TimeUnit.SECONDS);
        if (!done) {
            p.descendants().forEach(ProcessHandle::destroyForcibly);
            p.destroyForcibly();
            throw new IOException("Offline TTS timed out");
        }
        return new JSONObject()
            .put("ok", p.exitValue() == 0)
            .put("backend", backend)
            .put("chars", text.length())
            .put("exitCode", p.exitValue());
    }

    JSONObject transcribe(String rawPath) throws Exception {
        Path audio = policy.resolveScopedPath(rawPath, false);
        if (!Files.isRegularFile(audio)) throw new IOException("Audio file not found: " + audio);
        String whisper = firstExecutable(whisperBinary, "whisper-cli", "whisper-cli.exe", "whisper");
        if (whisper.isEmpty()) {
            throw new IllegalStateException("Local whisper.cpp CLI not found. Install whisper-cli or configure whisperBinary in voice settings.");
        }
        List<String> cmd = new ArrayList<>();
        cmd.add(whisper);
        if (!whisperModelPath.isEmpty()) {
            cmd.add("-m");
            cmd.add(whisperModelPath);
        }
        cmd.add("-f");
        cmd.add(audio.toString());
        cmd.add("--no-timestamps");

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.environment().remove("FRAYNIX_WORKSPACE_TOKEN");
        pb.redirectErrorStream(true);
        Process p = pb.start();
        boolean done = p.waitFor(90, TimeUnit.SECONDS);
        if (!done) {
            p.descendants().forEach(ProcessHandle::destroyForcibly);
            p.destroyForcibly();
            throw new IOException("Local whisper transcription timed out");
        }
        String output = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
        return new JSONObject()
            .put("ok", p.exitValue() == 0)
            .put("backend", "whisper-offline")
            .put("path", audio.toString())
            .put("transcript", output);
    }

    private static String firstExecutable(String configured, String... names) {
        if (configured != null && !configured.isBlank()) {
            Path p = Path.of(configured.trim());
            if (Files.isRegularFile(p)) return p.toAbsolutePath().toString();
        }
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null || pathEnv.isBlank()) return "";
        String sep = System.getProperty("path.separator", ";");
        for (String dir : pathEnv.split(java.util.regex.Pattern.quote(sep))) {
            if (dir.isBlank()) continue;
            for (String n : names) {
                try {
                    Path candidate = Path.of(dir.trim(), n);
                    if (Files.isRegularFile(candidate)) return candidate.toAbsolutePath().toString();
                } catch (Exception ignored) {}
            }
        }
        return "";
    }

    private void loadIfPresent() {
        if (!Files.isRegularFile(configFile)) return;
        try {
            JSONObject obj = new JSONObject(Files.readString(configFile, StandardCharsets.UTF_8));
            whisperBinary = obj.optString("whisperBinary", "");
            whisperModelPath = obj.optString("whisperModelPath", "");
            piperBinary = obj.optString("piperBinary", "");
            piperVoicePath = obj.optString("piperVoicePath", "");
        } catch (Exception ignored) {}
    }

    private void save() throws IOException {
        JSONObject obj = new JSONObject()
            .put("whisperBinary", whisperBinary)
            .put("whisperModelPath", whisperModelPath)
            .put("piperBinary", piperBinary)
            .put("piperVoicePath", piperVoicePath);
        Path tmp = configFile.resolveSibling("voice-config." + UUID.randomUUID() + ".tmp");
        Files.writeString(tmp, obj.toString(2), StandardCharsets.UTF_8);
        Files.move(tmp, configFile, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }
}
