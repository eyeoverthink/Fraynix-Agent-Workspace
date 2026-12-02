package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;

/** Replay the original worktop evidence and every recipient approval in causal order. */
final class WorktopRevisionPackage {
    private static final String FORMAT = "fraynix.worktop-recipient-revision-v1";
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
        var data = HumanScaleHandoff.seal(new JSONObject().put("format", FORMAT)
                .put("original", original).put("revisions", new JSONArray(revisions)));
        var download = HumanScaleHandoff.download(data, MAX_BYTES, "The worktop revision package exceeds 3 MiB.");
        verify(data, nativeDir);
        return download;
    }

    JSONObject replay(String text, Path nativeDir) throws Exception {
        boolean importing = text != null;
        if (importing && text.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES)
            throw new IllegalArgumentException("Choose a worktop revision package up to 3 MiB.");
        if (!importing && !Files.exists(latest, LinkOption.NOFOLLOW_LINKS)) return new JSONObject();
        var data = importing ? new JSONObject(text) : AgentFiles042.loadChecked(latest);
        var report = verify(data, nativeDir);
        if (importing) AgentFiles042.saveChecked(latest, data);
        return report;
    }

    private static JSONObject verify(JSONObject data, Path nativeDir) throws Exception {
        SpatialScene.keys(data, "format", "original", "revisions", "sha256");
        if (!FORMAT.equals(data.getString("format")) || !HumanScaleHandoff.checksumMatches(data))
            throw new IllegalArgumentException("The worktop revision package format or checksum differs.");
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

        for (int index = 0; index < steps.length(); index++) {
            int number = index + 1;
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
                    .put("parentSha256", current.getString("sourceSha256")));
            current = checked.candidate();
            measurements = result.getJSONObject("measured");
        }

        return new JSONObject().put("packageSha256", data.getString("sha256"))
                .put("original", initial.report()).put("revisions", reports)
                .put("finalSceneId", current.getString("id"))
                .put("finalSourceSha256", current.getString("sourceSha256"));
    }
}
