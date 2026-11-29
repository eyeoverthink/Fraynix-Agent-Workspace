package fraymus.workspace;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.UUID;

/** Portable width-only proposal rebuilt from the original scene by both projects. */
final class HumanScaleRevision {
    private static final String FORMAT = "fraynix.human-scale-revision-v1";
    private static final String LEFT = "human-study-left";
    private static final String RIGHT = "human-study-right";
    private static final String HEADER = "human-study-header";
    private static final double EPS = 1e-6;

    record Review(JSONObject proposal, JSONObject before, JSONObject after, JSONObject candidate) {
        JSONObject summary() {
            return new JSONObject().put("proposal", proposal).put("before", before).put("after", after);
        }
    }

    private HumanScaleRevision() {}

    static String approvalBlock(JSONObject measurement) {
        for (Object blocker : measurement.getJSONArray("nativeBlockers")) {
            if (SpatialHumanScale.WORKTOP.equals(blocker)) return "Worktop still blocks the tested path.";
        }
        return "";
    }

    static Review replay(JSONObject parent, JSONObject handoff, double width, Path nativeDir) throws Exception {
        String text = revisedSource(parent, width);
        String sourceHash = MeasurementStore.hash(text);
        String id = candidateId(handoff.getString("sha256"),sourceHash);
        var candidate = SpatialScene.parse(text, id);
        var measured = HumanScaleHandoff.portable(SpatialHumanScale.measure(candidate, nativeDir));
        var proposal = HumanScaleHandoff.seal(new JSONObject().put("format", FORMAT)
                .put("handoffSha256", handoff.getString("sha256")).put("sourceSha256", handoff.getString("sourceSha256"))
                .put("sourceSceneId", handoff.getString("sourceSceneId")).put("recipientSceneId", HumanScaleHandoff.sceneId(handoff))
                .put("widthM", width).put("revisedSourceSha256", sourceHash).put("measured", measured));
        return new Review(proposal, handoff.getJSONObject("expected"), measured, candidate);
    }

    static JSONObject parse(String text) {
        if (text.getBytes(StandardCharsets.UTF_8).length > 16_384)
            throw new IllegalArgumentException("Choose a doorway proposal up to 16 KiB.");
        var value = new JSONObject(text);
        check(value);
        return value;
    }

    static void check(JSONObject value) {
        SpatialScene.keys(value, "format", "handoffSha256", "sourceSha256", "sourceSceneId", "recipientSceneId",
                "widthM", "revisedSourceSha256", "measured", "sha256");
        if (!FORMAT.equals(value.getString("format"))) throw new IllegalArgumentException("Choose a version 1 doorway proposal.");
        for (String key : new String[]{"handoffSha256", "sourceSha256", "revisedSourceSha256", "sha256"}) {
            if (!value.getString(key).matches("[0-9a-f]{64}"))
                throw new IllegalArgumentException("The doorway proposal checksum is invalid.");
        }
        for (String key : new String[]{"sourceSceneId", "recipientSceneId"}) {
            String id = value.getString(key);
            if (!UUID.fromString(id).toString().equals(id)) throw new IllegalArgumentException("The doorway proposal identity is invalid.");
        }
        HumanScaleHandoff.finite(value.get("widthM"));
        width(value);
        HumanScaleHandoff.shape(value.getJSONObject("measured"));
        if (!HumanScaleHandoff.checksumMatches(value)) throw new IllegalArgumentException("The doorway proposal checksum differs.");
    }

    static double width(JSONObject value) {
        return SpatialScene.number(value, "widthM", .60, 2.60);
    }

    static void bind(JSONObject handoff, JSONObject proposal) {
        if (!handoff.getString("sha256").equals(proposal.getString("handoffSha256")) ||
                !handoff.getString("sourceSha256").equals(proposal.getString("sourceSha256")) ||
                !handoff.getString("sourceSceneId").equals(proposal.getString("sourceSceneId")) ||
                !HumanScaleHandoff.sceneId(handoff).equals(proposal.getString("recipientSceneId")))
            throw new IllegalArgumentException("This doorway proposal belongs to another handoff or scene.");
    }

    static void compare(Review replay, JSONObject proposal) {
        if (!replay.proposal().getString("sha256").equals(proposal.getString("sha256")))
            throw new IllegalArgumentException("Fresh native replay differs from the proposed revision.");
    }

    static String candidateId(String handoffSha256, String sourceSha256) {
        return UUID.nameUUIDFromBytes((FORMAT + ":" + handoffSha256 + ":" + sourceSha256)
                .getBytes(StandardCharsets.UTF_8)).toString();
    }

    static String revisedSource(JSONObject parent, double width) {
        var source = new JSONObject(parent.getString("sourceText"));
        if (!"m".equals(source.getString("units")) || source.has("translationAnimation"))
            throw new IllegalArgumentException("Doorway revisions require a static scene authored in metres.");
        var left = object(source, LEFT);
        var right = object(source, RIGHT);
        var header = object(source, HEADER);
        for (var body : new JSONObject[]{left, right, header}) {
            if (body.has("visualMesh"))
                throw new IllegalArgumentException("Doorway revisions require plain box jambs and header.");
        }
        double original = x(right, "position") - x(right, "size")/2 - x(left, "position") - x(left, "size")/2;
        double delta = width - original;
        if (Math.abs(delta) < EPS) throw new IllegalArgumentException("Choose a different doorway width.");
        left.getJSONArray("position").put(0, x(left, "position") - delta/2);
        right.getJSONArray("position").put(0, x(right, "position") + delta/2);
        header.getJSONArray("size").put(0, x(header, "size") + delta);
        source.put("title", "Doorway revision · " + java.math.BigDecimal.valueOf(width).stripTrailingZeros().toPlainString() + " m");
        return source.toString();
    }

    private static JSONObject object(JSONObject scene, String id) {
        for (Object raw : scene.getJSONArray("objects")) {
            var body = (JSONObject) raw;
            if (id.equals(body.getString("sourceId"))) return body;
        }
        throw new IllegalArgumentException("The original doorway geometry is missing.");
    }

    private static double x(JSONObject body, String field) {
        return body.getJSONArray(field).getDouble(0);
    }
}
