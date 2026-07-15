package nisargpatel.deadreckoning.navigation;

import org.junit.Test;
import org.osmdroid.util.GeoPoint;

import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;

import nisargpatel.deadreckoning.model.Branch;
import nisargpatel.deadreckoning.model.DecisionPoint;
import nisargpatel.deadreckoning.model.JunctionType;
import nisargpatel.deadreckoning.model.RouteStatus;
import nisargpatel.deadreckoning.util.GeoPathUtils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class NavigationEngineTest {

    @Test
    public void snapToRouteKeepsPointOnRoute() {
        NavigationEngine engine = new NavigationEngine();
        List<GeoPoint> route = Arrays.asList(
                new GeoPoint(49.0, -123.0),
                new GeoPoint(49.0, -122.999),
                new GeoPoint(49.0, -122.998)
        );

        NavigationLocation location = new NavigationLocation(49.00001, -122.9995, 5f, null, System.currentTimeMillis(), false);
        GuidanceResult result = engine.evaluate(route, location, null, new NavigationState());

        assertEquals(RouteStatus.ON_ROUTE, result.getRouteStatus());
        assertTrue(result.getDistanceToRouteMeters() < 20.0);
    }

    @Test
    public void interpolateRouteAddsMidpoints() {
        List<GeoPoint> route = Arrays.asList(
                new GeoPoint(49.0, -123.0),
                new GeoPoint(49.0, -122.999)
        );

        List<GeoPoint> interpolated = GeoPathUtils.interpolateRoute(route, 10.0);

        assertTrue(interpolated.size() >= 2);
        assertEquals(route.get(0).getLatitude(), interpolated.get(0).getLatitude(), 0.000001);
        assertEquals(route.get(1).getLongitude(), interpolated.get(interpolated.size() - 1).getLongitude(), 0.000001);
    }

    @Test
    public void signedAngleDeltaUsesNegativeForLeft() {
        assertTrue(GeoPathUtils.signedAngleDelta(270.0, 0.0) < 0);
        assertTrue(GeoPathUtils.signedAngleDelta(90.0, 0.0) > 0);
    }

    @Test
    public void forwardLeftTurnUsesOutgoingBearing() {
        NavigationEngine engine = new NavigationEngine();
        NavigationState state = new NavigationState();
        List<GeoPoint> route = Arrays.asList(
                new GeoPoint(49.0000, -123.0000),
                new GeoPoint(49.0010, -123.0000),
                new GeoPoint(49.0010, -123.0010)
        );

        DecisionPoint junction = createDecisionPoint("junction-left", 111.0,
                branch("north", 0.0),
                branch("west", 270.0),
                branch("east", 90.0));
        junction.setJunctionType(JunctionType.Y_JUNCTION);

        engine.evaluate(route,
                new NavigationLocation(49.0008, -123.0000, 5f, 0.0, System.currentTimeMillis(), true),
                Arrays.asList(junction),
                state);

        GuidanceResult result = engine.evaluate(route,
                new NavigationLocation(49.00095, -123.0000, 5f, 270.0, System.currentTimeMillis(), true),
                Arrays.asList(junction),
                state);

        assertTrue(result.getInstruction().contains("left"));
        assertTrue(result.getDebugSummary().contains("Outgoing bearing: 270°"));
    }

    @Test
    public void forwardRightTurnUsesOutgoingBearing() {
        NavigationEngine engine = new NavigationEngine();
        NavigationState state = new NavigationState();
        List<GeoPoint> route = Arrays.asList(
                new GeoPoint(49.0000, -123.0000),
                new GeoPoint(49.0010, -123.0000),
                new GeoPoint(49.0010, -122.9990)
        );

        DecisionPoint junction = createDecisionPoint("junction-right", 111.0,
                branch("north", 0.0),
                branch("east", 90.0),
                branch("west", 270.0));
        junction.setJunctionType(JunctionType.Y_JUNCTION);

        engine.evaluate(route,
                new NavigationLocation(49.0008, -123.0000, 5f, 0.0, System.currentTimeMillis(), true),
                Arrays.asList(junction),
                state);

        GuidanceResult result = engine.evaluate(route,
                new NavigationLocation(49.00095, -123.0000, 5f, 90.0, System.currentTimeMillis(), true),
                Arrays.asList(junction),
                state);

        assertTrue(result.getInstruction().contains("right"));
        assertTrue(result.getDebugSummary().contains("Outgoing bearing: 90°"));
    }

    @Test
    public void firstSampleAtJunctionWaitsForMovementHistory() {
        NavigationEngine engine = new NavigationEngine();
        NavigationState state = new NavigationState();
        List<GeoPoint> route = Arrays.asList(
                new GeoPoint(49.0000, -123.0000),
                new GeoPoint(49.0010, -123.0000),
                new GeoPoint(49.0010, -123.0010)
        );

        DecisionPoint junction = createDecisionPoint("junction", 111.0,
                branch("north", 0.0),
                branch("west", 270.0),
                branch("east", 90.0));
        junction.setJunctionType(JunctionType.Y_JUNCTION);

        GuidanceResult result = engine.evaluate(route,
                new NavigationLocation(49.00095, -123.0000, 5f, 0.0, System.currentTimeMillis(), true),
                Arrays.asList(junction),
                state);

        assertTrue(result.getInstruction().contains("Follow the saved route"));
        assertTrue(result.getDebugSummary().contains("insufficient movement history"));
    }

    @Test
    public void secondSimulationSampleWithSmallDeltaStillGuides() {
        NavigationEngine engine = new NavigationEngine();
        NavigationState state = new NavigationState();
        state.setSampleCount(1);
        state.setLastRouteDistanceMeters(100.0);
        List<GeoPoint> route = Arrays.asList(
                new GeoPoint(0.0000, 0.0000),
                new GeoPoint(0.0010, 0.0000),
                new GeoPoint(0.0018, 0.0007)
        );

        DecisionPoint junction = createDecisionPoint("junction-small-step", 111.0,
                branch("north", 0.0),
                branch("east", 90.0),
                branch("west", 270.0));
        junction.setJunctionType(JunctionType.Y_JUNCTION);

        GuidanceResult result = engine.evaluate(route,
                new NavigationLocation(0.000895, 0.000000, 5f, 0.0, System.currentTimeMillis(), true),
                Arrays.asList(junction),
                state);

        assertTrue(result.getInstruction().contains("right"));
        assertTrue(result.getDebugSummary().contains("Movement history: yes"));
        assertTrue(result.getDebugSummary().contains("Fallback reason: confident"));
    }

    @Test
    public void uncertainThreeWayJunctionStillUsesConfidentBranch() {
        NavigationEngine engine = new NavigationEngine();
        NavigationState state = new NavigationState();
        state.setSampleCount(1);
        state.setLastRouteDistanceMeters(100.0);
        List<GeoPoint> route = Arrays.asList(
                new GeoPoint(0.0000, 0.0000),
                new GeoPoint(0.0010, 0.0000),
                new GeoPoint(0.0018, 0.0007)
        );

        DecisionPoint junction = createDecisionPoint("junction-uncertain", 111.0,
                branch("north", 0.0),
                branch("east", 90.0),
                branch("west", 270.0));
        junction.setJunctionType(JunctionType.THREE_WAY);
        junction.setUncertain(true);

        GuidanceResult result = engine.evaluate(route,
                new NavigationLocation(0.000895, 0.000000, 5f, 0.0, System.currentTimeMillis(), true),
                Arrays.asList(junction),
                state);

        assertTrue(result.getInstruction().contains("right"));
        assertTrue(result.getDebugSummary().contains("Threshold: 50°"));
        assertTrue(result.getDebugSummary().contains("Nearest branch difference:"));
    }

    private static DecisionPoint createDecisionPoint(String id, double distance, Branch... branches) {
        DecisionPoint point = new DecisionPoint();
        point.setId(id);
        point.setPassId(id + ":1");
        point.setDistanceAlongRouteMeters(distance);
        point.setBranches(new ArrayList<>(Arrays.asList(branches)));
        point.setUncertain(false);
        return point;
    }

    private static Branch branch(String nodeId, double bearing) {
        Branch branch = new Branch(nodeId, bearing, null);
        return branch;
    }
}
