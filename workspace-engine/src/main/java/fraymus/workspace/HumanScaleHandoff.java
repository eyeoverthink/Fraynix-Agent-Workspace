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
    private static final int MAX_RECEIPT_BYTES = 16_384;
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
        sceneIdentity(bundle.getString("sourceSceneId"));
        shape(bundle.getJSONObject("expected"));
        if (!checksumMatches(bundle) ||
                !MeasurementStore.hash(bundle.getString("sceneText")).equals(bundle.getString("sourceSha256")))
            throw new IllegalArgumentException("The handoff scene or evidence checksum differs.");
    }

    static void shape(JSONObject report) {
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

    static void finite(Object value) {
        if (!(value instanceof Number number) || !Double.isFinite(number.doubleValue()) ||
                Math.abs(number.doubleValue())>1_000_000 ||
                number instanceof BigDecimal decimal && (Math.abs((long)decimal.scale())>40 || decimal.precision()>40))
            throw new IllegalArgumentException("The handoff contains an invalid measurement number.");
    }

    static JSONObject parseReceipt(String text) {
        if (text.getBytes(StandardCharsets.UTF_8).length > MAX_RECEIPT_BYTES)
            throw new IllegalArgumentException("Choose a replay receipt up to 16 KiB.");
        var receipt = new JSONObject(text);
        checkReceipt(receipt);
        return receipt;
    }

    static void checkReceipt(JSONObject receipt) {
        SpatialScene.keys(receipt, "format", "handoffSha256", "sourceSceneId", "sourceSha256", "recipientSceneId",
                "environment", "recheckedAt", "measured", "sha256");
        if (!REPLAY_FORMAT.equals(receipt.getString("format")))
            throw new IllegalArgumentException("Choose a version 1 human-scale replay receipt.");
        for (String key : Set.of("handoffSha256", "sourceSha256"))
            if (!receipt.getString(key).matches("[0-9a-f]{64}"))
                throw new IllegalArgumentException("The receipt source checksum is invalid.");
        sceneIdentity(receipt.getString("sourceSceneId"));
        sceneIdentity(receipt.getString("recipientSceneId"));
        Instant.parse(SpatialScene.text(receipt, "recheckedAt", 64));
        var platform = receipt.getJSONObject("environment");
        SpatialScene.keys(platform, "os", "arch", "java");
        for (String key : Set.of("os", "arch", "java")) {
            String label = SpatialScene.text(platform, key, 128);
            if (label.codePoints().anyMatch(Character::isISOControl))
                throw new IllegalArgumentException("The receipt platform label is invalid.");
        }
        shape(receipt.getJSONObject("measured"));
        if (!checksumMatches(receipt)) throw new IllegalArgumentException("The replay receipt checksum differs.");
    }

    static void verifyReceipt(JSONObject handoff, JSONObject receipt) {
        if (!handoff.getString("sha256").equals(receipt.getString("handoffSha256")) ||
                !handoff.getString("sourceSceneId").equals(receipt.getString("sourceSceneId")) ||
                !handoff.getString("sourceSha256").equals(receipt.getString("sourceSha256")) ||
                !sceneId(handoff).equals(receipt.getString("recipientSceneId")))
            throw new IllegalArgumentException("The receipt belongs to a different sender handoff or recipient scene.");
        if (!handoff.getJSONObject("expected").similar(receipt.getJSONObject("measured")))
            throw new IllegalStateException("The returned measurements differ from the fresh sender replay.");
    }

    static boolean checksumMatches(JSONObject data) {
        var payload = WorldFrames.copy(data);
        payload.remove("sha256");
        return WorldFrames.hash(payload).equals(data.getString("sha256"));
    }

    private static void sceneIdentity(String id) {
        if (!UUID.fromString(id).toString().equals(id))
            throw new IllegalArgumentException("The scene identity is invalid.");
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
        var revision = scene.optJSONObject("humanScaleRevision");
        boolean relocated = revision != null && revision.has("worktopXM");
        var measured = SpatialHumanScale.measure(scene, nativeDir, relocated);
        if (relocated && !portable(measured).similar(revision.getJSONObject("measured")))
            throw new IllegalStateException("The native replay differs from the approved worktop relocation.");
        var alternative = relocated ? revision.optJSONObject("alternative") : null;
        if (alternative != null && alternative.has("floorMarginM") &&
                HumanScaleWorktop.floorMargin(scene).compareTo(alternative.getBigDecimal("floorMarginM")) != 0)
            throw new IllegalStateException("The floor margin differs from the approved worktop relocation.");
        if (relocated) HumanScaleRevision.verifyApprovedMargins(scene, revision);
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
        return download(payload, MAX_BYTES, "The human-scale handoff exceeds 256 KiB.");
    }

    static JSONObject download(JSONObject payload, int maxBytes, String limitMessage) {
        String text = MapCheckpoint.canonical(payload) + "\n";
        if (text.getBytes(StandardCharsets.UTF_8).length > maxBytes)
            throw new IllegalArgumentException(limitMessage);
        return new JSONObject().put("text", text).put("fileSha256", MeasurementStore.hash(text))
                .put("recordSha256", payload.getString("sha256"));
    }

    static JSONObject portable(JSONObject report) {
        var result = WorldFrames.copy(report);
        result.remove("sceneId");
        result.remove("figureId");
        result.remove("sourceSha256");
        return result;
    }

    static JSONObject seal(JSONObject payload) {
        return payload.put("sha256", WorldFrames.hash(payload));
    }
}
