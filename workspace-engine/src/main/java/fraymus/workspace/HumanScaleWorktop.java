package fraymus.workspace;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import org.json.JSONObject;

/** Constrained translation of a supported worktop, its pedestal and its toolbox. */
final class HumanScaleWorktop {
    private static final String TOP = SpatialHumanScale.WORKTOP;
    private static final String BASE = "human-study-pedestal";
    private static final String BOX = "human-study-toolbox";
    private static final List<String> PARTS = List.of(TOP, BASE, BOX);
    private static final double EPS = 1e-5;

    private HumanScaleWorktop() {}

    static final class Occupied extends IllegalArgumentException {
        final String sourceId;

        Occupied(String sourceId, String label) {
            super("Relocated worktop assembly intersects " + label + ".");
            this.sourceId = sourceId;
        }
    }

    static final class OutsideFloor extends IllegalArgumentException {
        OutsideFloor() {
            super("Relocated worktop assembly must remain within the floor footprint.");
        }
    }

    static boolean isOriginalX(JSONObject scene, double x) {
        return near(x, x(scene));
    }

    static double x(JSONObject scene) {
        return coordinate(HumanScaleRevision.object(scene, TOP), 0);
    }

    static void relocate(JSONObject source, double x) {
        var top = HumanScaleRevision.object(source, TOP);
        var base = HumanScaleRevision.object(source, BASE);
        var box = HumanScaleRevision.object(source, BOX);
        var floor = HumanScaleRevision.object(source, "floor");
        double oldX = coordinate(top, 0);
        if (near(x, oldX)) throw new IllegalArgumentException("Choose a different worktop X position.");
        if (!(plain(top, true) && plain(base, true) && plain(box, false) && plain(floor, true)) ||
                !near(edge(base, 1, -1), edge(floor, 1, 1)) ||
                !near(edge(base, 1, 1), edge(top, 1, -1)) ||
                !near(edge(box, 1, -1), edge(top, 1, 1)) ||
                !within(base, top, 0) || !within(base, top, 2) ||
                !within(box, top, 0) || !within(box, top, 2))
            throw new IllegalArgumentException("Relocation needs a supported box worktop, pedestal and toolbox.");
        double delta = x - oldX;
        top.getJSONArray("position").put(0, x);
        for (var body : List.of(base, box))
            body.getJSONArray("position").put(0, coordinate(body, 0) + delta);
        if (!(within(top, floor, 0) && within(top, floor, 2) &&
                within(base, floor, 0) && within(base, floor, 2)))
            throw new OutsideFloor();
    }

    static void checkDestination(JSONObject scene, SpatialPhysics world) {
        for (String part : PARTS) {
            var body = world.bodies.get(HumanScaleRevision.object(scene, part).getString("id"));
            for (Object raw : scene.getJSONArray("objects")) {
                var other = (JSONObject) raw;
                String key = other.getString("sourceId");
                if (PARTS.contains(key) || "floor".equals(key)) continue;
                var penetrates = new boolean[1];
                world.space.pairTest(body, world.bodies.get(other.getString("id")),
                        contact -> penetrates[0] |= contact.getDistance1() < -.001f);
                if (penetrates[0])
                    throw new Occupied(key, other.getString("label"));
            }
        }
    }

    static BigDecimal floorMargin(JSONObject scene) {
        var top = HumanScaleRevision.object(scene, TOP);
        var floor = HumanScaleRevision.object(scene, "floor");
        double margin = Double.POSITIVE_INFINITY;
        for (int axis : new int[]{0, 2}) {
            margin = Math.min(margin, edge(top, axis, -1) - edge(floor, axis, -1));
            margin = Math.min(margin, edge(floor, axis, 1) - edge(top, axis, 1));
        }
        // Destination validation permits floating-point noise at the boundary.
        return BigDecimal.valueOf(Math.max(0, margin)).setScale(5, RoundingMode.HALF_UP);
    }

    static JSONObject obstacleGap(JSONObject scene) {
        return WorktopObstacleGap.measure(scene, PARTS);
    }

    private static boolean plain(JSONObject body, boolean fixed) {
        var q = body.getJSONArray("rotation");
        return !body.has("visualMesh") && near(q.getDouble(0), 0) && near(q.getDouble(1), 0) &&
                near(q.getDouble(2), 0) && near(Math.abs(q.getDouble(3)), 1) &&
                (!fixed || body.getDouble("massKg") == 0);
    }

    private static boolean within(JSONObject part, JSONObject support, int axis) {
        return edge(part, axis, -1) >= edge(support, axis, -1) - EPS &&
                edge(part, axis, 1) <= edge(support, axis, 1) + EPS;
    }

    private static boolean near(double a, double b) { return Math.abs(a - b) < EPS; }
    private static double coordinate(JSONObject body, int axis) { return body.getJSONArray("position").getDouble(axis); }
    private static double edge(JSONObject body, int axis, int direction) {
        return coordinate(body, axis) + direction * body.getJSONArray("size").getDouble(axis) / 2;
    }
}
