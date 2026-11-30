package fraymus.workspace;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.UUID;

/** Portable doorway and worktop proposal rebuilt from the original scene by both projects. */
final class HumanScaleRevision {
    private static final String WIDTH_FORMAT = "fraynix.human-scale-revision-v1";
    private static final String WORKTOP_FORMAT = "fraynix.human-scale-revision-v2";
    private static final String LEFT = "human-study-left";
    private static final String RIGHT = "human-study-right";
    private static final String HEADER = "human-study-header";
    private static final double EPS = 1e-6;

    record Edit(double width, Double worktopX) {
        String format() { return worktopX == null ? WIDTH_FORMAT : WORKTOP_FORMAT; }
    }

    record Review(JSONObject proposal, JSONObject before, JSONObject after, JSONObject candidate, JSONObject worktop) {
        JSONObject details(JSONObject row) {
            if (worktop != null) row.put("worktop", worktop);
            return row;
        }

        JSONObject summary() {
            return details(new JSONObject().put("proposal", proposal).put("before", before).put("after", after));
        }
    }

    private HumanScaleRevision() {}

    static String approvalBlock(Review review) {
        for (Object blocker : review.after().getJSONArray("nativeBlockers")) {
            if (SpatialHumanScale.WORKTOP.equals(blocker)) return "Worktop still blocks the tested path.";
        }
        if (review.worktop() != null && "blocked".equals(review.after().getString("status")))
            return "The revised passage is still blocked.";
        return "";
    }

    static Review replay(JSONObject parent, JSONObject handoff, Edit edit, Path nativeDir) throws Exception {
        String text = revisedSource(parent, edit);
        String sourceHash = MeasurementStore.hash(text);
        String id = candidateId(edit, handoff.getString("sha256"), sourceHash);
        var candidate = SpatialScene.parse(text, id);
        var measured = HumanScaleHandoff.portable(SpatialHumanScale.measure(candidate, nativeDir, edit.worktopX() != null));
        var proposal = new JSONObject().put("format", edit.format())
                .put("handoffSha256", handoff.getString("sha256")).put("sourceSha256", handoff.getString("sourceSha256"))
                .put("sourceSceneId", handoff.getString("sourceSceneId")).put("recipientSceneId", HumanScaleHandoff.sceneId(handoff))
                .put("widthM", edit.width()).put("revisedSourceSha256", sourceHash).put("measured", measured);
        JSONObject worktop = null;
        if (edit.worktopX() != null) {
            proposal.put("worktopXM", edit.worktopX());
            worktop = new JSONObject().put("fromXM", HumanScaleWorktop.x(parent)).put("toXM", edit.worktopX());
        }
        return new Review(HumanScaleHandoff.seal(proposal), handoff.getJSONObject("expected"), measured, candidate, worktop);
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
                "widthM", "worktopXM", "revisedSourceSha256", "measured", "sha256");
        if (!edit(value).format().equals(value.getString("format")))
            throw new IllegalArgumentException("Doorway proposal format differs from its declared edit scope.");
        for (String key : new String[]{"handoffSha256", "sourceSha256", "revisedSourceSha256", "sha256"}) {
            if (!value.getString(key).matches("[0-9a-f]{64}"))
                throw new IllegalArgumentException("The doorway proposal checksum is invalid.");
        }
        for (String key : new String[]{"sourceSceneId", "recipientSceneId"}) {
            String id = value.getString(key);
            if (!UUID.fromString(id).toString().equals(id)) throw new IllegalArgumentException("The doorway proposal identity is invalid.");
        }
        HumanScaleHandoff.shape(value.getJSONObject("measured"));
        if (!HumanScaleHandoff.checksumMatches(value)) throw new IllegalArgumentException("The doorway proposal checksum differs.");
    }

    static Edit edit(JSONObject value) {
        double width = SpatialScene.number(value, "widthM", .60, 2.60);
        Double worktopX = value.has("worktopXM") ? SpatialScene.number(value, "worktopXM", -20, 20) : null;
        return new Edit(width, worktopX);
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

    static String candidateId(Edit edit, String handoffSha256, String sourceSha256) {
        return UUID.nameUUIDFromBytes((edit.format() + ":" + handoffSha256 + ":" + sourceSha256)
                .getBytes(StandardCharsets.UTF_8)).toString();
    }

    static String revisedSource(JSONObject parent, Edit edit) {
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
        double delta = edit.width() - original;
        if (Math.abs(delta) < EPS && edit.worktopX() == null)
            throw new IllegalArgumentException("Choose a different doorway width.");
        if (Math.abs(delta) >= EPS) {
            left.getJSONArray("position").put(0, x(left, "position") - delta/2);
            right.getJSONArray("position").put(0, x(right, "position") + delta/2);
            header.getJSONArray("size").put(0, x(header, "size") + delta);
        }
        String title = "Doorway revision · " + metres(edit.width()) + " m";
        if (edit.worktopX() != null) {
            HumanScaleWorktop.relocate(source, edit.worktopX());
            title += " · Worktop X " + metres(edit.worktopX()) + " m";
        }
        source.put("title", title);
        return source.toString();
    }

    private static String metres(double value) {
        return java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    static JSONObject object(JSONObject scene, String id) {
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
