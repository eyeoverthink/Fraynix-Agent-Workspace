package fraymus.workspace;

import org.json.JSONObject;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Event-driven Java <-> Electron surface bridge for Phase 6.
 * Dispatches browser, creation canvas, and visual capture requests over EventStreamBus SSE
 * and awaits the Electron desktop response via POST /api/v2/bridge/respond.
 */
final class DesktopBridgeV2 implements AutoCloseable {
    @FunctionalInterface
    interface VisionDescriber {
        JSONObject describe(String pngBase64, String prompt) throws Exception;
    }

    private final EventStreamBus eventBus;
    private final VisionDescriber visionDescriber;
    private final Map<String, CompletableFuture<JSONObject>> pending = new ConcurrentHashMap<>();
    private volatile String lastCapturedPngBase64 = "";
    private volatile String lastCapturedSha256 = "";

    DesktopBridgeV2(EventStreamBus eventBus, VisionDescriber visionDescriber) {
        this.eventBus = eventBus;
        this.visionDescriber = visionDescriber;
    }

    void registerTools(ToolRegistryV2 registry) {
        registry.register(new ToolRegistryV2.ToolSpec(
            "browser.v2.navigate",
            "browser",
            "Navigate the embedded Fraynix Chromium browser to an http/https URL (governed by offline NetworkPolicy).",
            AgencyPermissionPolicy.RiskTier.WORKSPACE_WRITE,
            new JSONObject("{\"type\":\"object\",\"properties\":{\"url\":{\"type\":\"string\"}},\"required\":[\"url\"],\"additionalProperties\":false}"),
            args -> invokeDesktop("browser.navigate", args)
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "browser.v2.observe",
            "browser",
            "Read bounded page text, URL, title, and interactive controls from the embedded browser.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("{\"type\":\"object\",\"properties\":{},\"additionalProperties\":false}"),
            args -> invokeDesktop("browser.observe", args)
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "browser.v2.click",
            "browser",
            "Click an observed interactive control ref in the embedded browser.",
            AgencyPermissionPolicy.RiskTier.WORKSPACE_WRITE,
            new JSONObject("{\"type\":\"object\",\"properties\":{\"observation\":{\"type\":\"string\"},\"ref\":{\"type\":\"string\"}},\"required\":[\"observation\",\"ref\"],\"additionalProperties\":false}"),
            args -> invokeDesktop("browser.click", args)
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "browser.v2.type",
            "browser",
            "Type text into an observed non-password input ref in the embedded browser.",
            AgencyPermissionPolicy.RiskTier.WORKSPACE_WRITE,
            new JSONObject("{\"type\":\"object\",\"properties\":{\"observation\":{\"type\":\"string\"},\"ref\":{\"type\":\"string\"},\"text\":{\"type\":\"string\"}},\"required\":[\"observation\",\"ref\",\"text\"],\"additionalProperties\":false}"),
            args -> invokeDesktop("browser.type", args)
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "canvas.v2.write",
            "canvas",
            "Create or revise a runnable HTML/CSS/JS web artifact on the live Creation Canvas (requires index.html).",
            AgencyPermissionPolicy.RiskTier.WORKSPACE_WRITE,
            new JSONObject("""
                {"type":"object","properties":{"title":{"type":"string"},"files":{"type":"object"},"id":{"type":"string"},"expectedVersion":{"type":"integer"}},"required":["title","files"],"additionalProperties":false}
                """),
            args -> invokeDesktop("canvas.write", args)
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "canvas.v2.observe",
            "canvas",
            "Inspect the currently open runnable artifact in the Creation Canvas live preview.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("{\"type\":\"object\",\"properties\":{},\"additionalProperties\":false}"),
            args -> invokeDesktop("canvas.observe", args)
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "canvas.v2.test",
            "canvas",
            "Run real Chromium DOM assertions (click, fill, expectText, expectValue, expectCount) against the live Creation Canvas.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("{\"type\":\"object\",\"properties\":{\"steps\":{\"type\":\"array\",\"items\":{\"type\":\"object\"}}},\"required\":[\"steps\"],\"additionalProperties\":false}"),
            args -> invokeDesktop("canvas.test", args)
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "vision.v2.capture",
            "vision",
            "Capture a live screenshot of the Fraynix app surface and optionally describe it with an installed local vision model.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("{\"type\":\"object\",\"properties\":{\"describe\":{\"type\":\"boolean\"},\"prompt\":{\"type\":\"string\"}},\"additionalProperties\":false}"),
            this::captureAndDescribe
        ));

        registry.register(new ToolRegistryV2.ToolSpec(
            "vision.v2.diff",
            "vision",
            "Capture a fresh screenshot and compute exact pixel-level before/after visual diff against the previous capture.",
            AgencyPermissionPolicy.RiskTier.READ_ONLY,
            new JSONObject("{\"type\":\"object\",\"properties\":{\"describe\":{\"type\":\"boolean\"},\"prompt\":{\"type\":\"string\"}},\"additionalProperties\":false}"),
            this::captureAndDiff
        ));
    }

    private JSONObject captureAndDescribe(JSONObject args) throws Exception {
        JSONObject snap = invokeDesktop("vision.capture", new JSONObject());
        String png = snap.optString("png", "");
        String sha = snap.optString("imageSha256", "");
        if (!png.isEmpty()) {
            lastCapturedPngBase64 = png;
            lastCapturedSha256 = sha;
        }
        JSONObject out = new JSONObject()
            .put("title", snap.optString("title", ""))
            .put("width", snap.optInt("width", 0))
            .put("height", snap.optInt("height", 0))
            .put("imageSha256", sha)
            .put("bytes", png.length());
        if (args.optBoolean("describe", true) && !png.isEmpty() && visionDescriber != null) {
            try {
                out.put("vision", visionDescriber.describe(png, args.optString("prompt", "")));
            } catch (Exception err) {
                out.put("visionNote", String.valueOf(err.getMessage()));
            }
        }
        return out;
    }

    private JSONObject captureAndDiff(JSONObject args) throws Exception {
        String prevPng = lastCapturedPngBase64;
        String prevSha = lastCapturedSha256;
        JSONObject fresh = captureAndDescribe(args);
        if (prevPng.isEmpty() || lastCapturedPngBase64.isEmpty()) {
            return fresh.put("hasBaseline", false).put("note", "Captured initial baseline; call vision.v2.diff again after an action to measure visual change.");
        }
        JSONObject diff = computePixelDiff(
            java.util.Base64.getDecoder().decode(prevPng),
            java.util.Base64.getDecoder().decode(lastCapturedPngBase64));
        return fresh.put("hasBaseline", true).put("baselineSha256", prevSha).put("visualDiff", diff);
    }

    /** Phase 14: Pure-Java pixel-level before/after PNG comparator. */
    static JSONObject computePixelDiff(byte[] beforePng, byte[] afterPng) throws IOException {
        var imgA = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(beforePng));
        var imgB = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(afterPng));
        if (imgA == null || imgB == null) throw new IOException("Unable to decode PNG images for visual diff");
        int wA = imgA.getWidth(), hA = imgA.getHeight();
        int wB = imgB.getWidth(), hB = imgB.getHeight();
        boolean sameDim = (wA == wB && hA == hB);
        int w = Math.min(wA, wB), h = Math.min(hA, hB);
        long total = (long) w * h;
        long changed = 0;
        double sumSq = 0.0;
        int minX = w, minY = h, maxX = -1, maxY = -1;
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int a = imgA.getRGB(x, y);
                int b = imgB.getRGB(x, y);
                if (a != b) {
                    int dr = ((a >> 16) & 255) - ((b >> 16) & 255);
                    int dg = ((a >> 8) & 255) - ((b >> 8) & 255);
                    int db = (a & 255) - (b & 255);
                    double distSq = (dr * dr + dg * dg + db * db) / 3.0;
                    sumSq += distSq;
                    if (Math.abs(dr) + Math.abs(dg) + Math.abs(db) > 12) {
                        changed++;
                        if (x < minX) minX = x;
                        if (y < minY) minY = y;
                        if (x > maxX) maxX = x;
                        if (y > maxY) maxY = y;
                    }
                }
            }
        }
        double pct = total == 0 ? 0.0 : (changed * 100.0) / total;
        double rms = total == 0 ? 0.0 : Math.sqrt(sumSq / total);
        JSONObject out = new JSONObject()
            .put("sameDimensions", sameDim)
            .put("width", w).put("height", h)
            .put("totalPixels", total)
            .put("changedPixels", changed)
            .put("changedPercent", Math.round(pct * 100.0) / 100.0)
            .put("rmsDelta", Math.round(rms * 100.0) / 100.0)
            .put("changed", changed > 0 || !sameDim);
        if (maxX >= minX && maxY >= minY) {
            out.put("changedBox", new JSONObject().put("x", minX).put("y", minY).put("w", maxX - minX + 1).put("h", maxY - minY + 1));
        }
        return out;
    }

    JSONObject invokeDesktop(String tool, JSONObject args) throws Exception {
        if (eventBus == null || eventBus.subscriberCount() == 0) {
            throw new IllegalStateException("Electron desktop bridge is not connected; open the desktop app to use " + tool);
        }
        String reqId = "br-" + UUID.randomUUID().toString().substring(0, 10);
        CompletableFuture<JSONObject> future = new CompletableFuture<>();
        pending.put(reqId, future);
        try {
            eventBus.publish("desktop.v2.request", new JSONObject()
                .put("requestId", reqId)
                .put("tool", tool)
                .put("args", args == null ? new JSONObject() : args));
            JSONObject resp = future.get(45, TimeUnit.SECONDS);
            if (!resp.optBoolean("ok", false)) {
                throw new IOException(resp.optString("error", "Desktop surface execution failed for " + tool));
            }
            return resp.optJSONObject("result") == null ? new JSONObject() : resp.getJSONObject("result");
        } finally {
            pending.remove(reqId);
        }
    }

    JSONObject respond(JSONObject payload) {
        String reqId = payload.getString("requestId");
        CompletableFuture<JSONObject> future = pending.remove(reqId);
        if (future != null) future.complete(payload);
        return new JSONObject().put("acknowledged", future != null).put("requestId", reqId);
    }

    @Override
    public void close() {
        for (var entry : pending.entrySet()) {
            entry.getValue().completeExceptionally(new IOException("Desktop bridge shut down"));
        }
        pending.clear();
    }
}
