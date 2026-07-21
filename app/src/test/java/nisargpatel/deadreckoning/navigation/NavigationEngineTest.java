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
import static org.junit.Assert.assertFalse;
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
        assertTrue(result.getDebugSummary().contains("Outgoing bearing:"));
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
        assertTrue(result.getDebugSummary().contains("Outgoing bearing:"));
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
        assertTrue(result.getDebugSummary().contains("direction threshold reached"));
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

    @Test
    public void junctionWarningOccursBeforeDirectionInstruction() {
        NavigationEngine engine = new NavigationEngine();
        NavigationState state = new NavigationState();
        state.setSampleCount(1);
        List<GeoPoint> route = Arrays.asList(
                new GeoPoint(0.0000, 0.0000),
                new GeoPoint(0.0010, 0.0000),
                new GeoPoint(0.0010, 0.0010)
        );
        DecisionPoint junction = createDecisionPoint("junction-warning", 111.0,
                branch("north", 0.0),
                branch("east", 90.0),
                branch("west", 270.0));
        junction.setJunctionType(JunctionType.Y_JUNCTION);

        GuidanceResult warning = engine.evaluate(route,
                new NavigationLocation(0.00035, 0.0000, 5f, 0.0, System.currentTimeMillis(), true),
                Arrays.asList(junction),
                state);
        GuidanceResult direction = engine.evaluate(route,
                new NavigationLocation(0.00085, 0.0000, 5f, 0.0, System.currentTimeMillis(), true),
                Arrays.asList(junction),
                state);

        assertEquals("warning", warning.getSpeechKind());
        assertTrue(warning.getSpeechText().contains("Decision point ahead"));
        assertEquals("direction", direction.getSpeechKind());
        assertTrue(direction.getSpeechText().contains("right"));
        assertTrue(direction.getDistanceToNextDecisionPointMeters() > NavigationEngine.JUNCTION_PASSED_MARGIN_METERS);
    }

    @Test
    public void passedJunctionNeverSpeaksLateDirection() {
        NavigationEngine engine = new NavigationEngine();
        NavigationState state = new NavigationState();
        state.setSampleCount(1);
        List<GeoPoint> route = Arrays.asList(
                new GeoPoint(0.0000, 0.0000),
                new GeoPoint(0.0010, 0.0000),
                new GeoPoint(0.0010, 0.0010)
        );
        DecisionPoint junction = createDecisionPoint("junction-passed", 111.0,
                branch("north", 0.0),
                branch("east", 90.0),
                branch("west", 270.0));
        junction.setJunctionType(JunctionType.Y_JUNCTION);

        GuidanceResult result = engine.evaluate(route,
                new NavigationLocation(0.00105, 0.00003, 5f, 90.0, System.currentTimeMillis(), true),
                Arrays.asList(junction),
                state);

        assertTrue(result.getSpeechText() == null || !result.getSpeechText().toLowerCase().contains("right"));
        assertTrue(result.isJunctionPassed() || result.getNextDecisionPoint() == null);
    }

    @Test
    public void eachJunctionMessageIsSpokenOnceUntilRestart() {
        NavigationEngine engine = new NavigationEngine();
        NavigationState state = new NavigationState();
        state.setSampleCount(1);
        List<GeoPoint> route = Arrays.asList(
                new GeoPoint(0.0000, 0.0000),
                new GeoPoint(0.0010, 0.0000),
                new GeoPoint(0.0010, 0.0010)
        );
        DecisionPoint junction = createDecisionPoint("junction-once", 111.0,
                branch("north", 0.0),
                branch("east", 90.0),
                branch("west", 270.0));
        junction.setJunctionType(JunctionType.Y_JUNCTION);

        GuidanceResult first = engine.evaluate(route,
                new NavigationLocation(0.00085, 0.0000, 5f, 0.0, System.currentTimeMillis(), true),
                Arrays.asList(junction),
                state);
        GuidanceResult duplicate = engine.evaluate(route,
                new NavigationLocation(0.00086, 0.0000, 5f, 0.0, System.currentTimeMillis(), true),
                Arrays.asList(junction),
                state);
        GuidanceResult afterRestart = engine.evaluate(route,
                new NavigationLocation(0.00085, 0.0000, 5f, 0.0, System.currentTimeMillis(), true),
                Arrays.asList(junction),
                new NavigationState());

        assertEquals("direction", first.getSpeechKind());
        assertEquals(null, duplicate.getSpeechText());
        assertTrue(afterRestart.getSpeechText() != null);
    }

    @Test
    public void samePhysicalJunctionWithDifferentPassIdsSpeaksSeparately() {
        NavigationEngine engine = new NavigationEngine();
        NavigationState state = new NavigationState();
        state.setSampleCount(1);
        List<GeoPoint> route = Arrays.asList(
                new GeoPoint(0.0000, 0.0000),
                new GeoPoint(0.0010, 0.0000),
                new GeoPoint(0.0020, 0.0000),
                new GeoPoint(0.0030, 0.0000)
        );
        DecisionPoint firstPass = createDecisionPoint("same-osm", 111.0,
                branch("north", 0.0),
                branch("east", 90.0),
                branch("west", 270.0));
        firstPass.setPassId("same-osm:111");
        firstPass.setJunctionType(JunctionType.Y_JUNCTION);
        DecisionPoint secondPass = createDecisionPoint("same-osm", 300.0,
                branch("north", 0.0),
                branch("east", 90.0),
                branch("west", 270.0));
        secondPass.setPassId("same-osm:300");
        secondPass.setJunctionType(JunctionType.Y_JUNCTION);

        GuidanceResult first = engine.evaluate(route,
                new NavigationLocation(0.00085, 0.0000, 5f, 0.0, System.currentTimeMillis(), true),
                Arrays.asList(firstPass, secondPass),
                state);
        GuidanceResult second = engine.evaluate(route,
                new NavigationLocation(0.00255, 0.0000, 5f, 0.0, System.currentTimeMillis(), true),
                Arrays.asList(firstPass, secondPass),
                state);

        assertEquals("direction", first.getSpeechKind());
        assertEquals("direction", second.getSpeechKind());
    }

    @Test
    public void outboundDoesNotArriveAtStart() {
        NavigationEngine engine = new NavigationEngine();
        List<GeoPoint> route = Arrays.asList(
                new GeoPoint(0.0000, 0.0000),
                new GeoPoint(0.0000, 0.0010)
        );

        GuidanceResult result = engine.evaluate(route,
                navLocation(route.get(0)),
                null,
                new NavigationState());

        assertEquals(RouteStatus.ON_ROUTE, result.getRouteStatus());
    }

    @Test
    public void outboundArrivesAtDestination() {
        NavigationEngine engine = new NavigationEngine();
        List<GeoPoint> route = Arrays.asList(
                new GeoPoint(0.0000, 0.0000),
                new GeoPoint(0.0000, 0.0010)
        );

        GuidanceResult result = engine.evaluate(route,
                navLocation(route.get(route.size() - 1)),
                null,
                new NavigationState());

        assertEquals(RouteStatus.ARRIVED, result.getRouteStatus());
    }

    @Test
    public void returnDoesNotArriveAtDestination() {
        NavigationEngine engine = new NavigationEngine();
        GeoPoint start = new GeoPoint(0.0000, 0.0000);
        GeoPoint destination = new GeoPoint(0.0000, 0.0010);
        List<GeoPoint> returnRoute = Arrays.asList(destination, start);

        GuidanceResult result = engine.evaluate(returnRoute,
                navLocation(destination),
                null,
                new NavigationState());

        assertEquals(RouteStatus.ON_ROUTE, result.getRouteStatus());
    }

    @Test
    public void returnArrivesAtStart() {
        NavigationEngine engine = new NavigationEngine();
        GeoPoint start = new GeoPoint(0.0000, 0.0000);
        GeoPoint destination = new GeoPoint(0.0000, 0.0010);
        List<GeoPoint> returnRoute = Arrays.asList(destination, start);

        GuidanceResult result = engine.evaluate(returnRoute,
                navLocation(start),
                null,
                new NavigationState());

        assertEquals(RouteStatus.ARRIVED, result.getRouteStatus());
    }

    @Test
    public void realGpsAndSimulationUseSameReturnArrivalEvaluation() {
        NavigationEngine engine = new NavigationEngine();
        GeoPoint start = new GeoPoint(0.0000, 0.0000);
        GeoPoint destination = new GeoPoint(0.0000, 0.0010);
        List<GeoPoint> returnRoute = Arrays.asList(destination, start);

        GuidanceResult simulated = engine.evaluate(returnRoute,
                new NavigationLocation(start.getLatitude(), start.getLongitude(), 3f, 180.0, System.currentTimeMillis(), true),
                null,
                new NavigationState());
        GuidanceResult realGps = engine.evaluate(returnRoute,
                new NavigationLocation(start.getLatitude(), start.getLongitude(), 3f, 180.0, System.currentTimeMillis(), false),
                null,
                new NavigationState());

        assertEquals(simulated.getRouteStatus(), realGps.getRouteStatus());
        assertEquals(simulated.getRouteProgressMeters(), realGps.getRouteProgressMeters(), 0.001);
    }

    @Test
    public void nearbyStartAndDestinationStillUseRemainingDistance() {
        NavigationEngine engine = new NavigationEngine();
        List<GeoPoint> route = Arrays.asList(
                new GeoPoint(0.0000, 0.0000),
                new GeoPoint(0.0000, 0.00012)
        );

        GuidanceResult atStart = engine.evaluate(route,
                navLocation(route.get(0)),
                null,
                new NavigationState());
        GuidanceResult atDestination = engine.evaluate(route,
                navLocation(route.get(route.size() - 1)),
                null,
                new NavigationState());

        assertEquals(RouteStatus.ON_ROUTE, atStart.getRouteStatus());
        assertEquals(RouteStatus.ARRIVED, atDestination.getRouteStatus());
    }

    @Test
    public void simulationRestartPreservesOutboundDirection() {
        NavigationEngine engine = new NavigationEngine();
        List<GeoPoint> outboundRoute = Arrays.asList(
                new GeoPoint(0.0000, 0.0000),
                new GeoPoint(0.0000, 0.0010)
        );

        GuidanceResult restartedAtStart = engine.evaluate(outboundRoute,
                navLocation(outboundRoute.get(0)),
                null,
                new NavigationState());
        GuidanceResult restartedAtDestination = engine.evaluate(outboundRoute,
                navLocation(outboundRoute.get(outboundRoute.size() - 1)),
                null,
                new NavigationState());

        assertEquals(RouteStatus.ON_ROUTE, restartedAtStart.getRouteStatus());
        assertEquals(RouteStatus.ARRIVED, restartedAtDestination.getRouteStatus());
    }

    @Test
    public void wideCurvedApproachThenLeftBranchUsesLookbackLookaheadGeometry() {
        NavigationEngine engine = new NavigationEngine();
        NavigationState state = new NavigationState();
        state.setSampleCount(1);
        List<GeoPoint> route = Arrays.asList(
                new GeoPoint(0.00000, 0.00000),
                new GeoPoint(0.00030, 0.00000),
                new GeoPoint(0.00030, -0.00003),
                new GeoPoint(0.00030, -0.00008),
                new GeoPoint(0.00030, -0.00025)
        );
        double junctionDistance = routeDistance(route.subList(0, 4));
        DecisionPoint junction = createDecisionPoint("curve-left", junctionDistance,
                branch("incoming", 90.0),
                branch("left", 270.0),
                branch("right", 90.0));
        junction.setJunctionType(JunctionType.Y_JUNCTION);

        GuidanceResult result = engine.evaluate(route,
                new NavigationLocation(0.00030, -0.00003, 5f, 270.0, System.currentTimeMillis(), false),
                Arrays.asList(junction),
                state);

        assertTrue(result.getInstruction().contains("left"));
        assertTrue(NavigationEngine.turnGeometry(route, junctionDistance).signedTurnAngleDegrees <= -NavigationEngine.TURN_DIRECTION_THRESHOLD_DEGREES);
    }

    @Test
    public void wideCurvedApproachThenRightBranchUsesLookbackLookaheadGeometry() {
        NavigationEngine engine = new NavigationEngine();
        NavigationState state = new NavigationState();
        state.setSampleCount(1);
        List<GeoPoint> route = Arrays.asList(
                new GeoPoint(0.00000, 0.00000),
                new GeoPoint(0.00030, 0.00000),
                new GeoPoint(0.00030, 0.00003),
                new GeoPoint(0.00030, 0.00008),
                new GeoPoint(0.00030, 0.00025)
        );
        double junctionDistance = routeDistance(route.subList(0, 4));
        DecisionPoint junction = createDecisionPoint("curve-right", junctionDistance,
                branch("incoming", 270.0),
                branch("right", 90.0),
                branch("left", 270.0));
        junction.setJunctionType(JunctionType.Y_JUNCTION);

        GuidanceResult result = engine.evaluate(route,
                new NavigationLocation(0.00030, 0.00003, 5f, 90.0, System.currentTimeMillis(), false),
                Arrays.asList(junction),
                state);

        assertTrue(result.getInstruction().contains("right"));
        assertTrue(NavigationEngine.turnGeometry(route, junctionDistance).signedTurnAngleDegrees >= NavigationEngine.TURN_DIRECTION_THRESHOLD_DEGREES);
    }

    @Test
    public void normalCurveWithoutDecisionPointDoesNotCreateJunction() {
        NavigationEngine engine = new NavigationEngine();
        List<GeoPoint> route = Arrays.asList(
                new GeoPoint(0.00000, 0.00000),
                new GeoPoint(0.00020, 0.00000),
                new GeoPoint(0.00025, 0.00005),
                new GeoPoint(0.00025, 0.00020)
        );

        GuidanceResult result = engine.evaluate(route,
                new NavigationLocation(0.00024, 0.00004, 5f, 45.0, System.currentTimeMillis(), false),
                null,
                new NavigationState());

        assertEquals(null, result.getNextDecisionPoint());
    }

    @Test
    public void turnGeometryIgnoresCurrentUserHeadingForRealAndSimulation() {
        NavigationEngine engine = new NavigationEngine();
        NavigationState realState = new NavigationState();
        NavigationState simulatedState = new NavigationState();
        realState.setSampleCount(1);
        simulatedState.setSampleCount(1);
        List<GeoPoint> route = Arrays.asList(
                new GeoPoint(0.00000, 0.00000),
                new GeoPoint(0.00030, 0.00000),
                new GeoPoint(0.00030, -0.00003),
                new GeoPoint(0.00030, -0.00008),
                new GeoPoint(0.00030, -0.00025)
        );
        double junctionDistance = routeDistance(route.subList(0, 4));
        DecisionPoint junction = createDecisionPoint("geometry-shared", junctionDistance,
                branch("incoming", 90.0),
                branch("left", 270.0),
                branch("right", 90.0));
        junction.setJunctionType(JunctionType.Y_JUNCTION);

        GuidanceResult real = engine.evaluate(route,
                new NavigationLocation(0.00030, -0.00003, 5f, 0.0, System.currentTimeMillis(), false),
                Arrays.asList(junction),
                realState);
        GuidanceResult simulated = engine.evaluate(route,
                new NavigationLocation(0.00030, -0.00003, 5f, 180.0, System.currentTimeMillis(), true),
                Arrays.asList(junction),
                simulatedState);

        assertEquals(real.getTurnDeltaDegrees(), simulated.getTurnDeltaDegrees());
        assertTrue(real.getInstruction().contains("left"));
        assertTrue(simulated.getInstruction().contains("left"));
    }

    @Test
    public void explicitReturnChoiceSuppressesAutomaticTurnAndPassedState() {
        NavigationEngine engine = new NavigationEngine();
        NavigationState state = new NavigationState();
        state.setRequireExplicitDecisionChoice(true);
        state.setSampleCount(1);
        List<GeoPoint> route = Arrays.asList(
                new GeoPoint(0.0000, 0.0000),
                new GeoPoint(0.0010, 0.0000),
                new GeoPoint(0.0010, 0.0010));
        DecisionPoint junction = createDecisionPoint("choice", 111.0,
                branch("incoming", 180.0), branch("saved", 90.0), branch("alternate", 270.0));

        GuidanceResult result = engine.evaluate(route,
                new NavigationLocation(0.0010, 0.00003, 5f, 90.0, System.currentTimeMillis(), false),
                Arrays.asList(junction), state);

        assertEquals(null, result.getSpeechText());
        assertFalse(state.hasPassed(junction.getPassId()));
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

    private static NavigationLocation navLocation(GeoPoint point) {
        return new NavigationLocation(point.getLatitude(), point.getLongitude(), 5f, null, System.currentTimeMillis(), true);
    }

    private static double routeDistance(List<GeoPoint> route) {
        double total = 0;
        for (int i = 1; i < route.size(); i++) {
            total += route.get(i - 1).distanceToAsDouble(route.get(i));
        }
        return total;
    }
}
