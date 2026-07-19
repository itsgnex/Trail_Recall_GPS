package nisargpatel.deadreckoning.storage;

import org.junit.Test;
import org.osmdroid.util.GeoPoint;

import java.util.Arrays;
import java.util.List;

import nisargpatel.deadreckoning.model.DecisionPoint;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class OsmJunctionDetectorTest {

    @Test
    public void detectDecisionPointsDedupesBranchesAcrossNorthWraparound() {
        String rawJson = "{"
                + "\"elements\":["
                + node(1, 0.0010, 0.0000) + ","
                + node(2, 0.0020, -0.00002) + ","
                + node(3, 0.0020, 0.00002) + ","
                + node(4, 0.0010, -0.0010) + ","
                + node(5, 0.0010, 0.0010) + ","
                + way(10, "[1,2]", "\"highway\":\"footway\"") + ","
                + way(11, "[1,3]", "\"highway\":\"footway\"") + ","
                + way(12, "[1,4]", "\"highway\":\"footway\"") + ","
                + way(13, "[1,5]", "\"highway\":\"footway\"")
                + "]}";

        List<GeoPoint> route = Arrays.asList(
                new GeoPoint(0.0000, 0.0000),
                new GeoPoint(0.0030, 0.0000)
        );

        List<DecisionPoint> points = OsmJunctionDetector.detectDecisionPoints(route, rawJson);

        assertEquals(1, points.size());
        assertEquals(3, points.get(0).getBranches().size());
    }

    @Test
    public void parseGraphSkipsAreaWaysAndPrivateFootAccess() {
        String rawJson = "{"
                + "\"elements\":["
                + node(1, 0.0, 0.0) + ","
                + node(2, 0.0, 0.0010) + ","
                + node(3, 0.0010, 0.0) + ","
                + way(10, "[1,2]", "\"highway\":\"pedestrian\",\"area\":\"yes\"") + ","
                + way(11, "[1,3]", "\"highway\":\"path\",\"foot\":\"private\"")
                + "]}";

        assertTrue(OsmJunctionDetector.parseGraph(rawJson).getEdges().isEmpty());
    }

    @Test
    public void corruptOverpassJsonReturnsEmptyGraph() {
        assertTrue(OsmJunctionDetector.parseGraph("{not-json").getNodes().isEmpty());
    }

    private static String node(long id, double lat, double lon) {
        return "{\"type\":\"node\",\"id\":" + id + ",\"lat\":" + lat + ",\"lon\":" + lon + "}";
    }

    private static String way(long id, String nodes, String tags) {
        return "{\"type\":\"way\",\"id\":" + id + ",\"nodes\":" + nodes + ",\"tags\":{" + tags + "}}";
    }
}
