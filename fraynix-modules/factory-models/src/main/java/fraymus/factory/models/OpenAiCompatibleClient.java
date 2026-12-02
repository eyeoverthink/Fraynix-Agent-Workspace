package fraymus.factory.models;

import fraymus.OllamaIntegration;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * Loopback-only OpenAI-compatible local model client supporting llama-server (llama.cpp),
 * LM Studio, vLLM, and LocalAI via /v1/models, /v1/chat/completions (SSE), and /v1/embeddings.
 */
public final class OpenAiCompatibleClient {
    private static final HttpClient CLIENT = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .followRedirects(HttpClient.Redirect.NEVER)
        .build();

    private OpenAiCompatibleClient() {}

    public static boolean isLoopback(String endpoint) {
        if (endpoint == null || endpoint.isBlank()) return false;
        try {
            URI uri = URI.create(endpoint.trim());
            String path = uri.getPath();
            return "http".equals(uri.getScheme())
                && uri.getUserInfo() == null
                && uri.getQuery() == null
                && uri.getFragment() == null
                && (path == null || path.isEmpty() || path.equals("/") || path.equals("/v1"))
                && Set.of("localhost", "127.0.0.1", "[::1]", "::1").contains(uri.getHost().toLowerCase(Locale.ROOT));
        } catch (Exception ignored) {
            return false;
        }
    }

    public static String normalizeBase(String endpoint) {
        if (!isLoopback(endpoint)) {
            throw new IllegalArgumentException("Only loopback HTTP endpoints are supported for local OpenAI-compatible providers");
        }
        String trimmed = endpoint.trim();
        while (trimmed.endsWith("/")) trimmed = trimmed.substring(0, trimmed.length() - 1);
        if (trimmed.endsWith("/v1")) trimmed = trimmed.substring(0, trimmed.length() - 3);
        return trimmed;
    }

    public static List<JSONObject> listModels(String endpoint) throws IOException {
        String base = normalizeBase(endpoint);
        HttpURLConnection conn = (HttpURLConnection) URI.create(base + "/v1/models").toURL().openConnection();
        conn.setInstanceFollowRedirects(false);
        conn.setConnectTimeout(1500);
        conn.setReadTimeout(2500);
        try {
            if (conn.getResponseCode() != 200) throw new IOException("Local OpenAI /v1/models HTTP " + conn.getResponseCode());
            byte[] bytes;
            try (var in = conn.getInputStream()) {
                bytes = in.readNBytes(2_000_001);
            }
            if (bytes.length > 2_000_000) throw new IOException("Local OpenAI /v1/models response exceeded budget");
            JSONObject root = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            JSONArray data = root.optJSONArray("data");
            List<JSONObject> out = new ArrayList<>();
            if (data != null) {
                for (int i = 0; i < data.length(); i++) {
                    JSONObject item = data.optJSONObject(i);
                    if (item == null) continue;
                    String id = item.optString("id", "").trim();
                    if (id.isEmpty()) continue;
                    String lower = id.toLowerCase(Locale.ROOT);
                    if (lower.contains(":cloud") || lower.endsWith("-cloud") || lower.contains("/cloud")) continue;
                    out.add(item);
                }
            }
            return List.copyOf(out);
        } finally {
            conn.disconnect();
        }
    }

    public static AgentChatProtocol.AgentChatReply agentChat(
        String endpoint,
        String model,
        List<AgentChatProtocol.ChatMessage> messages,
        ModelRunSettings settings,
        OllamaIntegration.RequestControl control,
        JSONArray tools,
        Consumer<AgentChatProtocol.AgentStreamDelta> listener
    ) throws IOException {
        String base = normalizeBase(endpoint);
        if (control == null) control = new OllamaIntegration.RequestControl();
        Consumer<AgentChatProtocol.AgentStreamDelta> safeListener = listener == null ? ignored -> {} : listener;

        JSONArray msgArray = new JSONArray();
        for (AgentChatProtocol.ChatMessage msg : messages) msgArray.put(msg.toOpenAiJson());

        JSONObject body = new JSONObject()
            .put("model", model)
            .put("messages", msgArray)
            .put("stream", true)
            .put("temperature", settings.temperature())
            .put("max_tokens", settings.outputTokens());
        if (tools != null && !tools.isEmpty()) {
            body.put("tools", tools);
            body.put("tool_choice", "auto");
        }

        long start = System.nanoTime();
        AtomicLong lastActivity = new AtomicLong(start);
        AtomicLong firstToken = new AtomicLong(-1);
        AtomicLong firstAnswer = new AtomicLong(-1);
        AtomicInteger frames = new AtomicInteger();
        AtomicInteger status = new AtomicInteger();
        AtomicBoolean done = new AtomicBoolean();
        AtomicReference<String> reported = new AtomicReference<>(model);
        Map<String, String> evidence = new ConcurrentHashMap<>();
        StringBuilder content = new StringBuilder();
        StringBuilder thinking = new StringBuilder();
        StringBuilder errorBody = new StringBuilder();

        // Assemble incremental tool_calls deltas by index
        final class ToolAccumulator {
            String id = "";
            String name = "";
            final StringBuilder arguments = new StringBuilder();
        }
        Map<Integer, ToolAccumulator> toolAcc = new TreeMap<>();
        CompletableFuture<HttpResponse<Void>> pending = null;

        try {
            if (control.cancelled()) throw new CancellationException("Cancelled locally; server termination is unconfirmed");
            byte[] requestBytes = body.toString().getBytes(StandardCharsets.UTF_8);
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            evidence.put("requestId", UUID.randomUUID().toString());
            evidence.put("transport", "openai-compatible-http-sse");
            evidence.put("requestSha256", HexFormat.of().formatHex(digest.digest(requestBytes)));
            digest.reset();
            evidence.put("requestedModel", model);
            evidence.put("endpoint", base);

            var subscriber = new Flow.Subscriber<String>() {
                @Override public void onSubscribe(Flow.Subscription sub) { sub.request(Long.MAX_VALUE); }
                @Override public void onError(Throwable problem) {}
                @Override public void onComplete() {}
                @Override public void onNext(String line) {
                    lastActivity.set(System.nanoTime());
                    if (status.get() != 200) {
                        if (errorBody.length() < 8192) {
                            errorBody.append(line, 0, Math.min(line.length(), 8192 - errorBody.length()));
                        }
                        return;
                    }
                    if (line.isBlank() || line.startsWith(":") || done.get()) return;
                    if (line.length() > 4_194_304) throw new IllegalArgumentException("Local OpenAI server returned oversized SSE frame");
                    String payload = line.startsWith("data:") ? line.substring(5).trim() : line.trim();
                    if (payload.isEmpty()) return;
                    digest.update((payload + "\n").getBytes(StandardCharsets.UTF_8));
                    frames.incrementAndGet();
                    if ("[DONE]".equals(payload)) {
                        done.set(true);
                        safeListener.accept(new AgentChatProtocol.AgentStreamDelta(
                            "", "", content.toString(), thinking.toString(),
                            snapshotTools(toolAcc), frames.get(), reported.get(), true));
                        return;
                    }
                    JSONObject frame = new JSONObject(payload);
                    if (frame.has("error")) {
                        Object err = frame.get("error");
                        String msg = err instanceof JSONObject eo ? eo.optString("message", eo.toString()) : String.valueOf(err);
                        throw new IllegalStateException("Local OpenAI server: " + msg);
                    }
                    reported.set(frame.optString("model", reported.get()));
                    JSONObject usage = frame.optJSONObject("usage");
                    if (usage != null) {
                        if (usage.has("prompt_tokens")) evidence.put("prompt_eval_count", String.valueOf(usage.get("prompt_tokens")));
                        if (usage.has("completion_tokens")) evidence.put("eval_count", String.valueOf(usage.get("completion_tokens")));
                    }
                    JSONArray choices = frame.optJSONArray("choices");
                    if (choices == null || choices.isEmpty()) return;
                    JSONObject choice = choices.getJSONObject(0);
                    String finishReason = choice.optString("finish_reason", "");
                    if (!finishReason.isEmpty() && !"null".equals(finishReason)) {
                        evidence.put("done_reason", finishReason);
                    }
                    JSONObject delta = choice.optJSONObject("delta");
                    if (delta == null) return;
                    String contentDelta = delta.isNull("content") ? "" : delta.optString("content", "");
                    String thinkingDelta = !delta.isNull("reasoning_content") ? delta.optString("reasoning_content", "")
                        : (!delta.isNull("reasoning") ? delta.optString("reasoning", "") : "");
                    JSONArray deltaTools = delta.optJSONArray("tool_calls");
                    if (deltaTools != null) {
                        synchronized (toolAcc) {
                            for (int i = 0; i < deltaTools.length(); i++) {
                                JSONObject dt = deltaTools.optJSONObject(i);
                                if (dt == null) continue;
                                int idx = dt.optInt("index", i);
                                ToolAccumulator acc = toolAcc.computeIfAbsent(idx, k -> new ToolAccumulator());
                                String id = dt.optString("id", "");
                                if (!id.isEmpty()) acc.id = id;
                                JSONObject fn = dt.optJSONObject("function");
                                if (fn != null) {
                                    String namePart = fn.optString("name", "");
                                    if (!namePart.isEmpty()) acc.name += namePart;
                                    String argPart = fn.optString("arguments", "");
                                    if (!argPart.isEmpty()) acc.arguments.append(argPart);
                                }
                            }
                        }
                    }
                    long elapsed = (System.nanoTime() - start) / 1_000_000;
                    if (!contentDelta.isEmpty() || !thinkingDelta.isEmpty()) firstToken.compareAndSet(-1, elapsed);
                    if (!contentDelta.isEmpty()) firstAnswer.compareAndSet(-1, elapsed);
                    content.append(contentDelta);
                    thinking.append(thinkingDelta);
                    safeListener.accept(new AgentChatProtocol.AgentStreamDelta(
                        contentDelta, thinkingDelta, content.toString(), thinking.toString(),
                        snapshotTools(toolAcc), frames.get(), reported.get(), false));
                }

                private List<AgentChatProtocol.ToolCall> snapshotTools(Map<Integer, ToolAccumulator> map) {
                    synchronized (map) {
                        if (map.isEmpty()) return List.of();
                        List<AgentChatProtocol.ToolCall> list = new ArrayList<>(map.size());
                        for (var entry : map.entrySet()) {
                            ToolAccumulator acc = entry.getValue();
                            if (acc.name.isBlank()) continue;
                            String callId = acc.id.isBlank() ? ("call_" + entry.getKey()) : acc.id;
                            list.add(new AgentChatProtocol.ToolCall(
                                callId,
                                acc.name.replace('_', '.'),
                                AgentChatProtocol.parseArguments(acc.arguments.toString())
                            ));
                        }
                        return list;
                    }
                }
            };

            HttpRequest httpRequest = HttpRequest.newBuilder(URI.create(base + "/v1/chat/completions"))
                .header("Content-Type", "application/json")
                .header("Accept", "text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofByteArray(requestBytes))
                .build();

            pending = CLIENT.sendAsync(httpRequest, info -> {
                status.set(info.statusCode());
                lastActivity.set(System.nanoTime());
                return HttpResponse.BodySubscribers.fromLineSubscriber(subscriber);
            });
            control.bindExternal(pending);

            while (true) {
                if (control.cancelled()) throw new CancellationException("Cancelled locally; server termination is unconfirmed");
                try {
                    pending.get(100, TimeUnit.MILLISECONDS);
                    break;
                } catch (TimeoutException waiting) {
                    if (System.nanoTime() - lastActivity.get() > settings.idleSeconds() * 1_000_000_000L) {
                        throw new java.net.SocketTimeoutException("No local OpenAI response frame for " + settings.idleSeconds() + " seconds");
                    }
                }
            }

            if (control.cancelled()) throw new CancellationException("Cancelled locally; server termination is unconfirmed");
            if (status.get() != 200) throw new IOException("Local OpenAI HTTP " + status.get() + ": " + errorBody);

            List<AgentChatProtocol.ToolCall> finalTools = new ArrayList<>();
            synchronized (toolAcc) {
                for (var entry : toolAcc.entrySet()) {
                    ToolAccumulator acc = entry.getValue();
                    if (acc.name.isBlank()) continue;
                    String callId = acc.id.isBlank() ? ("call_" + entry.getKey()) : acc.id;
                    finalTools.add(new AgentChatProtocol.ToolCall(
                        callId,
                        acc.name.replace('_', '.'),
                        AgentChatProtocol.parseArguments(acc.arguments.toString())
                    ));
                }
            }
            if (!done.get() && !evidence.containsKey("done_reason")) {
                throw new IOException("Local OpenAI stream ended without completion marker");
            }
            evidence.put("httpStatus", String.valueOf(status.get()));
            evidence.put("responseSha256", HexFormat.of().formatHex(digest.digest()));
            evidence.put("reportedModel", reported.get());
            evidence.put("done", "true");
            evidence.put("frames", String.valueOf(frames.get()));
            evidence.put("firstTokenMillis", String.valueOf(firstToken.get()));
            evidence.put("firstAnswerMillis", String.valueOf(firstAnswer.get()));
            evidence.put("elapsedMillis", String.valueOf((System.nanoTime() - start) / 1_000_000));
            return new AgentChatProtocol.AgentChatReply(content.toString(), thinking.toString(), finalTools, evidence);
        } catch (CancellationException cancelled) {
            throw cancelled;
        } catch (Exception failure) {
            if (control.cancelled()) throw new CancellationException("Cancelled locally; server termination is unconfirmed");
            Throwable cause = failure;
            while (cause.getCause() != null) cause = cause.getCause();
            if (cause instanceof IOException io) throw io;
            throw new IOException("Local OpenAI request failed: " + cause.getMessage(), cause);
        } finally {
            if (pending != null && !pending.isDone()) pending.cancel(true);
            control.clearExternal();
        }
    }

    public static AgentChatProtocol.EmbeddingResult embed(
        String endpoint,
        String model,
        List<String> inputs,
        OllamaIntegration.RequestControl control
    ) throws IOException {
        String base = normalizeBase(endpoint);
        if (inputs == null || inputs.isEmpty()) throw new IllegalArgumentException("At least one embedding input is required");
        if (control != null && control.cancelled()) throw new CancellationException("Cancelled locally");
        long start = System.nanoTime();
        JSONObject body = new JSONObject()
            .put("model", model)
            .put("input", new JSONArray(inputs));
        byte[] reqBytes = body.toString().getBytes(StandardCharsets.UTF_8);
        HttpURLConnection conn = (HttpURLConnection) URI.create(base + "/v1/embeddings").toURL().openConnection();
        conn.setInstanceFollowRedirects(false);
        conn.setConnectTimeout(5000);
        conn.setReadTimeout(60_000);
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json");
        try {
            try (var out = conn.getOutputStream()) { out.write(reqBytes); }
            int code = conn.getResponseCode();
            byte[] respBytes;
            try (var in = code == 200 ? conn.getInputStream() : conn.getErrorStream()) {
                respBytes = in == null ? new byte[0] : in.readNBytes(16_000_000);
            }
            if (code != 200) throw new IOException("Local OpenAI embeddings HTTP " + code + ": " + new String(respBytes, StandardCharsets.UTF_8));
            JSONObject root = new JSONObject(new String(respBytes, StandardCharsets.UTF_8));
            JSONArray data = root.getJSONArray("data");
            List<double[]> vectors = new ArrayList<>(data.length());
            for (int i = 0; i < data.length(); i++) {
                JSONArray emb = data.getJSONObject(i).getJSONArray("embedding");
                double[] vec = new double[emb.length()];
                for (int j = 0; j < emb.length(); j++) vec[j] = emb.getDouble(j);
                vectors.add(vec);
            }
            Map<String, String> ev = new LinkedHashMap<>();
            ev.put("transport", "openai-compatible-http");
            ev.put("endpoint", base);
            ev.put("elapsedMillis", String.valueOf((System.nanoTime() - start) / 1_000_000));
            return new AgentChatProtocol.EmbeddingResult(model, base, vectors, ev);
        } finally {
            conn.disconnect();
        }
    }
}
