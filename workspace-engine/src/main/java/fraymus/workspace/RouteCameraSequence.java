package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Two named camera tracks with discrete, frame-accurate switch markers. */
record RouteCameraSequence(JSONObject definition, RouteCameraTrack track, List<String> frameAngles) {
    static RouteCameraSequence read(JSONObject input) {
        if (input==null) return null;
        SpatialScene.keys(input,"angles","cuts");
        var angles=input.getJSONArray("angles");
        if (angles.length()!=2) throw new IllegalArgumentException("A sequence needs exactly two camera angles.");
        var clips=new HashMap<String,RouteCameraTrack>();
        var bound=new JSONArray();
        String firstName=null;
        for (int i=0;i<2;i++) {
            var row=angles.getJSONObject(i);
            SpatialScene.keys(row,"id","name","poses");
            String id=row.getString("id");
            if (!id.equals(i==0?"a":"b")) throw new IllegalArgumentException("Camera angles must be ordered A and B.");
            String name=SpatialScene.text(row,"name",80);
            if (name.equals(firstName)) throw new IllegalArgumentException("Use two distinct camera names.");
            if (i==0) firstName=name;
            var poses=RouteCameraTrack.portable(row.getJSONArray("poses"));
            clips.put(id,RouteCameraTrack.read(poses));
            bound.put(new JSONObject().put("id",id).put("name",name).put("poses",poses));
        }
        var cuts=input.getJSONArray("cuts");
        if (cuts.length()<2||cuts.length()>16) throw new IllegalArgumentException("Use a starting marker and up to 15 cuts.");
        var markers=new JSONArray();
        int previous=-1;
        String prior="";
        for (Object value : cuts) {
            var row=(JSONObject)value;
            SpatialScene.keys(row,"frame","angle");
            double frame=SpatialScene.number(row,"frame",0,RouteShot.FRAMES-1);
            String angle=row.getString("angle");
            if (frame!=Math.rint(frame) || frame<=previous || !clips.containsKey(angle) || angle.equals(prior))
                throw new IllegalArgumentException("Camera markers must alternate on distinct increasing whole frames.");
            if (previous<0 && frame!=0) throw new IllegalArgumentException("A camera marker must bind frame zero.");
            previous=(int)frame;
            prior=angle;
            markers.put(new JSONObject().put("frame",previous).put("angle",angle));
        }
        return bind(bound,markers,clips);
    }

    static JSONObject retime(JSONObject sequence, JSONArray blenderFrames) {
        var cuts = sequence.getJSONArray("cuts");
        if (blenderFrames.length() != cuts.length()-1)
            throw new IllegalArgumentException("Provide one frame for each existing camera switch.");
        var markers = new JSONArray().put(cuts.getJSONObject(0));
        int previous = 1; // The initial binding stays on Blender frame 1.
        for (int i=0; i<blenderFrames.length(); i++) {
            Object raw = blenderFrames.get(i);
            if (!(raw instanceof Number number))
                throw new IllegalArgumentException("Use numeric Blender frames for the camera switches.");
            double frame = number.doubleValue();
            if (!Double.isFinite(frame) || frame != Math.rint(frame) || frame <= previous || frame > RouteShot.FRAMES)
                throw new IllegalArgumentException("Use distinct, increasing whole Blender frames from 2 through "+RouteShot.FRAMES+".");
            previous = (int)frame;
            markers.put(new JSONObject().put("frame",previous-1).put("angle",cuts.getJSONObject(i+1).getString("angle")));
        }
        if (cuts.similar(markers)) throw new IllegalArgumentException("Move at least one camera switch before verifying.");
        return new JSONObject().put("angles",sequence.getJSONArray("angles")).put("cuts",markers);
    }

    private static RouteCameraSequence bind(JSONArray angles,JSONArray cuts,Map<String,RouteCameraTrack> tracks) {
        var frameAngles=new ArrayList<String>(RouteShot.FRAMES);
        var effective=new ArrayList<RouteCameraTrack.Sample>(RouteShot.FRAMES);
        int cut=0;
        for (int frame=0;frame<RouteShot.FRAMES;frame++) {
            if (cut+1<cuts.length() && cuts.getJSONObject(cut+1).getInt("frame")==frame) cut++;
            String angle=cuts.getJSONObject(cut).getString("angle");
            frameAngles.add(angle);
            effective.add(tracks.get(angle).frames().get(frame));
        }
        return new RouteCameraSequence(new JSONObject().put("angles",angles).put("cuts",cuts),
                new RouteCameraTrack(List.copyOf(effective)),List.copyOf(frameAngles));
    }
}
