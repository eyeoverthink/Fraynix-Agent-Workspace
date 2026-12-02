package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

/** Replay the original worktop evidence and every recipient approval in causal order. */
final class WorktopRevisionPackage {
    private static final String FORMAT = "fraynix.worktop-recipient-revision-v1";
    private static final String CHECKOUT_FORMAT = "fraynix.worktop-recipient-revision-v2";
    static final int MAX_BYTES = 3 * 1024 * 1024;
    static final int MAX_REVISIONS = 31;

    private final Path latest;

    WorktopRevisionPackage(Path project) {
        latest = project.resolve("spatial/worktop-revision-replay/latest.json");
    }

    static JSONObject step(JSONObject mission, JSONObject parent, String revisedId) {
        return WorktopMissionArchive.fields(mission, revisedId)
                .put("parentId", parent.getString("id"))
                .put("parentSha256", parent.getString("sourceSha256"));
    }

    static JSONObject issue(JSONObject original, List<JSONObject> revisions, Path nativeDir) throws Exception {
        return download(seal(original, new JSONArray(revisions), new JSONArray()), nativeDir);
    }

    static JSONObject forward(JSONObject base, List<JSONObject> local, Path nativeDir) throws Exception {
        var steps = new JSONArray(base.getJSONArray("revisions").toString());
        var boundaries = base.has("checkouts") ? new JSONArray(base.getJSONArray("checkouts").toString()) : new JSONArray();
        boundaries.put(new JSONObject().put("afterStep", steps.length()).put("packageSha256", base.getString("sha256")));
        local.forEach(steps::put);
        return download(seal(base.getJSONObject("original"), steps, boundaries), nativeDir);
    }

    private static JSONObject seal(JSONObject original, JSONArray steps, JSONArray boundaries) {
        var data = new JSONObject().put("format", boundaries.isEmpty() ? FORMAT : CHECKOUT_FORMAT)
                .put("original", original).put("revisions", steps);
        if (!boundaries.isEmpty()) data.put("checkouts", boundaries);
        return HumanScaleHandoff.seal(data);
    }

    private static JSONObject download(JSONObject data, Path nativeDir) throws Exception {
        var download = HumanScaleHandoff.download(data, MAX_BYTES, "The worktop revision package exceeds 3 MiB.");
        verify(data, nativeDir);
        return download;
    }

    record Checkout(JSONObject scene, JSONObject origin) {}

    Checkout checkout(String expected, Path nativeDir) throws Exception {
        if (!Files.isRegularFile(latest, LinkOption.NOFOLLOW_LINKS))
            throw new IllegalStateException("Replay a forwarded worktop package before opening an editable copy.");
        var data = AgentFiles042.loadChecked(latest);
        if (!expected.equals(data.getString("sha256")))
            throw new IllegalStateException("The saved worktop revision package changed. Review it again before copying.");
        var verification = verify(data, nativeDir);
        var candidate = verification.candidate();
        var tip = tip(data);
        String id = checkoutId(expected);
        var origin = new JSONObject().put("packageSha256", expected).put("rootId", id)
                .put("forwarded", true).put("originalSceneId", tip.getString("revisedSceneId"))
                .put("originalSourceSha256", candidate.getString("sourceSha256"))
                .put("recordedApproval", tip.getJSONObject("approval"));
        var file = evidenceFile(expected);
        if (Files.exists(file, LinkOption.NOFOLLOW_LINKS)) {
            if (!data.similar(evidence(expected)))
                throw new IllegalStateException("The pinned forwarded package differs from its verified copy.");
        } else AgentFiles042.saveChecked(file, data);
        return new Checkout(SpatialScene.parse(candidate.getString("sourceText"), id), origin);
    }

    JSONObject evidence(String sha) {
        try {
            var data = AgentFiles042.loadChecked(evidenceFile(sha));
            if (sha.equals(data.getString("sha256")) && HumanScaleHandoff.checksumMatches(data)) return data;
        } catch (Exception error) {
            throw new IllegalStateException("The forwarded worktop package is unavailable or changed.", error);
        }
        throw new IllegalStateException("The forwarded worktop package is unavailable or changed.");
    }

    JSONObject replayOrigin(String sha, Path nativeDir) throws Exception {
        return verify(evidence(sha), nativeDir).report();
    }

    private Path evidenceFile(String sha) {
        if (!sha.matches("[0-9a-f]{64}")) throw new IllegalArgumentException("The worktop revision package identity is invalid.");
        return latest.resolveSibling("sources").resolve(sha + ".json");
    }

    static JSONObject tip(JSONObject data) {
        var steps = data.getJSONArray("revisions");
        return steps.getJSONObject(steps.length() - 1);
    }

    static String checkoutId(String sha) {
        return UUID.nameUUIDFromBytes(("worktop-revision-copy-v1:" + sha).getBytes(StandardCharsets.UTF_8)).toString();
    }

    private record Verification(JSONObject report, JSONObject candidate) {}

    JSONObject replay(String text, Path nativeDir) throws Exception {
        boolean importing = text != null;
        if (importing && text.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES)
            throw new IllegalArgumentException("Choose a worktop revision package up to 3 MiB.");
        if (!importing && !Files.exists(latest, LinkOption.NOFOLLOW_LINKS)) return new JSONObject();
        var data = importing ? new JSONObject(text) : AgentFiles042.loadChecked(latest);
        var verified = verify(data, nativeDir);
        if (importing) AgentFiles042.saveChecked(latest, data);
        return verified.report();
    }

    private static Verification verify(JSONObject data, Path nativeDir) throws Exception {
        SpatialScene.keys(data, "format", "original", "revisions", "checkouts", "sha256");
        String format = data.getString("format");
        boolean legacy = FORMAT.equals(format);
        if ((!legacy && !CHECKOUT_FORMAT.equals(format)) || !HumanScaleHandoff.checksumMatches(data) ||
                legacy == data.has("checkouts"))
            throw new IllegalArgumentException("The worktop revision package format or checksum differs.");
        var boundaries = legacy ? new JSONArray() : data.getJSONArray("checkouts");
        if (!legacy && boundaries.isEmpty())
            throw new IllegalArgumentException("The forwarded worktop package needs its checkout history.");
        var original = WorktopMissionArchive.boundedOriginal(data.getJSONObject("original"));
        var steps = data.getJSONArray("revisions");
        if (steps.isEmpty() || steps.length() > MAX_REVISIONS)
            throw new IllegalArgumentException("A worktop revision package needs one to 31 local approvals.");
        var initial = WorktopMissionArchive.verify(original, nativeDir);
        String originalSha = original.getString("sha256");
        var current = WorktopMissionArchive.localRoot(initial, originalSha);
        var measurements = initial.report().getJSONObject("measured");
        var missions = new HashSet<String>();
        missions.add(original.getString("missionId"));
        var visited = new HashSet<String>();
        visited.add(current.getString("id"));
        var reports = new JSONArray();
        var acceptedSteps = new JSONArray();
        var acceptedBoundaries = new JSONArray();
        int nextBoundary = 0;

        for (int index = 0; index < steps.length(); index++) {
            int number = index + 1;
            JSONObject checkout = null;
            if (nextBoundary < boundaries.length()) {
                var boundary = boundaries.getJSONObject(nextBoundary);
                SpatialScene.keys(boundary, "afterStep", "packageSha256");
                int after = (int) SpatialScene.number(boundary, "afterStep", 1, steps.length() - 1);
                if (boundary.getBigDecimal("afterStep").intValueExact() != after || after < index)
                    throw new IllegalArgumentException("The forwarded worktop checkouts are out of order.");
                if (after == index) {
                    String sha = boundary.getString("packageSha256");
                    var prefix = seal(original, acceptedSteps, acceptedBoundaries);
                    if (!sha.equals(prefix.getString("sha256")))
                        throw new IllegalArgumentException("The checkout differs from its verified forwarded package.");
                    String id = checkoutId(sha);
                    if (!visited.add(id)) throw new IllegalArgumentException("The worktop checkout repeats a scene identity.");
                    current = SpatialScene.parse(current.getString("sourceText"), id);
                    checkout = boundary;
                    acceptedBoundaries.put(boundary);
                    nextBoundary++;
                }
            }
            var step = steps.getJSONObject(index);
            SpatialScene.keys(step, "missionId", "requestedAt", "request", "answers", "parameters",
                    "comparison", "approval", "parentId", "parentSha256", "revisedSceneId");
            if (!current.getString("id").equals(step.getString("parentId")) ||
                    !current.getString("sourceSha256").equals(step.getString("parentSha256")))
                throw new IllegalArgumentException("Local revision " + number + " starts from a different worktop scene.");
            if (!missions.add(step.getString("missionId")) || !visited.add(step.getString("revisedSceneId")))
                throw new IllegalArgumentException("Local revision " + number + " repeats an earlier mission or scene identity.");

            var handoff = HumanScaleHandoff.issue(current, measurements);
            var fields = WorldFrames.copy(step);
            fields.remove("parentId");
            fields.remove("parentSha256");
            var checked = WorktopMissionArchive.verify(WorktopMissionArchive.seal(fields, handoff), nativeDir);
            var result = checked.report();
            result.remove("packageSha256");
            reports.put(result.put("parentId", current.getString("id"))
                    .put("parentSha256", current.getString("sourceSha256")).put("checkout", checkout));
            acceptedSteps.put(step);
            current = checked.candidate();
            measurements = result.getJSONObject("measured");
        }

        if (nextBoundary != boundaries.length())
            throw new IllegalArgumentException("The forwarded worktop checkouts are out of order.");
        var report = new JSONObject().put("packageSha256", data.getString("sha256"))
                .put("original", initial.report()).put("revisions", reports)
                .put("finalSceneId", current.getString("id"))
                .put("finalSourceSha256", current.getString("sourceSha256"));
        return new Verification(report, current);
    }
}
