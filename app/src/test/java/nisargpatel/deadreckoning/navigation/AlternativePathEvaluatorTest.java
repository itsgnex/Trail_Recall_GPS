package nisargpatel.deadreckoning.navigation;

import org.junit.Test;
import org.osmdroid.util.GeoPoint;

import java.util.Arrays;
import java.util.List;

import nisargpatel.deadreckoning.model.Branch;
import nisargpatel.deadreckoning.model.DecisionPoint;
import nisargpatel.deadreckoning.model.JunctionType;
import nisargpatel.deadreckoning.model.RouteBoundingBox;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class AlternativePathEvaluatorTest {

    private final AlternativePathEvaluator evaluator = new AlternativePathEvaluator();

    @Test
    public void savedLeftAndAlternateRightUseIndependentGeometry() {
        GeoPoint incoming = point(-0.001, 0);
        GeoPoint decision = point(0, 0);
        AlternativePathEvaluator.BranchGeometry saved = evaluator.classifyBranchDirection(
                incoming, decision, point(0, -0.001));
        AlternativePathEvaluator.BranchGeometry alternate = evaluator.classifyBranchDirection(
                incoming, decision, point(0, 0.001));

        assertEquals("left", saved.direction);
        assertEquals("right", alternate.direction);
        assertTrue(saved.outgoingPoint != alternate.outgoingPoint);
        assertTrue(evaluator.branchSeparationDegrees(saved, alternate) >= 20.0);
    }

    @Test
    public void savedRightAndAlternateLeftUseIndependentGeometry() {
        GeoPoint incoming = point(-0.001, 0);
        GeoPoint decision = point(0, 0);
        AlternativePathEvaluator.BranchGeometry saved = evaluator.classifyBranchDirection(
                incoming, decision, point(0, 0.001));
        AlternativePathEvaluator.BranchGeometry alternate = evaluator.classifyBranchDirection(
                incoming, decision, point(0, -0.001));

        assertEquals("right", saved.direction);
        assertEquals("left", alternate.direction);
    }

    @Test
    public void sameOutgoingGeometryIsNotDistinct() {
        GeoPoint incoming = point(-0.001, 0);
        GeoPoint decision = point(0, 0);
        AlternativePathEvaluator.BranchGeometry saved = evaluator.classifyBranchDirection(
                incoming, decision, point(0, -0.001));
        AlternativePathEvaluator.BranchGeometry alternate = evaluator.classifyBranchDirection(
                incoming, decision, point(0, -0.001));

        assertTrue(evaluator.branchSeparationDegrees(saved, alternate)
                < AlternativePathEvaluator.MIN_BRANCH_SEPARATION_DEGREES);
    }

    @Test
    public void yJunctionRecommendedLeftAlternateRight() {
        DecisionPoint junction = junction(branch("2", 270, Branch.RelativeDirection.LEFT),
                branch("3", 90, Branch.RelativeDirection.RIGHT),
                branch("0", 180, Branch.RelativeDirection.UTURN));
        List<Branch> alternatives = evaluator.findAlternateBranches(junction, route(point(-0.001, 0), point(0, 0), point(0, -0.001)));

        assertEquals("2", evaluator.recommendedBranch(junction, route(point(-0.001, 0), point(0, 0), point(0, -0.001))).getNodeId());
        assertEquals(1, alternatives.size());
        assertEquals("right", evaluator.branchLabel(alternatives.get(0)));
    }

    @Test
    public void yJunctionRecommendedRightAlternateLeft() {
        DecisionPoint junction = junction(branch("2", 270, Branch.RelativeDirection.LEFT),
                branch("3", 90, Branch.RelativeDirection.RIGHT),
                branch("0", 180, Branch.RelativeDirection.UTURN));
        List<Branch> alternatives = evaluator.findAlternateBranches(junction, route(point(-0.001, 0), point(0, 0), point(0, 0.001)));

        assertEquals("3", evaluator.recommendedBranch(junction, route(point(-0.001, 0), point(0, 0), point(0, 0.001))).getNodeId());
        assertEquals(1, alternatives.size());
        assertEquals("left", evaluator.branchLabel(alternatives.get(0)));
    }

    @Test
    public void tJunctionAlternative() {
        DecisionPoint junction = junction(branch("2", 0, Branch.RelativeDirection.STRAIGHT),
                branch("3", 90, Branch.RelativeDirection.RIGHT),
                branch("0", 180, Branch.RelativeDirection.UTURN));

        List<Branch> alternatives = evaluator.findAlternateBranches(junction, route(point(-0.001, 0), point(0, 0), point(0.001, 0)));

        assertEquals(1, alternatives.size());
        assertEquals("right", evaluator.branchLabel(alternatives.get(0)));
    }

    @Test
    public void alternateReachesDestination() {
        List<GeoPoint> route = route(point(-0.001, 0), point(0, 0), point(0, -0.001));
        DecisionPoint junction = junction(branch("2", 270, Branch.RelativeDirection.LEFT),
                branch("3", 90, Branch.RelativeDirection.RIGHT),
                branch("0", 180, Branch.RelativeDirection.UTURN));

        AlternativePathResult result = evaluator.evaluate(junction, branch("3", 90, Branch.RelativeDirection.RIGHT),
                route.get(route.size() - 1), route, graphJson("0,1,2;1,3,5,2"), junction.getDistanceAlongRouteMeters(), NavigationMode.OUTBOUND);

        assertTrue(result.isReachesDestination());
        assertEquals(AlternativePathResult.Status.REACHES_DESTINATION, result.getStatus());
    }

    @Test
    public void alternateReconnectsLater() {
        List<GeoPoint> route = route(point(-0.001, 0), point(0, 0), point(0, -0.001), point(0, -0.002));
        DecisionPoint junction = junction(branch("2", 270, Branch.RelativeDirection.LEFT),
                branch("3", 90, Branch.RelativeDirection.RIGHT),
                branch("0", 180, Branch.RelativeDirection.UTURN));

        AlternativePathResult result = evaluator.evaluate(junction, branch("3", 90, Branch.RelativeDirection.RIGHT),
                route.get(route.size() - 1), route, graphJson("0,1,2,4;1,3,2"), junction.getDistanceAlongRouteMeters(), NavigationMode.OUTBOUND);

        assertTrue(result.isReconnectsToSavedRoute());
        assertTrue(result.getReconnectProgressMeters() > junction.getDistanceAlongRouteMeters());
    }

    @Test
    public void reconnectBehindCurrentProgressIsRejected() {
        List<GeoPoint> route = route(point(-0.001, 0), point(0, 0), point(0, -0.001));
        DecisionPoint junction = junction(branch("2", 270, Branch.RelativeDirection.LEFT),
                branch("3", 90, Branch.RelativeDirection.RIGHT),
                branch("0", 180, Branch.RelativeDirection.UTURN));

        AlternativePathResult result = evaluator.evaluate(junction, branch("3", 90, Branch.RelativeDirection.RIGHT),
                route.get(route.size() - 1), route, graphJson("1,2;1,3,0"), junction.getDistanceAlongRouteMeters(), NavigationMode.OUTBOUND);

        assertEquals(AlternativePathResult.Status.CONFIRMED_DEAD_END, result.getStatus());
    }

    @Test
    public void disconnectedAlternateIsRejected() {
        List<GeoPoint> route = route(point(-0.001, 0), point(0, 0), point(0, -0.001));
        DecisionPoint junction = junction(branch("2", 270, Branch.RelativeDirection.LEFT),
                branch("3", 90, Branch.RelativeDirection.RIGHT),
                branch("0", 180, Branch.RelativeDirection.UTURN));

        AlternativePathResult result = evaluator.evaluate(junction, branch("3", 90, Branch.RelativeDirection.RIGHT),
                route.get(route.size() - 1), route, graphJson("0,1,2;3,4"), junction.getDistanceAlongRouteMeters(), NavigationMode.OUTBOUND);

        assertEquals(AlternativePathResult.Status.INSUFFICIENT_MAP_DATA, result.getStatus());
    }

    @Test
    public void alternateImmediatelyReturnsToJunctionIsRejected() {
        List<GeoPoint> route = route(point(-0.001, 0), point(0, 0), point(0, -0.001));
        DecisionPoint junction = junction(branch("2", 270, Branch.RelativeDirection.LEFT),
                branch("3", 90, Branch.RelativeDirection.RIGHT),
                branch("0", 180, Branch.RelativeDirection.UTURN));

        AlternativePathResult result = evaluator.evaluate(junction, branch("3", 90, Branch.RelativeDirection.RIGHT),
                route.get(route.size() - 1), route, graphJson("0,1,2;1,3"), junction.getDistanceAlongRouteMeters(), NavigationMode.OUTBOUND);

        assertEquals(AlternativePathResult.Status.CONFIRMED_DEAD_END, result.getStatus());
    }

    @Test
    public void recommendedBranchIsNotSelectedByAlternateSearch() {
        DecisionPoint junction = junction(branch("2", 270, Branch.RelativeDirection.LEFT),
                branch("3", 90, Branch.RelativeDirection.RIGHT),
                branch("0", 180, Branch.RelativeDirection.UTURN));

        List<Branch> alternatives = evaluator.findAlternateBranches(junction, route(point(-0.001, 0), point(0, 0), point(0, -0.001)));

        assertTrue(alternatives.stream().noneMatch(branch -> "2".equals(branch.getNodeId())));
    }

    @Test
    public void incomingBranchIsNotSelected() {
        DecisionPoint junction = junction(branch("2", 270, Branch.RelativeDirection.LEFT),
                branch("3", 90, Branch.RelativeDirection.RIGHT),
                branch("0", 180, Branch.RelativeDirection.UTURN));

        List<Branch> alternatives = evaluator.findAlternateBranches(junction, route(point(-0.001, 0), point(0, 0), point(0, -0.001)));

        assertTrue(alternatives.stream().noneMatch(branch -> "0".equals(branch.getNodeId())));
    }

    @Test
    public void multipleAlternateBranches() {
        DecisionPoint junction = junction(branch("2", 0, Branch.RelativeDirection.STRAIGHT),
                branch("3", 90, Branch.RelativeDirection.RIGHT),
                branch("4", 270, Branch.RelativeDirection.LEFT),
                branch("0", 180, Branch.RelativeDirection.UTURN));

        List<Branch> alternatives = evaluator.findAlternateBranches(junction, route(point(-0.001, 0), point(0, 0), point(0.001, 0)));

        assertEquals(2, alternatives.size());
    }

    @Test
    public void noOsmGraphReturnsUncertain() {
        AlternativePathResult result = evaluator.evaluate(junction(branch("3", 90, Branch.RelativeDirection.RIGHT)),
                branch("3", 90, Branch.RelativeDirection.RIGHT), point(0, -0.001),
                route(point(-0.001, 0), point(0, 0), point(0, -0.001)), "", 111.0, NavigationMode.OUTBOUND);

        assertEquals(AlternativePathResult.Status.INSUFFICIENT_MAP_DATA, result.getStatus());
    }

    @Test
    public void corruptGraphReturnsUncertain() {
        AlternativePathResult result = evaluator.evaluate(junction(branch("3", 90, Branch.RelativeDirection.RIGHT)),
                branch("3", 90, Branch.RelativeDirection.RIGHT), point(0, -0.001),
                route(point(-0.001, 0), point(0, 0), point(0, -0.001)), "{not-json", 111.0, NavigationMode.OUTBOUND);

        assertEquals(AlternativePathResult.Status.INSUFFICIENT_MAP_DATA, result.getStatus());
    }

    @Test
    public void outboundTargetsDestination() {
        List<GeoPoint> route = route(point(-0.001, 0), point(0, 0), point(0, -0.001));
        AlternativePathResult result = evaluator.evaluate(junction(branch("2", 270, Branch.RelativeDirection.LEFT),
                        branch("3", 90, Branch.RelativeDirection.RIGHT), branch("0", 180, Branch.RelativeDirection.UTURN)),
                branch("3", 90, Branch.RelativeDirection.RIGHT), route.get(route.size() - 1),
                route, graphJsonSmallRight("0,1,2;1,3,2"), 111.0, NavigationMode.OUTBOUND);

        assertEquals("2", result.getDestinationNodeId());
    }

    @Test
    public void returnTargetsStart() {
        List<GeoPoint> returnRoute = route(point(0, -0.001), point(0, 0), point(-0.001, 0));
        AlternativePathResult result = evaluator.evaluate(junction(branch("0", 180, Branch.RelativeDirection.LEFT),
                        branch("3", 90, Branch.RelativeDirection.RIGHT), branch("2", 270, Branch.RelativeDirection.UTURN)),
                branch("3", 90, Branch.RelativeDirection.RIGHT), returnRoute.get(returnRoute.size() - 1),
                returnRoute, graphJson("0,1,2;1,3,0"), 111.0, NavigationMode.RETURN);

        assertEquals("0", result.getDestinationNodeId());
    }

    @Test
    public void extraDistanceAndEstimatedTimeAreCalculated() {
        List<GeoPoint> route = route(point(-0.001, 0), point(0, 0), point(0, -0.001));
        AlternativePathResult result = evaluator.evaluate(junction(branch("2", 270, Branch.RelativeDirection.LEFT),
                        branch("3", 90, Branch.RelativeDirection.RIGHT), branch("0", 180, Branch.RelativeDirection.UTURN)),
                branch("3", 90, Branch.RelativeDirection.RIGHT), route.get(route.size() - 1),
                route, graphJsonSmallRight("0,1,2;1,3,2"), 111.0, NavigationMode.OUTBOUND);

        assertTrue(result.getExtraDistanceMeters() > 0);
        assertEquals(result.getTotalDistanceMeters() / 1.2 / 60.0, result.getEstimatedMinutes(), 0.01);
    }

    @Test
    public void sameTimeResult() {
        List<GeoPoint> route = route(point(-0.001, 0), point(0, 0), point(0, -0.001));
        AlternativePathResult result = evaluator.evaluate(junction(branch("2", 270, Branch.RelativeDirection.LEFT),
                        branch("3", 90, Branch.RelativeDirection.RIGHT), branch("0", 180, Branch.RelativeDirection.UTURN)),
                branch("3", 90, Branch.RelativeDirection.RIGHT), route.get(route.size() - 1),
                route, graphJsonSmallRight("0,1,2;1,3,2"), 111.0, NavigationMode.OUTBOUND);

        assertEquals(AlternativePathResult.Status.SAME_TIME, result.getStatus());
    }

    @Test
    public void returnAlternateReachesStartThroughLongWalkingRouteWithExpectedTimes() {
        List<GeoPoint> returnRoute = route(point(0.0048, 0), point(0.0038, 0), point(0, 0));
        DecisionPoint junction = junctionAt(111.0,
                branch("0", 180, Branch.RelativeDirection.LEFT),
                branch("3", 90, Branch.RelativeDirection.RIGHT),
                branch("2", 0, Branch.RelativeDirection.UTURN));

        AlternativePathResult result = evaluator.evaluate(junction, branch("3", 90, Branch.RelativeDirection.RIGHT),
                returnRoute.get(0), returnRoute, longReturnGraph(), 111.0, NavigationMode.RETURN);

        assertTrue(result.isReachesDestination());
        assertEquals("0", result.getDestinationNodeId());
        assertEquals(15.0, Math.round(result.getEstimatedMinutes()), 0.0);
        assertEquals(6.0, Math.round(result.getSavedRemainingDistanceMeters() / 1.2 / 60.0), 0.0);
        assertEquals(9.0, Math.round(result.getExtraMinutes()), 0.0);
        assertTrue(result.getPathPoints().size() > 3);
    }

    @Test
    public void returnAlternateMayReconnectLaterButNotBehindTheJunction() {
        List<GeoPoint> returnRoute = route(point(0.0048, 0), point(0.0038, 0), point(0.002, 0), point(0, 0));
        DecisionPoint junction = junctionAt(111.0,
                branch("4", 180, Branch.RelativeDirection.LEFT),
                branch("3", 90, Branch.RelativeDirection.RIGHT),
                branch("2", 0, Branch.RelativeDirection.UTURN));

        AlternativePathResult result = evaluator.evaluate(junction, branch("3", 90, Branch.RelativeDirection.RIGHT),
                returnRoute.get(0), returnRoute, reconnectReturnGraph(), 111.0, NavigationMode.RETURN);

        assertTrue(result.isReconnectsToSavedRoute());
        assertTrue(result.getReconnectProgressMeters() > junction.getDistanceAlongRouteMeters());
        assertEquals("0", result.getDestinationNodeId());
    }

    @Test
    public void returnIgnoresOutboundTargetAndStillTargetsStart() {
        List<GeoPoint> returnRoute = route(point(0.0048, 0), point(0.0038, 0), point(0, 0));
        DecisionPoint junction = junctionAt(111.0,
                branch("0", 180, Branch.RelativeDirection.LEFT),
                branch("3", 90, Branch.RelativeDirection.RIGHT),
                branch("2", 0, Branch.RelativeDirection.UTURN));

        AlternativePathResult result = evaluator.evaluate(junction, branch("3", 90, Branch.RelativeDirection.RIGHT),
                returnRoute.get(0), returnRoute, longReturnGraph(), 111.0, NavigationMode.RETURN);

        assertEquals("0", result.getDestinationNodeId());
    }

    @Test
    public void savedBranchCannotBeForcedAsTheFirstAlternateEdge() {
        List<GeoPoint> route = route(point(-0.001, 0), point(0, 0), point(0, -0.001));
        DecisionPoint junction = junction(branch("2", 270, Branch.RelativeDirection.LEFT),
                branch("3", 90, Branch.RelativeDirection.RIGHT), branch("0", 180, Branch.RelativeDirection.UTURN));

        AlternativePathResult result = evaluator.evaluate(junction, branch("2", 270, Branch.RelativeDirection.LEFT),
                route.get(route.size() - 1), route, graphJson("0,1,2;1,3,2"), 111.0, NavigationMode.OUTBOUND);

        assertEquals(AlternativePathResult.Status.AMBIGUOUS_BRANCH, result.getStatus());
    }

    @Test
    public void deadEndAndSearchLimitAreReportedDifferently() {
        List<GeoPoint> route = route(point(0.004, 0), point(0.003, 0), point(0, 0));
        DecisionPoint junction = junctionAt(111.0,
                branch("0", 180, Branch.RelativeDirection.LEFT),
                branch("3", 90, Branch.RelativeDirection.RIGHT), branch("2", 0, Branch.RelativeDirection.UTURN));

        AlternativePathResult result = evaluator.evaluate(junction, branch("3", 90, Branch.RelativeDirection.RIGHT),
                route.get(0), route, graphWithNodes(
                        "0,0.000000,0.000000", "1,0.003000,0.000000", "2,0.004000,0.000000",
                        "3,0.003000,0.001000", "4,0.003000,0.040000", "0,1,2;1,3,4,0"),
                111.0, NavigationMode.RETURN);

        assertEquals(AlternativePathResult.Status.NO_ROUTE_WITHIN_LIMIT, result.getStatus());
        assertTrue(result.isSearchLimitReached());
    }

    @Test
    public void alternateEndingNearCacheBoundaryNeedsMoreMapCoverage() {
        List<GeoPoint> route = route(point(-0.001, 0), point(0, 0), point(0, -0.001));
        DecisionPoint junction = junction(branch("2", 270, Branch.RelativeDirection.LEFT),
                branch("3", 90, Branch.RelativeDirection.RIGHT),
                branch("0", 180, Branch.RelativeDirection.UTURN));

        AlternativePathResult result = evaluator.evaluate(junction, branch("3", 90, Branch.RelativeDirection.RIGHT),
                route.get(route.size() - 1), route, graphWithNodes(
                        "0,-0.001000,0.000000", "1,0.000000,0.000000", "2,0.000000,-0.001000",
                        "3,0.000000,0.001000", "4,0.000000,0.001200", "0,1,2;1,3,4"),
                junction.getDistanceAlongRouteMeters(), NavigationMode.OUTBOUND,
                new RouteBoundingBox(0.001, 0.00125, -0.001, -0.00125));

        assertEquals(AlternativePathResult.Status.INSUFFICIENT_MAP_COVERAGE, result.getStatus());
        assertEquals("Alternate search reached the edge of the downloaded map area.", result.getReason());
        assertTrue(result.getTerminalNodeIds().contains("4"));
        assertTrue(result.getNearestBoundaryDistanceMeters() <= AlternativePathEvaluator.CACHE_BOUNDARY_MARGIN_METERS);
    }

    @Test
    public void alternateEndingAwayFromCacheBoundaryStaysConfirmedDeadEnd() {
        List<GeoPoint> route = route(point(-0.001, 0), point(0, 0), point(0, -0.001));
        DecisionPoint junction = junction(branch("2", 270, Branch.RelativeDirection.LEFT),
                branch("3", 90, Branch.RelativeDirection.RIGHT),
                branch("0", 180, Branch.RelativeDirection.UTURN));

        AlternativePathResult result = evaluator.evaluate(junction, branch("3", 90, Branch.RelativeDirection.RIGHT),
                route.get(route.size() - 1), route, graphWithNodes(
                        "0,-0.001000,0.000000", "1,0.000000,0.000000", "2,0.000000,-0.001000",
                        "3,0.000000,0.001000", "4,0.000000,0.001200", "0,1,2;1,3,4"),
                junction.getDistanceAlongRouteMeters(), NavigationMode.OUTBOUND,
                new RouteBoundingBox(0.01, 0.01, -0.01, -0.01));

        assertEquals(AlternativePathResult.Status.CONFIRMED_DEAD_END, result.getStatus());
        assertTrue(result.getNearestBoundaryDistanceMeters() > AlternativePathEvaluator.CACHE_BOUNDARY_MARGIN_METERS);
    }

    @Test
    public void expandedGraphCanResolvePreviousCacheBoundaryMiss() {
        List<GeoPoint> route = route(point(-0.001, 0), point(0, 0), point(0, -0.001));
        DecisionPoint junction = junction(branch("2", 270, Branch.RelativeDirection.LEFT),
                branch("3", 90, Branch.RelativeDirection.RIGHT),
                branch("0", 180, Branch.RelativeDirection.UTURN));
        String truncatedGraph = graphWithNodes(
                "0,-0.001000,0.000000", "1,0.000000,0.000000", "2,0.000000,-0.001000",
                "3,0.000000,0.001000", "4,0.000000,0.001200", "0,1,2;1,3,4");
        String expandedGraph = graphWithNodes(
                "0,-0.001000,0.000000", "1,0.000000,0.000000", "2,0.000000,-0.001000",
                "3,0.000000,0.001000", "4,0.000000,0.001200", "5,0.000000,-0.000500",
                "0,1,2;1,3,4,5,2");

        AlternativePathResult first = evaluator.evaluate(junction, branch("3", 90, Branch.RelativeDirection.RIGHT),
                route.get(route.size() - 1), route, truncatedGraph,
                junction.getDistanceAlongRouteMeters(), NavigationMode.OUTBOUND,
                new RouteBoundingBox(0.001, 0.00125, -0.001, -0.00125));
        AlternativePathResult expanded = evaluator.evaluate(junction, branch("3", 90, Branch.RelativeDirection.RIGHT),
                route.get(route.size() - 1), route, expandedGraph,
                junction.getDistanceAlongRouteMeters(), NavigationMode.OUTBOUND,
                new RouteBoundingBox(0.01, 0.01, -0.01, -0.01));

        assertEquals(AlternativePathResult.Status.INSUFFICIENT_MAP_COVERAGE, first.getStatus());
        assertTrue(expanded.isReachesDestination());
        assertTrue(expanded.getPathPoints().size() > 2);
    }

    @Test
    public void unknownTypeStillProducesValidReturnChoice() {
        List<GeoPoint> returnRoute = route(point(-0.001, 0), point(0, 0), point(0, -0.001));
        DecisionPoint junction = junctionAt(111.0,
                branch("2", 270, Branch.RelativeDirection.LEFT),
                branch("3", 90, Branch.RelativeDirection.RIGHT),
                branch("0", 180, Branch.RelativeDirection.UTURN));
        junction.setJunctionType(JunctionType.UNKNOWN);

        ReturnDecisionOptions options = evaluator.returnDecisionOptions(junction, returnRoute);

        assertNotNull(options);
        assertEquals("2", options.getSavedBranchId());
        assertEquals("3", options.getAlternateBranchId());
        assertEquals("left", options.getSavedDirection());
        assertEquals("right", options.getAlternateDirection());
    }

    @Test
    public void junctionTypeDoesNotChangeSavedDirection() {
        List<GeoPoint> returnRoute = route(point(-0.001, 0), point(0, 0), point(0, -0.001));
        DecisionPoint yJunction = junctionAt(111.0,
                branch("2", 270, Branch.RelativeDirection.LEFT),
                branch("3", 90, Branch.RelativeDirection.RIGHT),
                branch("0", 180, Branch.RelativeDirection.UTURN));
        DecisionPoint tJunction = junctionAt(111.0,
                branch("2", 270, Branch.RelativeDirection.LEFT),
                branch("3", 90, Branch.RelativeDirection.RIGHT),
                branch("0", 180, Branch.RelativeDirection.UTURN));
        yJunction.setJunctionType(JunctionType.Y_JUNCTION);
        tJunction.setJunctionType(JunctionType.T_JUNCTION);

        ReturnDecisionOptions yOptions = evaluator.returnDecisionOptions(yJunction, returnRoute);
        ReturnDecisionOptions tOptions = evaluator.returnDecisionOptions(tJunction, returnRoute);

        assertNotNull(yOptions);
        assertNotNull(tOptions);
        assertEquals(yOptions.getSavedBranchId(), tOptions.getSavedBranchId());
        assertEquals(yOptions.getSavedDirection(), tOptions.getSavedDirection());
    }

    private static DecisionPoint junction(Branch... branches) {
        return junctionAt(111.0, branches);
    }

    private static DecisionPoint junctionAt(double distanceAlongRouteMeters, Branch... branches) {
        DecisionPoint point = new DecisionPoint();
        point.setId("1");
        point.setOsmNodeId("1");
        point.setPassId("1:111");
        point.setLatitude(0);
        point.setLongitude(0);
        point.setDistanceAlongRouteMeters(distanceAlongRouteMeters);
        point.setJunctionType(JunctionType.Y_JUNCTION);
        point.setBranches(Arrays.asList(branches));
        return point;
    }

    private static Branch branch(String nodeId, double bearing, Branch.RelativeDirection direction) {
        Branch branch = new Branch(nodeId, bearing, "footway");
        branch.setRelativeDirection(direction);
        return branch;
    }

    private static List<GeoPoint> route(GeoPoint... points) {
        return Arrays.asList(points);
    }

    private static GeoPoint point(double lat, double lon) {
        return new GeoPoint(lat, lon);
    }

    private static String graphJson(String ways) {
        StringBuilder json = new StringBuilder("{\"elements\":[");
        json.append(node(0, -0.001, 0)).append(",");
        json.append(node(1, 0, 0)).append(",");
        json.append(node(2, 0, -0.001)).append(",");
        json.append(node(3, 0, 0.001)).append(",");
        json.append(node(4, 0, -0.002)).append(",");
        json.append(node(5, 0.001, 0));
        long wayId = 10;
        for (String way : ways.split(";")) {
            json.append(",{\"type\":\"way\",\"id\":").append(wayId++)
                    .append(",\"nodes\":[").append(way)
                    .append("],\"tags\":{\"highway\":\"footway\"}}");
        }
        json.append("]}");
        return json.toString();
    }

    private static String graphJsonSmallRight(String ways) {
        StringBuilder json = new StringBuilder("{\"elements\":[");
        json.append(node(0, -0.001, 0)).append(",");
        json.append(node(1, 0, 0)).append(",");
        json.append(node(2, 0, -0.001)).append(",");
        json.append(node(3, 0, 0.0001));
        long wayId = 10;
        for (String way : ways.split(";")) {
            json.append(",{\"type\":\"way\",\"id\":").append(wayId++)
                    .append(",\"nodes\":[").append(way)
                    .append("],\"tags\":{\"highway\":\"footway\"}}");
        }
        json.append("]}");
        return json.toString();
    }

    private static String longReturnGraph() {
        return graphWithNodes(
                "0,0.000000,0.000000", "1,0.003800,0.000000", "2,0.004800,0.000000",
                "3,0.003800,0.001000", "4,0.005700,0.001000", "5,0.005700,0.000000",
                "0,1,2;1,3,4,5,0");
    }

    private static String reconnectReturnGraph() {
        return graphWithNodes(
                "0,0.000000,0.000000", "1,0.003800,0.000000", "2,0.004800,0.000000",
                "3,0.003800,0.001000", "4,0.002000,0.000000",
                "0,4,1,2;1,3,4");
    }

    private static String graphWithNodes(String... entriesWithWays) {
        StringBuilder json = new StringBuilder("{\"elements\":[");
        int nodeCount = entriesWithWays.length - 1;
        for (int i = 0; i < nodeCount; i++) {
            String[] parts = entriesWithWays[i].split(",");
            if (i > 0) {
                json.append(",");
            }
            json.append(node(Long.parseLong(parts[0]), Double.parseDouble(parts[1]), Double.parseDouble(parts[2])));
        }
        long wayId = 100;
        for (String way : entriesWithWays[nodeCount].split(";")) {
            json.append(",{\"type\":\"way\",\"id\":").append(wayId++)
                    .append(",\"nodes\":[").append(way).append("],\"tags\":{\"highway\":\"footway\"}}");
        }
        return json.append("]}").toString();
    }

    private static String node(long id, double lat, double lon) {
        return String.format(java.util.Locale.US,
                "{\"type\":\"node\",\"id\":%d,\"lat\":%.6f,\"lon\":%.6f}",
                id, lat, lon);
    }
}
