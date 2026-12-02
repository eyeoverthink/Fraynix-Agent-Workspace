package fraymus.factory.models;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Shared multi-turn chat, parallel tool-call, streaming, and embedding protocol
 * for local private model backends (Ollama and loopback OpenAI-compatible servers).
 */
public final class AgentChatProtocol {
    private AgentChatProtocol() {}

    public record ToolCall(String id, String name, JSONObject arguments) {
        public ToolCall {
            id = id == null ? "" : id;
            name = name == null ? "" : name;
            arguments = arguments == null ? new JSONObject() : new JSONObject(arguments.toString());
        }

        public JSONObject toJson() {
            return new JSONObject()
                .put("id", id)
                .put("name", name)
                .put("args", new JSONObject(arguments.toString()));
        }

        public static ToolCall fromJson(JSONObject raw) {
            String id = raw.optString("id", "");
            String name = raw.optString("name", raw.optString("tool", ""));
            Object argsObj = raw.has("args") ? raw.get("args") : raw.opt("arguments");
            JSONObject args = parseArguments(argsObj);
            return new ToolCall(id, name, args);
        }
    }

    public record ChatMessage(String role, String content, List<ToolCall> toolCalls, String toolCallId, String toolName, List<String> images) {
        public ChatMessage(String role, String content, List<ToolCall> toolCalls, String toolCallId, String toolName) {
            this(role, content, toolCalls, toolCallId, toolName, List.of());
        }

        public ChatMessage {
            role = role == null ? "user" : role.toLowerCase(Locale.ROOT).trim();
            content = content == null ? "" : content;
            toolCalls = toolCalls == null ? List.of() : List.copyOf(toolCalls);
            toolCallId = toolCallId == null ? "" : toolCallId;
            toolName = toolName == null ? "" : toolName;
            images = images == null ? List.of() : List.copyOf(images);
        }

        public static ChatMessage system(String content) {
            return new ChatMessage("system", content, List.of(), "", "", List.of());
        }

        public static ChatMessage user(String content) {
            return new ChatMessage("user", content, List.of(), "", "", List.of());
        }

        public static ChatMessage userWithImages(String content, List<String> base64Images) {
            return new ChatMessage("user", content, List.of(), "", "", base64Images);
        }

        public static ChatMessage assistant(String content, List<ToolCall> toolCalls) {
            return new ChatMessage("assistant", content, toolCalls, "", "", List.of());
        }

        public static ChatMessage tool(String toolCallId, String toolName, String content) {
            return new ChatMessage("tool", content, List.of(), toolCallId, toolName, List.of());
        }

        public JSONObject toOllamaJson() {
            JSONObject obj = new JSONObject().put("role", role).put("content", content);
            if (!images.isEmpty()) {
                obj.put("images", new JSONArray(images));
            }
            if ("assistant".equals(role) && !toolCalls.isEmpty()) {
                JSONArray calls = new JSONArray();
                for (ToolCall tc : toolCalls) {
                    JSONObject fn = new JSONObject()
                        .put("name", tc.name().replace('.', '_'))
                        .put("arguments", new JSONObject(tc.arguments().toString()));
                    JSONObject entry = new JSONObject().put("function", fn);
                    if (!tc.id().isBlank()) entry.put("id", tc.id());
                    calls.put(entry);
                }
                obj.put("tool_calls", calls);
            }
            if ("tool".equals(role)) {
                if (!toolName.isBlank()) obj.put("tool_name", toolName.replace('.', '_'));
                if (!toolCallId.isBlank()) obj.put("tool_call_id", toolCallId);
            }
            return obj;
        }

        public JSONObject toOpenAiJson() {
            JSONObject obj = new JSONObject().put("role", role);
            if ("assistant".equals(role) && !toolCalls.isEmpty()) {
                obj.put("content", content.isEmpty() ? JSONObject.NULL : content);
                JSONArray calls = new JSONArray();
                for (int i = 0; i < toolCalls.size(); i++) {
                    ToolCall tc = toolCalls.get(i);
                    String callId = tc.id().isBlank() ? ("call_" + i) : tc.id();
                    JSONObject fn = new JSONObject()
                        .put("name", tc.name().replace('.', '_'))
                        .put("arguments", tc.arguments().toString());
                    calls.put(new JSONObject().put("id", callId).put("type", "function").put("function", fn));
                }
                obj.put("tool_calls", calls);
            } else if (!images.isEmpty()) {
                JSONArray parts = new JSONArray();
                if (!content.isEmpty()) parts.put(new JSONObject().put("type", "text").put("text", content));
                for (String img : images) {
                    String dataUrl = img.startsWith("data:") ? img : ("data:image/png;base64," + img);
                    parts.put(new JSONObject().put("type", "image_url").put("image_url", new JSONObject().put("url", dataUrl)));
                }
                obj.put("content", parts);
            } else {
                obj.put("content", content);
            }
            if ("tool".equals(role)) {
                obj.put("tool_call_id", toolCallId.isBlank() ? "call_0" : toolCallId);
                if (!toolName.isBlank()) obj.put("name", toolName.replace('.', '_'));
            }
            return obj;
        }

        public static ChatMessage fromJson(JSONObject raw) {
            String role = raw.optString("role", "user");
            String content = raw.isNull("content") ? "" : raw.optString("content", "");
            List<ToolCall> calls = new ArrayList<>();
            JSONArray rawCalls = raw.optJSONArray("tool_calls");
            if (rawCalls == null) rawCalls = raw.optJSONArray("toolCalls");
            if (rawCalls != null) {
                for (int i = 0; i < rawCalls.length(); i++) {
                    JSONObject item = rawCalls.optJSONObject(i);
                    if (item == null) continue;
                    if (item.has("function")) {
                        JSONObject fn = item.getJSONObject("function");
                        calls.add(new ToolCall(
                            item.optString("id", "call_" + i),
                            fn.optString("name", "").replace('_', '.'),
                            parseArguments(fn.opt("arguments"))
                        ));
                    } else {
                        calls.add(ToolCall.fromJson(item));
                    }
                }
            }
            List<String> imgs = new ArrayList<>();
            JSONArray rawImgs = raw.optJSONArray("images");
            if (rawImgs != null) {
                for (int i = 0; i < rawImgs.length(); i++) {
                    String s = rawImgs.optString(i, "").trim();
                    if (!s.isEmpty()) imgs.add(s);
                }
            }
            String callId = raw.optString("tool_call_id", raw.optString("toolCallId", ""));
            String name = raw.optString("tool_name", raw.optString("toolName", raw.optString("name", "")));
            return new ChatMessage(role, content, calls, callId, name, imgs);
        }
    }

    public record AgentStreamDelta(
        String contentDelta,
        String thinkingDelta,
        String content,
        String thinking,
        List<ToolCall> toolCalls,
        int frames,
        String reportedModel,
        boolean done
    ) {
        public AgentStreamDelta {
            contentDelta = contentDelta == null ? "" : contentDelta;
            thinkingDelta = thinkingDelta == null ? "" : thinkingDelta;
            content = content == null ? "" : content;
            thinking = thinking == null ? "" : thinking;
            toolCalls = toolCalls == null ? List.of() : List.copyOf(toolCalls);
            reportedModel = reportedModel == null ? "" : reportedModel;
        }
    }

    public record AgentChatReply(
        String content,
        String thinking,
        List<ToolCall> toolCalls,
        Map<String, String> evidence
    ) {
        public AgentChatReply {
            content = content == null ? "" : content;
            thinking = thinking == null ? "" : thinking;
            toolCalls = toolCalls == null ? List.of() : List.copyOf(toolCalls);
            evidence = evidence == null ? Map.of() : Map.copyOf(evidence);
        }

        public JSONObject toJson() {
            JSONArray calls = new JSONArray();
            for (ToolCall tc : toolCalls) calls.put(tc.toJson());
            return new JSONObject()
                .put("content", content)
                .put("thinking", thinking)
                .put("toolCalls", calls)
                .put("evidence", new JSONObject(evidence));
        }
    }

    public record EmbeddingResult(
        String model,
        String endpoint,
        List<double[]> vectors,
        Map<String, String> evidence
    ) {
        public EmbeddingResult {
            vectors = vectors == null ? List.of() : List.copyOf(vectors);
            evidence = evidence == null ? Map.of() : Map.copyOf(evidence);
        }

        public JSONObject toJson() {
            JSONArray out = new JSONArray();
            for (double[] vec : vectors) {
                JSONArray row = new JSONArray();
                for (double v : vec) row.put(v);
                out.put(row);
            }
            return new JSONObject()
                .put("model", model)
                .put("endpoint", endpoint)
                .put("dimensions", vectors.isEmpty() ? 0 : vectors.get(0).length)
                .put("embeddings", out)
                .put("evidence", new JSONObject(evidence));
        }
    }

    public static JSONObject parseArguments(Object raw) {
        if (raw == null || raw == JSONObject.NULL) return new JSONObject();
        if (raw instanceof JSONObject obj) return new JSONObject(obj.toString());
        String str = String.valueOf(raw).trim();
        if (str.isEmpty()) return new JSONObject();
        try {
            return new JSONObject(str);
        } catch (Exception ignored) {
            return new JSONObject().put("_raw", str);
        }
    }
}
