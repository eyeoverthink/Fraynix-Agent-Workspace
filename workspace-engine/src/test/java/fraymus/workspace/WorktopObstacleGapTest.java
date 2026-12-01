package fraymus.workspace;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;

public class WorktopObstacleGapTest {
    private static final double[] UNIT = {1, 1, 1};
    private static final double[] ZERO = {0, 0, 0};
    private static final double[] UPRIGHT = {0, 0, 0, 1};

    @Test public void diagonalGapExcludesSupportFigureAndTheAssemblyItself() {
        var result = measure(box("top", ZERO, UNIT, UPRIGHT),
                box("floor", ZERO, UNIT, UPRIGHT),
                box(SpatialHumanScale.FIGURE, ZERO, UNIT, UPRIGHT),
                box("diagonal", new double[]{1.3, 1.4, 0}, UNIT, UPRIGHT));
        assertEquals(.499, result.getDouble("lowerBoundM"), 1e-8);
        assertEquals("diagonal", result.getString("obstacleId"));
        assertEquals("top", result.getString("partId"));
    }

    @Test public void aRotatedRailCanClearDespiteOverlappingWorldAxisEnvelopes() {
        var rail = box("rail", new double[]{0, 1.25, 0}, new double[]{4, .1, 1},
                new double[]{0, 0, 1.0002*Math.sin(Math.PI/8), 1.0002*Math.cos(Math.PI/8)});
        var result = measure(box("top", ZERO, UNIT, UPRIGHT), rail);
        assertEquals(.126, result.getDouble("lowerBoundM"), 1e-8);
        assertEquals("rail", result.getString("obstacleLabel"));
    }

    @Test public void touchingDoesNotClaimPositiveExtraClearance() {
        var result = measure(box("top", ZERO, UNIT, UPRIGHT),
                box("abutment", new double[]{1, 0, 0}, UNIT, UPRIGHT));
        assertEquals(0, result.getDouble("lowerBoundM"), 0);
    }

    private static JSONObject measure(JSONObject... boxes) {
        return WorktopObstacleGap.measure(new JSONObject().put("objects", new JSONArray(List.of(boxes))), List.of("top"));
    }

    private static JSONObject box(String name, double[] position, double[] size, double[] rotation) {
        return new JSONObject().put("sourceId", name).put("label", name)
                .put("position", new JSONArray(position)).put("size", new JSONArray(size)).put("rotation", new JSONArray(rotation));
    }
}
