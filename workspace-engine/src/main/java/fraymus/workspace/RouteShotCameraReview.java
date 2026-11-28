package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;

import static fraymus.workspace.ObserverGeometry.*;

/** A camera-only review binds a native route replay and per-frame visibility before approval. */
final class RouteShotCameraReview {
    private final Path root;
    private final RouteShotStore shots;

    RouteShotCameraReview(Path project,RouteShotStore shots) {
        root=project.resolve("route-shots/camera-reviews");
        this.shots=shots;
    }

    synchronized JSONObject review(JSONObject input) throws Exception {
        SpatialScene.keys(input,"baseId","blenderVersion","blenderSha256","cameraSamples","cameraSequence");
        var base=shots.open(input.getString("baseId"));
        var def=base.getJSONObject("definition");
        if (!RouteShot.timedFormat(def.getString("format")))
            throw new IllegalArgumentException("Open the timed source shot exported to Blender.");
        String fileHash=digest(input.getString("blenderSha256"));
        String version=SpatialScene.text(input,"blenderVersion",80);
        if (input.has("cameraSequence")==input.has("cameraSamples"))
            throw new IllegalArgumentException("Provide one camera cut or sequence.");
        var build=new JSONObject().put("routeId",def.getString("routeId")).put("cameraKeys",def.getJSONArray("cameraKeys"))
                .put("overlays",def.getJSONObject("overlays"));
        if (input.has("cameraSequence")) build.put("cameraSequence",input.getJSONObject("cameraSequence"));
        else build.put("cameraSamples",input.getJSONArray("cameraSamples"));
        return save(base,shots.prepare(build),fileHash,version,null);
    }

    synchronized JSONObject retime(JSONObject input) throws Exception {
        SpatialScene.keys(input,"id","blenderFrames");
        String id=input.getString("id");
        requireCurrent(id);
        var parent=read(id).getJSONObject("review");
        var baseline=shots.open(parent.getString("candidateId"));
        var definition=baseline.getJSONObject("definition");
        var sequence=definition.optJSONObject("cameraSequence");
        if (sequence==null) throw new IllegalArgumentException("Review a two-camera sequence before adjusting cuts.");
        var retimed=RouteCameraSequence.retime(sequence,input.getJSONArray("blenderFrames"));
        var build=new JSONObject().put("routeId",definition.getString("routeId"))
                .put("cameraKeys",definition.getJSONArray("cameraKeys")).put("overlays",definition.getJSONObject("overlays"))
                .put("cameraSequence",retimed);
        return save(baseline,shots.prepare(build),parent.getString("blenderSha256"),parent.getString("blenderVersion"),id);
    }

    private JSONObject save(JSONObject base, JSONObject candidate, String fileHash, String version, String parent) throws Exception {
        var comparison=compare(base,candidate,parent!=null);
        // This replays the native route and verifies the unchanged reserved view before review.
        var reserved=shots.angle(candidate.getString("id"),false);
        reserved.remove("previewJpeg");
        var body=new JSONObject().put("format","fraynix.blender-camera-review-v1").put("baseId",base.getString("id"))
                .put("candidateId",candidate.getString("id")).put("blenderSha256",fileHash).put("blenderVersion",version)
                .put("comparison",comparison).put("reserved",reserved);
        if (parent!=null) body.put("previousReviewId",parent);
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
            throw new IllegalArgumentException("Approve the exact camera-review digest.");
        var record=read(id);
        if (record.has("result")) return record;
        requireCurrent(id);
        String candidate=record.getJSONObject("review").getString("candidateId");
        shots.replay(candidate);
        AgentFiles042.saveChecked(file(id,"applied"),new JSONObject().put("reviewSha256",id).put("shotId",candidate));
        shots.remember(candidate);
        return read(id);
    }

    private void requireCurrent(String id) throws Exception {
        var pointer=root.resolve("latest.json");
        if (!Files.exists(pointer) || !id.equals(AgentFiles042.loadChecked(pointer).getString("id")))
            throw new IllegalStateException("Resume the latest camera review before editing or approving.");
    }

    private JSONObject read(String id) throws Exception {
        var body=AgentFiles042.loadChecked(file(id,"review"));
        var base=shots.open(body.getString("baseId"));
        var candidate=shots.open(body.getString("candidateId"));
        if (!id.equals(WorldFrames.hash(body)) || !compare(base,candidate,body.has("previousReviewId")).similar(body.getJSONObject("comparison")) ||
                !candidate.getJSONObject("definition").getString("routeEvidenceSha256").equals(body
                        .getJSONObject("reserved").getJSONObject("routeProof").getString("routeEvidenceSha256")))
            throw new IllegalStateException("The camera review or its source evidence changed.");
        if (body.has("previousReviewId")) verifyRetime(body,base,candidate);
        var result=new JSONObject().put("id",id).put("review",body).put("status","review");
        int frame=body.getJSONObject("comparison").getInt("witnessFrame");
        result.put("beforeJpeg",preview(base,frame)).put("afterJpeg",preview(candidate,frame));
        var cutRows=body.getJSONObject("comparison").optJSONArray("cuts");
        if (cutRows!=null) {
            int cut=cutRows.getJSONObject(0).getInt("frame");
            result.put("cutBeforeJpeg",preview(candidate,cut-1)).put("cutAfterJpeg",preview(candidate,cut));
        }
        if (!Files.exists(file(id,"applied"))) return result;
        var receipt=AgentFiles042.loadChecked(file(id,"applied"));
        if (!id.equals(receipt.getString("reviewSha256")) || !candidate.getString("id").equals(receipt.getString("shotId")))
            throw new IllegalStateException("The camera approval points to a different cut.");
        return result.put("status","applied").put("result",candidate);
    }

    private void verifyRetime(JSONObject body, JSONObject base, JSONObject candidate) throws Exception {
        String parentId=body.getString("previousReviewId");
        var parent=AgentFiles042.loadChecked(file(parentId,"review"));
        var sequence=candidate.getJSONObject("definition").getJSONObject("cameraSequence");
        var frames=new JSONArray();
        var cuts=sequence.getJSONArray("cuts");
        for (int i=1; i<cuts.length(); i++) frames.put(cuts.getJSONObject(i).getInt("frame")+1);
        var expected=RouteCameraSequence.retime(base.getJSONObject("definition").getJSONObject("cameraSequence"),frames);
        if (!parentId.equals(WorldFrames.hash(parent)) || !base.getString("id").equals(parent.getString("candidateId")) ||
                !body.getString("blenderSha256").equals(parent.getString("blenderSha256")) ||
                !body.getString("blenderVersion").equals(parent.getString("blenderVersion")) || !expected.similar(sequence))
            throw new IllegalStateException("The cut edit changed its source review or camera tracks.");
    }

    private String preview(JSONObject shot,int frame) throws Exception {
        return shots.frame(new JSONObject().put("id",shot.getString("id")).put("take","annotated").put("frame",frame))
                .getString("base64");
    }

    private static JSONObject compare(JSONObject base,JSONObject candidate,boolean retimed) {
        var oldDef=WorldFrames.copy(base.getJSONObject("definition"));
        var newDef=WorldFrames.copy(candidate.getJSONObject("definition"));
        oldDef.remove("cameraSamples");
        newDef.remove("cameraSamples");
        oldDef.remove("cameraSequence");
        newDef.remove("cameraSequence");
        oldDef.remove("format");
        newDef.remove("format");
        if (!oldDef.similar(newDef)) throw new IllegalStateException("The proposed cut changed protected route or label data.");
        var oldFrames=base.getJSONObject("audit").getJSONArray("frames");
        var newFrames=candidate.getJSONObject("audit").getJSONArray("frames");
        var labels=oldDef.getJSONObject("overlays").getJSONArray("labels");
        int[][] counts=new int[labels.length()][4]; // old visible, new visible, gained, lost
        int changed=0, first=-1, visibility=-1, loss=-1, bestCoverage=-1;
        for (int frame=0;frame<RouteShot.FRAMES;frame++) {
            var before=oldFrames.getJSONObject(frame);
            var after=newFrames.getJSONObject(frame);
            if (!before.getJSONArray("cratePositionM").similar(after.getJSONArray("cratePositionM")))
                throw new IllegalStateException("The camera cut changed the verified crate motion.");
            boolean cameraChanged=retimed
                    ? !before.getString("angleId").equals(after.getString("angleId"))
                    : poseChanged(before,after);
            if (cameraChanged) {
                changed++;
                if (first<0) first=frame;
            }
            for (int i=0;i<labels.length();i++) {
                var a=before.getJSONArray("labels").getJSONObject(i);
                var b=after.getJSONArray("labels").getJSONObject(i);
                if (a.getBoolean("active")!=b.getBoolean("active") ||
                        !a.getJSONArray("anchorM").similar(b.getJSONArray("anchorM")))
                    throw new IllegalStateException("The camera cut changed a label attachment or its cue.");
                boolean x=a.getBoolean("centerVisible"), y=b.getBoolean("centerVisible");
                if (x) counts[i][0]++;
                if (y) counts[i][1]++;
                if (!x && y) {
                    counts[i][2]++;
                    int pixels=b.getInt("pixels");
                    if (pixels>bestCoverage) {
                        bestCoverage=pixels;
                        visibility=frame;
                    }
                }
                if (x && !y) {
                    counts[i][3]++;
                    if (loss<0) loss=frame;
                }
            }
        }
        if (changed==0) throw new IllegalArgumentException("The Blender file contains no material camera change.");
        var rows=new JSONArray();
        for (int i=0;i<labels.length();i++) {
            var cue=labels.getJSONObject(i);
            String text=cue.getJSONObject("style").getString("text");
            var c=counts[i];
            if (c[0]>0 && c[1]==0)
                throw new IllegalArgumentException("The proposed camera makes "+text+" invisible for its entire cue.");
            rows.put(new JSONObject().put("id",cue.getString("id")).put("text",text)
                    .put("before",c[0]).put("after",c[1]).put("gained",c[2]).put("lost",c[3]));
        }
        int witness=visibility>=0?visibility:retimed&&loss>=0?loss:first;
        var comparison=new JSONObject().put("frames",RouteShot.FRAMES).put("cameraFramesChanged",changed)
                .put("witnessFrame",witness).put("labels",rows);
        var sequence=candidate.getJSONObject("definition").optJSONObject("cameraSequence");
        if (sequence!=null) comparison.put("routeContinuousFrames",RouteShot.FRAMES).put("cuts",verifyCuts(sequence,newFrames));
        return comparison;
    }

    private static JSONArray verifyCuts(JSONObject sequence,JSONArray frames) {
        var bound=RouteCameraSequence.read(sequence);
        var cuts=sequence.getJSONArray("cuts");
        var result=new JSONArray();
        for (int frame=0;frame<RouteShot.FRAMES;frame++)
            if (!bound.frameAngles().get(frame).equals(frames.getJSONObject(frame).getString("angleId")))
                throw new IllegalStateException("The active camera differs from its exact cut marker.");
        for (int i=1;i<cuts.length();i++) {
            int frame=cuts.getJSONObject(i).getInt("frame");
            var before=frames.getJSONObject(frame-1);
            var after=frames.getJSONObject(frame);
            var delta=sub(v(after.getJSONArray("cratePositionM")),v(before.getJSONArray("cratePositionM")));
            result.put(new JSONObject().put("frame",frame).put("blenderFrame",frame+1)
                    .put("from",before.getString("angleId")).put("to",after.getString("angleId"))
                    .put("routeStepM",norm(delta)).put("visibleBefore",visibleIds(before)).put("visibleAfter",visibleIds(after)));
        }
        return result;
    }

    private static JSONArray visibleIds(JSONObject frame) {
        var ids=new JSONArray();
        for (Object raw : frame.getJSONArray("labels")) {
            var label=(JSONObject)raw;
            if (label.getBoolean("centerVisible")) ids.put(label.getString("id"));
        }
        return ids;
    }

    private static boolean poseChanged(JSONObject before,JSONObject after) {
        for (String field : Set.of("cameraPositionM","cameraForwardM","cameraRightM"))
            if (norm(sub(v(before.getJSONArray(field)),v(after.getJSONArray(field))))>1e-5) return true;
        return Math.abs(before.getDouble("cameraFovDeg")-after.getDouble("cameraFovDeg"))>1e-5;
    }

    private static String digest(String id) {
        if (!id.matches("[a-f0-9]{64}")) throw new IllegalArgumentException("Expected an exact SHA-256 identity.");
        return id;
    }

    private Path file(String id,String stage) {
        return root.resolve(digest(id)+"."+stage+".json");
    }
}
