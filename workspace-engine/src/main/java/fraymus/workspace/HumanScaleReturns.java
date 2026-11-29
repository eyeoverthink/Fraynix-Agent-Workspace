package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashSet;

/** Sender-side evidence kept beside the Spatial state without changing scene definitions. */
final class HumanScaleReturns {
    private static final int MAX_RECEIPTS = 32;
    private final Path directory;

    HumanScaleReturns(Path directory) {
        this.directory = directory;
    }

    boolean exists(String sceneId) {
        return Files.exists(file(sceneId));
    }

    JSONObject review(JSONObject handoff) throws Exception {
        var path = file(handoff.getString("sourceSceneId"));
        if (!Files.exists(path)) return new JSONObject()
                .put("handoffSha256", handoff.getString("sha256")).put("returns", new JSONArray());
        var data = AgentFiles042.loadChecked(path);
        SpatialScene.keys(data, "handoffSha256", "returns");
        var rows = data.getJSONArray("returns");
        if (!handoff.getString("sha256").equals(data.getString("handoffSha256")) || rows.length() > MAX_RECEIPTS)
            throw new IllegalStateException("Saved returns differ from the current sender handoff.");
        var seen = new HashSet<String>();
        for (Object row : rows) {
            var entry = (JSONObject) row;
            SpatialScene.keys(entry, "receipt", "acceptedAt");
            Instant.parse(entry.getString("acceptedAt"));
            var receipt = entry.getJSONObject("receipt");
            HumanScaleHandoff.checkReceipt(receipt);
            HumanScaleHandoff.verifyReceipt(handoff, receipt);
            if (!seen.add(receipt.getString("sha256")))
                throw new IllegalStateException("The saved return history contains a duplicate receipt.");
        }
        return data;
    }

    JSONObject accept(JSONObject handoff, JSONObject receipt) throws Exception {
        HumanScaleHandoff.verifyReceipt(handoff, receipt);
        var data = review(handoff);
        var rows = data.getJSONArray("returns");
        for (Object row : rows) {
            var previous = ((JSONObject) row).getJSONObject("receipt");
            if (previous.getString("sha256").equals(receipt.getString("sha256")))
                return data.put("duplicate", true);
        }
        if (rows.length() >= MAX_RECEIPTS) throw new IllegalStateException("This sender handoff has 32 saved receipts.");
        rows.put(new JSONObject().put("receipt", receipt).put("acceptedAt", Instant.now().toString()));
        AgentFiles042.saveChecked(file(handoff.getString("sourceSceneId")), data);
        return data.put("duplicate", false);
    }

    private Path file(String sceneId) {
        return directory.resolve(sceneId + ".json");
    }
}
