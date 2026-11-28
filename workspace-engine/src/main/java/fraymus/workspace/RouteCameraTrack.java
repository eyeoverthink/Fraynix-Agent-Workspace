package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

import static fraymus.workspace.ObserverGeometry.*;

/** Validates the exact per-frame camera poses evaluated by Blender. */
record RouteCameraTrack(List<Sample> frames) {
    record Sample(double[] position, double[] forward, double[] right, double[] up, double fov) {}

    static RouteCameraTrack read(JSONArray input) {
        if (input==null) return null;
        if (input.length()!=RouteShot.FRAMES)
            throw new IllegalArgumentException("A sampled cut needs one camera pose per shot frame.");
        var frames=new ArrayList<Sample>(RouteShot.FRAMES);
        for (int i=0;i<input.length();i++) {
            var row=input.getJSONObject(i);
            SpatialScene.keys(row,"frame","positionM","forward","right","up","fovDeg");
            if (SpatialScene.number(row,"frame",i,i)!=i) throw new IllegalArgumentException("Camera frames are out of order.");
            var position=SpatialScene.vector(row.getJSONArray("positionM"),40);
            var forward=axis(row,"forward");
            var right=axis(row,"right");
            var up=axis(row,"up");
            double alignment=dot(forward,right);
            if (Math.abs(alignment)>2e-5 || Math.abs(dot(forward,up))>2e-5 || Math.abs(dot(right,up))>2e-5)
                throw new IllegalArgumentException("Camera axes must be orthogonal.");
            right=unit(sub(right,mul(forward,alignment)));
            var cameraUp=new double[]{right[1]*forward[2]-right[2]*forward[1],
                    right[2]*forward[0]-right[0]*forward[2],right[0]*forward[1]-right[1]*forward[0]};
            if (dot(up,cameraUp)<.99998) throw new IllegalArgumentException("Camera axes must have the verified handedness.");
            frames.add(new Sample(position,forward,right,cameraUp,SpatialScene.number(row,"fovDeg",25,80)));
        }
        return new RouteCameraTrack(List.copyOf(frames));
    }

    static JSONArray portable(JSONArray frames) {
        read(frames);
        var result=new JSONArray();
        for (Object raw : frames) {
            var row=(JSONObject)raw;
            var copy=new JSONObject().put("frame",row.getInt("frame")).put("fovDeg",row.getDouble("fovDeg"));
            for (String key : List.of("positionM","forward","right","up")) {
                var axes=new JSONArray();
                for (Object value : row.getJSONArray(key)) {
                    double component=((Number)value).doubleValue();
                    axes.put(component==0?0.0:component);
                }
                copy.put(key,axes);
            }
            result.put(copy);
        }
        return result;
    }

    private static double[] axis(JSONObject row,String key) {
        var value=SpatialScene.vector(row.getJSONArray(key),1.0001);
        if (Math.abs(norm(value)-1)>2e-5) throw new IllegalArgumentException("Camera axes must be unit vectors.");
        return unit(value);
    }
}
