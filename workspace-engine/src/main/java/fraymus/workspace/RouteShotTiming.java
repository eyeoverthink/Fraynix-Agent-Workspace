package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/** A reviewed Blender timing delta can create a new take, using the original route and camera. */
final class RouteShotTiming {
    private final Path root;
    private final RouteShotStore shots;

    RouteShotTiming(Path project,RouteShotStore shots) {
        root=project.resolve("route-shots/timing-reviews");
        this.shots=shots;
    }

    synchronized JSONObject review(JSONObject input) throws Exception {
        SpatialScene.keys(input,"baseId","blenderSha256","blenderVersion","changes");
        var body=proposal(input);
        String id=WorldFrames.hash(body);
        if (!Files.exists(file(id,"review"))) AgentFiles042.saveChecked(file(id,"review"),body);
        AgentFiles042.saveChecked(root.resolve("latest.json"),new JSONObject().put("id",id));
        return read(id);
    }

    synchronized JSONObject latest() throws Exception {
        var pointer=root.resolve("latest.json");
        return Files.exists(pointer)?read(AgentFiles042.loadChecked(pointer).getString("id")):new JSONObject();
    }

    synchronized JSONObject apply(JSONObject input) throws Exception {
        SpatialScene.keys(input,"id","approvalSha256");
        String id=input.getString("id");
        if (!id.equals(input.getString("approvalSha256")))
            throw new IllegalArgumentException("Approve the digest of the exact Blender timing changes.");
        var record=read(id);
        if (record.has("result")) return record;
        var body=record.getJSONObject("review");
        var base=shots.open(body.getString("baseId"));
        var candidate=revision(base,body.getJSONArray("changes"));
        var inputForShot=new JSONObject().put("routeId",candidate.getString("routeId"))
                .put("cameraKeys",candidate.getJSONArray("cameraKeys")).put("overlays",candidate.getJSONObject("overlays"));
        if (candidate.has("cameraSamples")) inputForShot.put("cameraSamples",candidate.getJSONArray("cameraSamples"));
        if (candidate.has("cameraSequence")) inputForShot.put("cameraSequence",candidate.getJSONObject("cameraSequence"));
        var result=shots.prepare(inputForShot);
        var receipt=new JSONObject().put("reviewSha256",id).put("revisionId",result.getString("id"));
        checkResult(body,base,result,receipt);
        AgentFiles042.saveChecked(file(id,"applied"),receipt);
        shots.remember(result.getString("id"));
        return read(id);
    }

    private JSONObject read(String id) throws Exception {
        var body=AgentFiles042.loadChecked(file(id,"review"));
        var source=new JSONObject().put("baseId",body.getString("baseId")).put("blenderSha256",body.getString("blenderSha256"))
                .put("blenderVersion",body.getString("blenderVersion")).put("changes",body.getJSONArray("changes"));
        if (!id.equals(WorldFrames.hash(body)) || !proposal(source).similar(body))
            throw new IllegalStateException("The retained Blender timing review changed.");
        var record=new JSONObject().put("id",id).put("status","review").put("review",body);
        var applied=file(id,"applied");
        if (!Files.exists(applied)) return record;
        var receipt=AgentFiles042.loadChecked(applied);
        if (!id.equals(receipt.getString("reviewSha256")))
            throw new IllegalStateException("The timing approval belongs to a different review.");
        var result=shots.open(receipt.getString("revisionId"));
        checkResult(body,shots.open(body.getString("baseId")),result,receipt);
        return record.put("status","applied").put("result",result);
    }

    private JSONObject proposal(JSONObject input) throws Exception {
        String id=input.getString("baseId"), digest=input.getString("blenderSha256");
        validDigest(digest);
        String version=SpatialScene.text(input,"blenderVersion",80);
        var base=shots.open(id);
        var definition=base.getJSONObject("definition");
        if (!RouteShot.timedFormat(definition.getString("format")))
            throw new IllegalArgumentException("Open the timed shot exported to Blender first.");
        var labels=definition.getJSONObject("overlays").getJSONArray("labels");
        var changes=normalized(input.getJSONArray("changes"),labels);
        var preview=new JSONArray();
        for (Object object : changes) {
            var change=(JSONObject)object;
            var cue=find(labels,change.getString("labelId"));
            preview.put(WorldFrames.copy(change).put("text",cue.getJSONObject("style").getString("text"))
                    .put("oldFirstFrame",cue.getInt("firstFrame")).put("oldEndExclusive",cue.getInt("endExclusive")));
        }
        return new JSONObject().put("format","fraynix.blender-timing-review-v1").put("baseId",id)
                .put("blenderSha256",digest).put("blenderVersion",version).put("changes",changes).put("preview",preview)
                .put("routeEvidenceSha256",definition.getString("routeEvidenceSha256"))
                .put("expectedRevisionId",WorldFrames.hash(revision(base,changes)));
    }

    private static JSONArray normalized(JSONArray changes,JSONArray labels) {
        if (changes.isEmpty() || changes.length()>labels.length())
            throw new IllegalArgumentException("Choose one or more changed label intervals.");
        Map<String,JSONObject> byLabel=new HashMap<>();
        for (Object object : changes) {
            var change=(JSONObject)object;
            SpatialScene.keys(change,"labelId","firstFrame","endExclusive");
            String id=change.getString("labelId");
            var old=find(labels,id);
            if (!old.getJSONObject("style").getBoolean("enabled"))
                throw new IllegalArgumentException("The Blender edit targets a disabled label.");
            int first=frame(change,"firstFrame",0,RouteShot.FRAMES-1);
            int end=frame(change,"endExclusive",first+1,RouteShot.FRAMES);
            if (first==old.getInt("firstFrame") && end==old.getInt("endExclusive") ||
                    byLabel.putIfAbsent(id,new JSONObject().put("labelId",id)
                            .put("firstFrame",first).put("endExclusive",end))!=null)
                throw new IllegalArgumentException("Each Blender change must retime a different label.");
        }
        var ordered=new JSONArray();
        for (Object object : labels) {
            var change=byLabel.get(((JSONObject)object).getString("id"));
            if (change!=null) ordered.put(change);
        }
        return ordered;
    }

    private static JSONObject revision(JSONObject base,JSONArray changes) {
        var definition=WorldFrames.copy(base.getJSONObject("definition"));
        var labels=definition.getJSONObject("overlays").getJSONArray("labels");
        for (Object object : changes) {
            var change=(JSONObject)object;
            find(labels,change.getString("labelId")).put("firstFrame",change.getInt("firstFrame"))
                    .put("endExclusive",change.getInt("endExclusive"));
        }
        return definition;
    }

    private static void checkResult(JSONObject body,JSONObject base,JSONObject result,JSONObject receipt) {
        if (!body.getString("expectedRevisionId").equals(receipt.getString("revisionId")) ||
                !result.getJSONObject("definition").similar(revision(base,body.getJSONArray("changes"))) ||
                !result.getJSONObject("takes").getJSONObject("clean").similar(base.getJSONObject("takes").getJSONObject("clean")))
            throw new IllegalStateException("The rebuilt take changed its camera, base picture or route evidence.");
    }

    private static JSONObject find(JSONArray labels,String id) {
        for (Object row : labels) if (id.equals(((JSONObject)row).getString("id"))) return (JSONObject)row;
        throw new IllegalArgumentException("A changed label is not in the exported shot.");
    }

    private static int frame(JSONObject row,String key,int low,int high) {
        double value=SpatialScene.number(row,key,low,high);
        if (value!=Math.rint(value)) throw new IllegalArgumentException("Use whole-frame label timing.");
        return (int)value;
    }

    private static void validDigest(String id) {
        if (!id.matches("[a-f0-9]{64}")) throw new IllegalArgumentException("Expected an exact SHA-256 identity.");
    }

    private Path file(String id,String stage) {
        validDigest(id);
        return root.resolve(id+"."+stage+".json");
    }
}
