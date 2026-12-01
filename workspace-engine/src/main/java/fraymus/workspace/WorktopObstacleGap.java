package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Set;

import static fraymus.workspace.ObserverGeometry.dot;
import static fraymus.workspace.ObserverGeometry.norm;
import static fraymus.workspace.ObserverGeometry.rotate;
import static fraymus.workspace.ObserverGeometry.sub;
import static fraymus.workspace.ObserverGeometry.v;

/** Conservative clearance between the verified worktop assembly and the authored box colliders. */
final class WorktopObstacleGap {
    private static final double[][] BASIS = {{1, 0, 0}, {0, 1, 0}, {0, 0, 1}};
    private static final double EPS = 1e-8;

    private WorktopObstacleGap() {}

    static JSONObject measure(JSONObject scene, List<String> partIds) {
        var excluded = Set.of("floor", SpatialHumanScale.FIGURE);
        var parts = partIds.stream().map(id -> Box.from(HumanScaleRevision.object(scene, id))).toList();
        double minimum = Double.POSITIVE_INFINITY;
        Box witnessPart = null;
        Box witnessObstacle = null;
        for (Object raw : scene.getJSONArray("objects")) {
            var body = (JSONObject) raw;
            String id = body.getString("sourceId");
            if (excluded.contains(id) || partIds.contains(id)) continue;
            var obstacle = Box.from(body);
            for (var part : parts) {
                double gap = part.lowerBound(obstacle);
                if (gap < minimum) {
                    minimum = gap;
                    witnessPart = part;
                    witnessObstacle = obstacle;
                }
            }
        }
        if (witnessObstacle == null) throw new IllegalStateException("The verified doorway has no enclosing colliders.");
        // Report whole millimetres rounded down, with a small allowance for floating-point error.
        var metres = BigDecimal.valueOf(Math.max(0, minimum - EPS)).setScale(3, RoundingMode.DOWN);
        return new JSONObject().put("lowerBoundM", metres)
                .put("partId", witnessPart.id()).put("partLabel", witnessPart.label())
                .put("obstacleId", witnessObstacle.id()).put("obstacleLabel", witnessObstacle.label());
    }

    private record Box(String id, String label, double[] centre, double[] size, double[][] axes) {
        static Box from(JSONObject body) {
            var source = body.getJSONArray("rotation");
            double squaredLength = 0;
            for (int i = 0; i < 4; i++) squaredLength += source.getDouble(i) * source.getDouble(i);
            double length = Math.sqrt(squaredLength);
            var rotation = new JSONArray();
            for (int i = 0; i < 4; i++) rotation.put(source.getDouble(i) / length);
            var axes = new double[BASIS.length][];
            for (int i = 0; i < axes.length; i++) axes[i] = rotate(BASIS[i], rotation, false);
            return new Box(body.getString("sourceId"), body.getString("label"),
                    v(body.getJSONArray("position")), v(body.getJSONArray("size")), axes);
        }

        double lowerBound(Box other) {
            var delta = sub(other.centre(), centre);
            double gap = Math.max(envelopeGap(other, delta, axes), envelopeGap(other, delta, other.axes()));
            // Edge-cross axes can prove separation even when both projected box envelopes overlap.
            for (var a : axes) for (var b : other.axes()) {
                double[] cross = {a[1]*b[2]-a[2]*b[1], a[2]*b[0]-a[0]*b[2], a[0]*b[1]-a[1]*b[0]};
                double length = norm(cross);
                if (length <= EPS) continue;
                for (int i = 0; i < cross.length; i++) cross[i] /= length;
                gap = Math.max(gap, gapOn(other, delta, cross));
            }
            return gap;
        }

        private double envelopeGap(Box other, double[] delta, double[][] basis) {
            double squares = 0;
            for (var axis : basis) {
                double gap = Math.max(0, gapOn(other, delta, axis));
                squares += gap * gap;
            }
            return Math.sqrt(squares);
        }

        private double gapOn(Box other, double[] delta, double[] axis) {
            return Math.abs(dot(delta, axis)) - radius(axis) - other.radius(axis);
        }

        private double radius(double[] axis) {
            return (size[0]*Math.abs(dot(axes[0], axis)) + size[1]*Math.abs(dot(axes[1], axis)) +
                    size[2]*Math.abs(dot(axes[2], axis))) / 2;
        }
    }
}
