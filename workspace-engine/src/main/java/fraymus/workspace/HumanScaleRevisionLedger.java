package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/** Checked sender-side review of portable proposals for one original doorway. */
final class HumanScaleRevisionLedger {
    static final int LIMIT = 32;
    private static final String FORMAT = "fraynix.human-scale-review-v1";

    private HumanScaleRevisionLedger() {}

    static Map<String, JSONObject> load(Path path) throws IOException {
        var proposals = new LinkedHashMap<String, JSONObject>();
        if (!Files.exists(path)) return proposals;
        var data = AgentFiles042.loadChecked(path);
        JSONArray entries;
        if (FORMAT.equals(data.optString("format"))) {
            SpatialScene.keys(data, "format", "proposals");
            entries = data.getJSONArray("proposals");
        } else {
            // Edition 290 stored the portable proposal itself in this checkpoint.
            entries = new JSONArray().put(data);
        }
        if (entries.isEmpty() || entries.length() > LIMIT)
            throw new IllegalStateException("The saved doorway proposal count is invalid.");
        for (Object entry : entries) {
            var proposal = (JSONObject) entry;
            HumanScaleRevision.check(proposal);
            if (proposals.putIfAbsent(proposal.getString("sha256"), proposal) != null)
                throw new IllegalStateException("The doorway review contains a duplicate proposal.");
        }
        return proposals;
    }

    static void save(Path path, Collection<JSONObject> proposals) throws IOException {
        AgentFiles042.saveChecked(path, new JSONObject().put("format", FORMAT).put("proposals", new JSONArray(proposals)));
    }
}
