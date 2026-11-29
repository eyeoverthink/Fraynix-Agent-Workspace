package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;

import java.math.BigDecimal;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/** A portable authored scene and the result a clean recipient must reproduce. */
final class HumanScaleHandoff {
    private static final String FORMAT = "fraynix.human-scale-handoff-v1";
    private static final String REPLAY_FORMAT = "fraynix.human-scale-replay-v1";
    static final int MAX_BYTES = 262_144;
    private static final String[] SCALARS = {"openingWidthM","openingHeightM","worktopHeightM",
            "worktopToStatureRatio","sideClearanceM","headClearanceM","tightMarginM","meshVertices"};
    private static final String[] VECTORS = {"figureSizeM","pathStartM","pathEndM"};

    private HumanScaleHandoff() {}

    static JSONObject issue(JSONObject scene, JSONObject measured) {
        return seal(new JSONObject()
                .put("format", FORMAT)
                .put("sourceSceneId", scene.getString("id"))
                .put("sourceSha256", scene.getString("sourceSha256"))
                .put("sceneText", scene.getString("sourceText"))
                .put("expected", portable(measured)));
    }

    static JSONObject parse(String text) {
        if (text.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES)
            throw new IllegalArgumentException("Choose a human-scale handoff up to 256 KiB.");
        var bundle = new JSONObject(text);
        check(bundle);
        return bundle;
    }

    private static void check(JSONObject bundle) {
        SpatialScene.keys(bundle, "format", "sourceSceneId", "sourceSha256", "sceneText", "expected", "sha256");
        if (!FORMAT.equals(bundle.getString("format")))
            throw new IllegalArgumentException("Choose a version 1 human-scale handoff.");
        String sender = bundle.getString("sourceSceneId");
        if (!UUID.fromString(sender).toString().equals(sender))
            throw new IllegalArgumentException("The source scene identity is invalid.");
        shape(bundle.getJSONObject("expected"));
        var payload = WorldFrames.copy(bundle);
        payload.remove("sha256");
        if (!WorldFrames.hash(payload).equals(bundle.getString("sha256")) ||
                !MeasurementStore.hash(bundle.getString("sceneText")).equals(bundle.getString("sourceSha256")))
            throw new IllegalArgumentException("The handoff scene or evidence checksum differs.");
    }

    private static void shape(JSONObject report) {
        var keys=new java.util.HashSet<>(Set.of("status","meshSha256","nativeBlockers"));
        keys.addAll(java.util.List.of(SCALARS));
        keys.addAll(java.util.List.of(VECTORS));
        if (!keys.equals(report.keySet()) ||
                !Set.of("clear","tight","blocked").contains(report.getString("status")) ||
                !report.getString("meshSha256").matches("[0-9a-f]{64}"))
            throw new IllegalArgumentException("The handoff measurement fields are invalid.");
        for (String field:SCALARS) finite(report.get(field));
        for (String field:VECTORS) {
            JSONArray row=report.getJSONArray(field);
            if (row.length()!=3) throw new IllegalArgumentException("The handoff measurement vector is invalid.");
            for (Object value:row) finite(value);
        }
        var blockers=report.getJSONArray("nativeBlockers");
        if (blockers.length()>32) throw new IllegalArgumentException("The handoff has too many blockers.");
        for (Object value:blockers)
            if (!(value instanceof String id) || !id.matches("[A-Za-z0-9_.-]{1,80}"))
                throw new IllegalArgumentException("The handoff blocker identity is invalid.");
    }

    private static void finite(Object value) {
        if (!(value instanceof Number number) || !Double.isFinite(number.doubleValue()) ||
                Math.abs(number.doubleValue())>1_000_000 ||
                number instanceof BigDecimal decimal && (Math.abs((long)decimal.scale())>40 || decimal.precision()>40))
            throw new IllegalArgumentException("The handoff contains an invalid measurement number.");
    }

    static String sceneId(JSONObject bundle) {
        return UUID.nameUUIDFromBytes((FORMAT + ":" + bundle.getString("sha256"))
                .getBytes(StandardCharsets.UTF_8)).toString();
    }

    static void checkBinding(JSONObject scene, JSONObject bundle) {
        check(bundle);
        if (!sceneId(bundle).equals(scene.getString("id")) ||
                !bundle.getString("sceneText").equals(scene.getString("sourceText")) ||
                !bundle.getString("sourceSha256").equals(scene.getString("sourceSha256")))
            throw new IllegalStateException("The saved human-scale handoff no longer matches its scene.");
    }

    static JSONObject replay(JSONObject scene, Path nativeDir) throws Exception {
        var measured = SpatialHumanScale.measure(scene, nativeDir);
        var previous = scene.optJSONObject("humanScaleHandoff");
        if (previous != null && !portable(measured).similar(previous.getJSONObject("expected")))
            throw new IllegalStateException("The native replay differs from the handoff measurements or blockers.");
        return measured;
    }

    static JSONObject receipt(JSONObject scene, JSONObject measured) {
        var bundle = scene.getJSONObject("humanScaleHandoff");
        return seal(new JSONObject()
                .put("format", REPLAY_FORMAT)
                .put("handoffSha256", bundle.getString("sha256"))
                .put("sourceSceneId", bundle.getString("sourceSceneId"))
                .put("sourceSha256", bundle.getString("sourceSha256"))
                .put("recipientSceneId", scene.getString("id"))
                .put("environment", new JSONObject().put("os", System.getProperty("os.name"))
                        .put("arch", System.getProperty("os.arch"))
                        .put("java", System.getProperty("java.version")))
                .put("recheckedAt", Instant.now().toString())
                .put("measured", portable(measured)));
    }

    static JSONObject download(JSONObject payload) {
        String text = MapCheckpoint.canonical(payload) + "\n";
        if (text.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES)
            throw new IllegalArgumentException("The human-scale handoff exceeds 256 KiB.");
        return new JSONObject().put("text", text).put("fileSha256", MeasurementStore.hash(text))
                .put("recordSha256", payload.getString("sha256"));
    }

    private static JSONObject portable(JSONObject report) {
        var result = WorldFrames.copy(report);
        result.remove("sceneId");
        result.remove("figureId");
        result.remove("sourceSha256");
        return result;
    }

    private static JSONObject seal(JSONObject payload) {
        return payload.put("sha256", WorldFrames.hash(payload));
    }
}
