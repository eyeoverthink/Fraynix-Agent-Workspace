package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;

/** A portable worktop receipt and the original evidence for local copies. */
final class WorktopMissionArchive {
    private static final String FORMAT = "fraynix.worktop-mission-archive-v1";
    static final int MAX_BYTES = 320 * 1024;

    private final Path latest;

    WorktopMissionArchive(Path project) {
        latest = project.resolve("spatial/worktop-mission-replay/latest.json");
    }

    record Fork(JSONObject candidate, JSONObject origin) {}

    Fork fork(String expected, Path nativeDir) throws Exception {
        if (!Files.isRegularFile(latest, LinkOption.NOFOLLOW_LINKS))
            throw new IllegalStateException("Replay an approved worktop package before making an editable copy.");
        var archive = AgentFiles042.loadChecked(latest);
        if (!expected.equals(archive.getString("sha256")))
            throw new IllegalStateException("The saved worktop package changed. Review it again before copying.");
        var verified = verify(archive, nativeDir);
        var candidate = verified.candidate();
        var origin = new JSONObject().put("packageSha256", expected)
                .put("rootId", forkId(expected))
                .put("originalSceneId", candidate.getString("id"))
                .put("originalSourceSha256", candidate.getString("sourceSha256"))
                .put("recordedApproval", archive.getJSONObject("approval"));
        var pinned = evidenceFile(expected);
        if (Files.exists(pinned, LinkOption.NOFOLLOW_LINKS)) {
            if (!archive.similar(evidence(expected)))
                throw new IllegalStateException("The pinned worktop package differs from its verified copy.");
        } else AgentFiles042.saveChecked(pinned, archive);
        return new Fork(localRoot(verified, expected), origin);
    }

    JSONObject evidence(String sha) {
        try {
            var archive = AgentFiles042.loadChecked(evidenceFile(sha));
            if (sha.equals(archive.getString("sha256")) && HumanScaleHandoff.checksumMatches(archive)) return archive;
        } catch (Exception error) {
            throw new IllegalStateException("The original worktop package is unavailable or changed.", error);
        }
        throw new IllegalStateException("The original worktop package is unavailable or changed.");
    }

    JSONObject replayOrigin(String sha, Path nativeDir) throws Exception {
        return verify(evidence(sha), nativeDir).report();
    }

    private Path evidenceFile(String sha) {
        if (!sha.matches("[0-9a-f]{64}")) throw new IllegalArgumentException("The worktop package identity is invalid.");
        return latest.resolveSibling("sources").resolve(sha + ".json");
    }

    static String forkId(String sha) {
        return UUID.nameUUIDFromBytes(("worktop-mission-copy-v1:" + sha).getBytes(StandardCharsets.UTF_8)).toString();
    }

    record Verified(JSONObject report, JSONObject candidate) {}

    static JSONObject issue(JSONObject mission, JSONObject handoff, String revisedId) {
        HumanScaleHandoff.parse(handoff.toString());
        return HumanScaleHandoff.download(seal(fields(mission, revisedId), handoff), MAX_BYTES,
                "The approved worktop package exceeds 320 KiB.");
    }

    static JSONObject fields(JSONObject mission, String revisedId) {
        return new JSONObject().put("missionId", mission.getString("id"))
                .put("requestedAt", mission.getString("requestedAt"))
                .put("request", mission.getString("request"))
                .put("answers", mission.getJSONArray("answers"))
                .put("parameters", mission.getJSONObject("parameters"))
                .put("comparison", mission.getJSONObject("comparison"))
                .put("approval", mission.getJSONObject("approval"))
                .put("revisedSceneId", revisedId);
    }

    static JSONObject seal(JSONObject fields, JSONObject handoff) {
        return HumanScaleHandoff.seal(fields.put("format", FORMAT).put("handoff", handoff));
    }

    static JSONObject localRoot(Verified verified, String archiveSha) {
        return SpatialScene.parse(verified.candidate().getString("sourceText"), forkId(archiveSha));
    }

    static JSONObject boundedOriginal(JSONObject archive) {
        checkSize(MapCheckpoint.canonical(archive));
        return archive;
    }

    private static void checkSize(String text) {
        if (text.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES)
            throw new IllegalArgumentException("Choose an approved worktop package up to 320 KiB.");
    }

    JSONObject replay(String text, Path nativeDir) throws Exception {
        boolean importing = text != null;
        if (importing) checkSize(text);
        if (!importing && !Files.exists(latest, LinkOption.NOFOLLOW_LINKS)) return new JSONObject();
        var archive = importing ? new JSONObject(text) : AgentFiles042.loadChecked(latest);
        var verified = verify(archive, nativeDir);
        if (importing) AgentFiles042.saveChecked(latest, archive);
        return verified.report();
    }

    static Verified verify(JSONObject archive, Path nativeDir) throws Exception {
        SpatialScene.keys(archive, "format", "missionId", "requestedAt", "request", "answers", "parameters",
                "handoff", "comparison", "approval", "revisedSceneId", "sha256");
        if (!FORMAT.equals(archive.getString("format")) || !HumanScaleHandoff.checksumMatches(archive))
            throw new IllegalArgumentException("The worktop package format or checksum differs.");
        String missionId = archive.getString("missionId");
        if (!UUID.fromString(missionId).toString().equals(missionId))
            throw new IllegalArgumentException("The worktop mission identity is invalid.");
        String request = SpatialScene.text(archive, "request", 600);
        var inputs = new JSONObject().put("parameters", new JSONObject());
        WorktopMission.intake(inputs, request);
        var answers = archive.getJSONArray("answers");
        if (answers.length() > 24) throw new IllegalArgumentException("The worktop package has too many answers.");
        for (Object answer : answers) {
            String reply = SpatialScene.text(new JSONObject().put("answer", answer), "answer", 600);
            WorktopMission.intake(inputs, reply);
        }
        if (!WorldFrames.hash(inputs.getJSONObject("parameters")).equals(WorldFrames.hash(archive.getJSONObject("parameters"))) ||
                inputs.getJSONObject("parameters").length() != 4)
            throw new IllegalArgumentException("The worktop request and answers differ from the retained measurements requested.");

        var approval = archive.getJSONObject("approval");
        SpatialScene.keys(approval, "sha256", "approvedAt");
        var requestedAt = Instant.parse(SpatialScene.text(archive, "requestedAt", 64));
        var approvedAt = Instant.parse(SpatialScene.text(approval, "approvedAt", 64));
        if (approvedAt.isBefore(requestedAt)) throw new IllegalArgumentException("The worktop approval predates its request.");

        var handoff = HumanScaleHandoff.parse(archive.getJSONObject("handoff").toString());
        var source = SpatialScene.parse(handoff.getString("sceneText"), handoff.getString("sourceSceneId"));
        var freshHandoff = HumanScaleHandoff.issue(source, HumanScaleHandoff.replay(source, nativeDir));
        if (!freshHandoff.getString("sha256").equals(handoff.getString("sha256")))
            throw new IllegalArgumentException("Fresh native measurements differ from the worktop package source.");
        var comparison = HumanScaleRevision.parseTransfer(archive.getJSONObject("comparison").toString());
        var options = HumanScaleRevision.comparePlacements(source, handoff, WorktopMission.edit(inputs), nativeDir);
        if (comparison.bundle() == null ||
                !HumanScaleRevision.comparisonPayload(options).getString("sha256").equals(comparison.bundle().getString("sha256")))
            throw new IllegalArgumentException("Fresh native replay differs from the worktop package comparison.");

        String selected = approval.getString("sha256");
        var choice = options.stream().filter(row -> selected.equals(row.proposal().getString("sha256")))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("The recorded choice is outside the verified comparison."));
        if (!WorktopMission.approvalBlock(choice).isEmpty())
            throw new IllegalArgumentException("The recorded choice fails the worktop approval checks.");
        var candidate = choice.candidate().put("humanScaleRevision", choice.proposal());
        if (!candidate.getString("id").equals(archive.getString("revisedSceneId")))
            throw new IllegalArgumentException("The recorded revised scene differs from the verified choice.");
        var measured = HumanScaleHandoff.portable(HumanScaleHandoff.replay(candidate, nativeDir));

        var rows = new JSONArray();
        for (var row : options) rows.put(new JSONObject().put("worktopXM", row.proposal().get("worktopXM"))
                .put("sha256", row.proposal().getString("sha256"))
                .put("chosen", row == choice)
                .put("after", row.after())
                .put("margins", row.proposal().getJSONObject("measuredMargins"))
                .put("shortfall", WorktopMission.approvalBlock(row)));
        var report = new JSONObject().put("packageSha256", archive.getString("sha256"))
                .put("missionId", missionId).put("sourceTitle", source.getString("title"))
                .put("request", request).put("answers", answers)
                .put("recordedApproval", approval).put("revisedSceneId", candidate.getString("id"))
                .put("revisedSourceSha256", candidate.getString("sourceSha256"))
                .put("measured", measured).put("options", rows);
        return new Verified(report, candidate);
    }
}
