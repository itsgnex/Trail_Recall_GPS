package nisargpatel.deadreckoning.navigation;

import org.osmdroid.util.GeoPoint;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.PriorityQueue;

import nisargpatel.deadreckoning.model.Branch;
import nisargpatel.deadreckoning.model.DecisionPoint;
import nisargpatel.deadreckoning.model.OsmGraph;
import nisargpatel.deadreckoning.model.OsmNode;
import nisargpatel.deadreckoning.model.RouteBoundingBox;
import nisargpatel.deadreckoning.storage.DeveloperRouteStorage;
import nisargpatel.deadreckoning.storage.OsmJunctionDetector;
import nisargpatel.deadreckoning.util.GeoPathUtils;

public class AlternativePathEvaluator {

    public static final double DEFAULT_WALKING_SPEED_METERS_PER_SECOND = 1.2;
    private static final double RECONNECT_RADIUS_METERS = 15.0;
    private static final double ENDPOINT_SNAP_RADIUS_METERS = 35.0;
    private static final double MIN_RECONNECT_AHEAD_METERS = 8.0;
    private static final double SAME_TIME_MINUTES = 2.0;
    private static final double BRANCH_MATCH_TOLERANCE_DEGREES = 55.0;
    public static final double MAX_ALTERNATE_DISTANCE_METERS = 3_000.0;
    public static final double MAX_ALTERNATE_WALKING_MINUTES = 45.0;
    public static final int MAX_EXPLORED_NODES = 5_000;
    public static final double CACHE_BOUNDARY_MARGIN_METERS = 30.0;
    public static final double MIN_BRANCH_SEPARATION_DEGREES = 20.0;

    private final double walkingSpeedMetersPerSecond;

    public AlternativePathEvaluator() {
        this(DEFAULT_WALKING_SPEED_METERS_PER_SECOND);
    }

    public AlternativePathEvaluator(double walkingSpeedMetersPerSecond) {
        this.walkingSpeedMetersPerSecond = walkingSpeedMetersPerSecond > 0
                ? walkingSpeedMetersPerSecond
                : DEFAULT_WALKING_SPEED_METERS_PER_SECOND;
    }

    public List<Branch> findAlternateBranches(DecisionPoint junction, List<GeoPoint> travelRoute) {
        List<Branch> alternatives = new ArrayList<>();
        if (junction == null || junction.getBranches() == null || junction.getBranches().isEmpty()
                || travelRoute == null || travelRoute.size() < 2) {
            return alternatives;
        }

        ReturnDecisionOptions options = returnDecisionOptions(junction, travelRoute);
        Branch recommended = options != null ? branchById(junction.getBranches(), options.getSavedBranchId()) : recommendedBranch(junction, travelRoute);
        Branch incoming = incomingBranch(junction, travelRoute);
        for (Branch branch : junction.getBranches()) {
            if (branch == null || branch.getNodeId() == null) {
                continue;
            }
            if (sameBranch(branch, recommended) || sameBranch(branch, incoming)) {
                continue;
            }
            alternatives.add(branch);
        }
        return alternatives;
    }

    public Branch recommendedBranch(DecisionPoint junction, List<GeoPoint> travelRoute) {
        if (junction == null || junction.getBranches() == null || travelRoute == null || travelRoute.size() < 2) {
            return null;
        }
        double routeBearing = NavigationEngine.turnGeometry(travelRoute, junction.getDistanceAlongRouteMeters()).outgoingBearingDegrees;
        return closestBranch(junction.getBranches(), routeBearing);
    }

    public ReturnDecisionOptions returnDecisionOptions(DecisionPoint junction, List<GeoPoint> travelRoute) {
        if (junction == null || junction.getBranches() == null || junction.getBranches().isEmpty()
                || travelRoute == null || travelRoute.size() < 2) {
            return null;
        }
        NavigationEngine.TurnGeometry geometry = NavigationEngine.turnGeometry(travelRoute, junction.getDistanceAlongRouteMeters());
        double incomingBearing = geometry.incomingBearingDegrees;
        double savedOutgoingBearing = geometry.outgoingBearingDegrees;
        double savedAngle = GeoPathUtils.signedAngleDelta(savedOutgoingBearing, incomingBearing);
        Branch saved = closestBranch(junction.getBranches(), savedOutgoingBearing);
        Branch incoming = closestBranch(junction.getBranches(), (incomingBearing + 180.0) % 360.0);
        Branch alternate = null;
        for (Branch branch : junction.getBranches()) {
            if (branch == null || branch.getNodeId() == null || sameBranch(branch, saved) || sameBranch(branch, incoming)) {
                continue;
            }
            alternate = branch;
            break;
        }
        if (saved == null || alternate == null) {
            return null;
        }
        return new ReturnDecisionOptions(
                saved.getNodeId(),
                directionLabelForAngle(savedAngle),
                savedOutgoingBearing,
                alternate.getNodeId(),
                directionLabelForAngle(GeoPathUtils.signedAngleDelta(alternate.getBearing(), incomingBearing)),
                alternate.getBearing(),
                incomingBearing,
                savedAngle,
                null,
                null,
                String.format(Locale.US, "%s - the way you came", directionLabelForAngle(savedAngle)));
    }

    public AlternativePathResult evaluate(DecisionPoint junction,
                                          Branch alternateBranch,
                                          GeoPoint arrivalTarget,
                                          List<GeoPoint> travelRoute,
                                          String rawOsmJson,
                                          double currentRouteProgressMeters,
                                          NavigationMode navigationMode) {
        return evaluate(junction, alternateBranch, arrivalTarget, travelRoute, rawOsmJson,
                currentRouteProgressMeters, navigationMode, null);
    }

    public AlternativePathResult evaluate(DecisionPoint junction,
                                          Branch alternateBranch,
                                          GeoPoint arrivalTarget,
                                          List<GeoPoint> travelRoute,
                                          String rawOsmJson,
                                          double currentRouteProgressMeters,
                                          NavigationMode navigationMode,
                                          RouteBoundingBox cacheBounds) {
        OsmGraph graph = OsmJunctionDetector.parseGraph(rawOsmJson);
        int nodeCount = graph.getNodes().size();
        String junctionNodeId = nodeId(junction);
        String alternateNodeId = alternateBranch != null ? alternateBranch.getNodeId() : null;
        if (nodeCount == 0) {
            return uncertain(alternateBranch, nodeCount, junctionNodeId, null, "no OSM graph");
        }
        if (junction == null || alternateBranch == null || travelRoute == null || travelRoute.size() < 2 || arrivalTarget == null) {
            return uncertain(alternateBranch, nodeCount, junctionNodeId, null, "missing route or branch");
        }

        OsmNode junctionNode = graph.getNodes().get(junctionNodeId);
        OsmNode firstNode = graph.getNodes().get(alternateNodeId);
        // A return route always ends at START; do not let a stale UI target redirect this search.
        GeoPoint target = navigationMode == NavigationMode.RETURN ? travelRoute.get(travelRoute.size() - 1) : arrivalTarget;
        String destinationNodeId = nearestNodeId(graph, target, ENDPOINT_SNAP_RADIUS_METERS);
        if (junctionNode == null || firstNode == null || destinationNodeId == null) {
            return failure(AlternativePathResult.Status.INSUFFICIENT_MAP_DATA, alternateBranch, nodeCount,
                    junctionNodeId, destinationNodeId, "branch or target missing from walkable map data", 0, false);
        }
        if (!junctionNode.getConnectedNodeIds().contains(alternateNodeId)) {
            return failure(AlternativePathResult.Status.INSUFFICIENT_MAP_DATA, alternateBranch, nodeCount,
                    junctionNodeId, destinationNodeId, "alternate branch missing from walkable map data", 0, false);
        }
        if (sameBranch(alternateBranch, recommendedBranch(junction, travelRoute))) {
            return failure(AlternativePathResult.Status.AMBIGUOUS_BRANCH, alternateBranch, nodeCount,
                    junctionNodeId, destinationNodeId, "alternate matched saved route branch", 0, false);
        }
        if (sameBranch(alternateBranch, incomingBranch(junction, travelRoute))) {
            return failure(AlternativePathResult.Status.AMBIGUOUS_BRANCH, alternateBranch, nodeCount,
                    junctionNodeId, destinationNodeId, "alternate matched incoming branch", 0, false);
        }

        double firstEdgeDistance = point(junctionNode).distanceToAsDouble(point(firstNode));
        SearchResult search = dijkstra(graph, junctionNodeId, alternateNodeId, destinationNodeId,
                travelRoute, currentRouteProgressMeters, firstEdgeDistance, cacheBounds);
        double savedRemaining = Math.max(0, DeveloperRouteStorage.routeDistanceMeters(travelRoute) - currentRouteProgressMeters);

        if (search.bestTotalDistanceMeters == Double.MAX_VALUE) {
            return failure(search.failureStatus, alternateBranch, nodeCount, junctionNodeId, destinationNodeId,
                    search.reason, search.exploredNodeCount, search.searchLimitReached, savedRemaining,
                    search.terminalNodeIds, search.nearestBoundaryDistanceMeters);
        }

        double extraDistance = search.bestTotalDistanceMeters - savedRemaining;
        double estimatedMinutes = minutes(search.bestTotalDistanceMeters);
        double extraMinutes = minutes(extraDistance);
        AlternativePathResult.Status status;
        if (Math.abs(extraMinutes) <= SAME_TIME_MINUTES) {
            status = AlternativePathResult.Status.SAME_TIME;
        } else {
            status = search.reachesDestination
                    ? AlternativePathResult.Status.REACHES_DESTINATION
                    : AlternativePathResult.Status.RECONNECTS_TO_SAVED_ROUTE;
        }
        List<GeoPoint> evaluatedPath = pathPoints(graph, search.pathNodeIds);
        BranchGeometry savedGeometry = savedBranchGeometry(junction, travelRoute);
        BranchGeometry alternateGeometry = alternateBranchGeometry(junction, travelRoute, evaluatedPath);
        if (savedGeometry == null || alternateGeometry == null
                || branchSeparationDegrees(savedGeometry, alternateGeometry) < MIN_BRANCH_SEPARATION_DEGREES) {
            return failure(AlternativePathResult.Status.AMBIGUOUS_BRANCH, alternateBranch, nodeCount,
                    junctionNodeId, destinationNodeId, "saved and alternate share the same outgoing geometry",
                    search.exploredNodeCount, search.searchLimitReached, savedRemaining);
        }
        return new AlternativePathResult(status,
                alternateGeometry.direction,
                search.reachesDestination,
                search.reconnectsToSavedRoute,
                search.reconnectProgressMeters,
                search.bestTotalDistanceMeters,
                savedRemaining,
                extraDistance,
                estimatedMinutes,
                extraMinutes,
                0.85,
                search.reason,
                nodeCount,
                junctionNodeId,
                destinationNodeId,
                search.reconnectNodeId,
                evaluatedPath,
                search.exploredNodeCount,
                search.searchLimitReached,
                search.terminalNodeIds,
                search.nearestBoundaryDistanceMeters);
    }

    private SearchResult dijkstra(OsmGraph graph,
                                  String junctionNodeId,
                                  String firstNodeId,
                                  String destinationNodeId,
                                  List<GeoPoint> route,
                                  double currentProgress,
                                  double firstEdgeDistance,
                                  RouteBoundingBox cacheBounds) {
        Map<String, Double> distance = new HashMap<>();
        Map<String, String> previous = new HashMap<>();
        PriorityQueue<NodeDistance> queue = new PriorityQueue<>(Comparator.comparingDouble(item -> item.distanceMeters));
        distance.put(firstNodeId, firstEdgeDistance);
        queue.add(new NodeDistance(firstNodeId, firstEdgeDistance));
        SearchResult best = new SearchResult();

        double maxDistance = Math.min(MAX_ALTERNATE_DISTANCE_METERS,
                walkingSpeedMetersPerSecond * MAX_ALTERNATE_WALKING_MINUTES * 60.0);
        while (!queue.isEmpty()) {
            NodeDistance current = queue.poll();
            if (current.distanceMeters > distance.getOrDefault(current.nodeId, Double.MAX_VALUE)) {
                continue;
            }
            if (++best.exploredNodeCount > MAX_EXPLORED_NODES) {
                best.searchLimitReached = true;
                best.failureStatus = AlternativePathResult.Status.SEARCH_LIMIT_REACHED;
                best.reason = "explored node limit reached";
                break;
            }
            if (current.distanceMeters > maxDistance) {
                best.searchLimitReached = true;
                best.failureStatus = AlternativePathResult.Status.NO_ROUTE_WITHIN_LIMIT;
                best.reason = "alternate route exceeds distance or walking-time limit";
                continue;
            }
            OsmNode node = graph.getNodes().get(current.nodeId);
            if (node == null) {
                continue;
            }
            best.exploredNodeIds.add(current.nodeId);
            if (current.nodeId.equals(destinationNodeId) && current.distanceMeters < best.bestTotalDistanceMeters) {
                best.bestTotalDistanceMeters = current.distanceMeters;
                best.reachesDestination = true;
                best.reconnectsToSavedRoute = false;
                best.reconnectProgressMeters = Double.NaN;
                best.reconnectNodeId = null;
                best.pathNodeIds = pathNodeIds(current.nodeId, previous);
                best.reason = "reaches destination";
            }

            Projection projection = projectToRoute(point(node), route);
            if (projection.distanceToRouteMeters <= RECONNECT_RADIUS_METERS
                    && projection.progressMeters > currentProgress + MIN_RECONNECT_AHEAD_METERS) {
                double totalRouteDistance = DeveloperRouteStorage.routeDistanceMeters(route);
                double total = current.distanceMeters + Math.max(0, totalRouteDistance - projection.progressMeters);
                if (total < best.bestTotalDistanceMeters) {
                    best.bestTotalDistanceMeters = total;
                    best.reachesDestination = false;
                    best.reconnectsToSavedRoute = true;
                    best.reconnectProgressMeters = projection.progressMeters;
                    best.reconnectNodeId = current.nodeId;
                    best.pathNodeIds = pathNodeIds(current.nodeId, previous);
                    best.reason = "reconnects ahead";
                }
            }

            int availableNeighbors = 0;
            int queuedNeighbors = 0;
            for (String neighborId : node.getConnectedNodeIds()) {
                if (current.nodeId.equals(firstNodeId) && neighborId.equals(junctionNodeId)) {
                    continue;
                }
                OsmNode neighbor = graph.getNodes().get(neighborId);
                if (neighbor == null) {
                    continue;
                }
                availableNeighbors++;
                double nextDistance = current.distanceMeters + point(node).distanceToAsDouble(point(neighbor));
                if (nextDistance > maxDistance) {
                    best.searchLimitReached = true;
                    best.failureStatus = AlternativePathResult.Status.NO_ROUTE_WITHIN_LIMIT;
                    best.reason = "alternate route exceeds distance or walking-time limit";
                    continue;
                }
                if (nextDistance < distance.getOrDefault(neighborId, Double.MAX_VALUE)) {
                    distance.put(neighborId, nextDistance);
                    previous.put(neighborId, current.nodeId);
                    queue.add(new NodeDistance(neighborId, nextDistance));
                    queuedNeighbors++;
                }
            }
            if (availableNeighbors == 0 || queuedNeighbors == 0) {
                best.terminalNodeIds.add(current.nodeId);
                best.nearestBoundaryDistanceMeters = Math.min(best.nearestBoundaryDistanceMeters,
                        distanceToBoundaryMeters(node, cacheBounds));
            }
        }

        if (best.bestTotalDistanceMeters == Double.MAX_VALUE) {
            if (best.failureStatus == null) {
                if (best.nearestBoundaryDistanceMeters <= CACHE_BOUNDARY_MARGIN_METERS) {
                    best.failureStatus = AlternativePathResult.Status.INSUFFICIENT_MAP_COVERAGE;
                    best.reason = "Alternate search reached the edge of the downloaded map area.";
                } else {
                    best.failureStatus = AlternativePathResult.Status.CONFIRMED_DEAD_END;
                    best.reason = "mapped walking branch has no route to the target";
                }
            }
        }
        return best;
    }

    private Branch incomingBranch(DecisionPoint junction, List<GeoPoint> travelRoute) {
        double incomingRouteBearing = NavigationEngine.turnGeometry(travelRoute, junction.getDistanceAlongRouteMeters()).incomingBearingDegrees;
        double backBearing = (incomingRouteBearing + 180.0) % 360.0;
        return closestBranch(junction.getBranches(), backBearing);
    }

    private Branch closestBranch(List<Branch> branches, double bearing) {
        Branch best = null;
        double bestDelta = Double.MAX_VALUE;
        for (Branch branch : branches) {
            if (branch == null) {
                continue;
            }
            double delta = Math.abs(GeoPathUtils.signedAngleDelta(branch.getBearing(), bearing));
            if (delta < bestDelta) {
                bestDelta = delta;
                best = branch;
            }
        }
        return bestDelta <= BRANCH_MATCH_TOLERANCE_DEGREES ? best : null;
    }

    private Projection projectToRoute(GeoPoint point, List<GeoPoint> route) {
        Projection best = new Projection();
        double traveled = 0;
        for (int i = 1; i < route.size(); i++) {
            GeoPoint start = route.get(i - 1);
            GeoPoint end = route.get(i);
            double segment = start.distanceToAsDouble(end);
            GeoPoint projected = GeoPathUtils.projectPointToSegment(point, start, end);
            double distanceToRoute = projected.distanceToAsDouble(point);
            if (distanceToRoute < best.distanceToRouteMeters) {
                double fraction = segment == 0 ? 0 : start.distanceToAsDouble(projected) / segment;
                best.distanceToRouteMeters = distanceToRoute;
                best.progressMeters = traveled + (segment * Math.max(0, Math.min(1, fraction)));
            }
            traveled += segment;
        }
        return best;
    }

    private String nearestNodeId(OsmGraph graph, GeoPoint point, double maximumDistanceMeters) {
        String bestId = null;
        double bestDistance = Double.MAX_VALUE;
        for (OsmNode node : graph.getNodes().values()) {
            double distance = point(node).distanceToAsDouble(point);
            if (distance < bestDistance) {
                bestDistance = distance;
                bestId = node.getId();
            }
        }
        return bestDistance <= maximumDistanceMeters ? bestId : null;
    }

    private List<String> pathNodeIds(String nodeId, Map<String, String> previous) {
        List<String> path = new ArrayList<>();
        while (nodeId != null) {
            path.add(nodeId);
            nodeId = previous.get(nodeId);
        }
        Collections.reverse(path);
        return path;
    }

    private List<GeoPoint> pathPoints(OsmGraph graph, List<String> nodeIds) {
        List<GeoPoint> points = new ArrayList<>();
        for (String nodeId : nodeIds) {
            OsmNode node = graph.getNodes().get(nodeId);
            if (node != null) {
                points.add(point(node));
            }
        }
        return points;
    }

    private AlternativePathResult uncertain(Branch branch, int nodeCount, String startNodeId, String destinationNodeId, String reason) {
        return failure(AlternativePathResult.Status.INSUFFICIENT_MAP_DATA, branch, nodeCount,
                startNodeId, destinationNodeId, reason, 0, false);
    }

    private AlternativePathResult failure(AlternativePathResult.Status status, Branch branch, int nodeCount,
                                          String startNodeId, String destinationNodeId, String reason,
                                          int exploredNodeCount, boolean searchLimitReached) {
        return failure(status, branch, nodeCount, startNodeId, destinationNodeId, reason,
                exploredNodeCount, searchLimitReached, Double.NaN);
    }

    private AlternativePathResult failure(AlternativePathResult.Status status, Branch branch, int nodeCount,
                                          String startNodeId, String destinationNodeId, String reason,
                                          int exploredNodeCount, boolean searchLimitReached,
                                          double savedRemaining) {
        return failure(status, branch, nodeCount, startNodeId, destinationNodeId, reason,
                exploredNodeCount, searchLimitReached, savedRemaining, Collections.emptyList(), Double.NaN);
    }

    private AlternativePathResult failure(AlternativePathResult.Status status, Branch branch, int nodeCount,
                                          String startNodeId, String destinationNodeId, String reason,
                                          int exploredNodeCount, boolean searchLimitReached,
                                          double savedRemaining, List<String> terminalNodeIds,
                                          double nearestBoundaryDistanceMeters) {
        return new AlternativePathResult(status,
                branchLabel(branch),
                false,
                false,
                savedRemaining,
                Double.NaN,
                Double.NaN,
                Double.NaN,
                Double.NaN,
                Double.NaN,
                0,
                reason,
                nodeCount,
                startNodeId,
                destinationNodeId,
                null,
                Collections.emptyList(),
                exploredNodeCount,
                searchLimitReached,
                terminalNodeIds,
                nearestBoundaryDistanceMeters);
    }

    public String branchLabel(Branch branch) {
        if (branch == null || branch.getRelativeDirection() == null) {
            return "other";
        }
        switch (branch.getRelativeDirection()) {
            case LEFT:
            case SLIGHT_LEFT:
                return "left";
            case RIGHT:
            case SLIGHT_RIGHT:
                return "right";
            case STRAIGHT:
                return "straight";
            default:
                return "other";
        }
    }

    public String recommendedLabel(DecisionPoint junction, List<GeoPoint> travelRoute) {
        ReturnDecisionOptions options = returnDecisionOptions(junction, travelRoute);
        return options != null ? options.getSavedDirection() : branchLabel(recommendedBranch(junction, travelRoute));
    }

    public String directionLabelForAngle(double angle) {
        double abs = Math.abs(angle);
        if (abs < NavigationEngine.TURN_DIRECTION_THRESHOLD_DEGREES) {
            return "straight";
        }
        return angle < 0 ? "left" : "right";
    }

    public BranchGeometry savedBranchGeometry(DecisionPoint junction, List<GeoPoint> travelRoute) {
        if (junction == null || travelRoute == null || travelRoute.size() < 2) return null;
        NavigationEngine.TurnGeometry geometry = NavigationEngine.turnGeometry(
                travelRoute, junction.getDistanceAlongRouteMeters());
        return classifyBranchDirection(geometry.incomingPoint, geometry.decisionPoint, geometry.outgoingPoint);
    }

    public BranchGeometry alternateBranchGeometry(DecisionPoint junction, List<GeoPoint> travelRoute,
                                                   List<GeoPoint> evaluatedPath) {
        if (junction == null || travelRoute == null || travelRoute.size() < 2
                || evaluatedPath == null || evaluatedPath.isEmpty()) return null;
        NavigationEngine.TurnGeometry saved = NavigationEngine.turnGeometry(
                travelRoute, junction.getDistanceAlongRouteMeters());
        List<GeoPoint> branchRoute = new ArrayList<>();
        branchRoute.add(saved.decisionPoint);
        GeoPathUtils.appendUniquePoints(branchRoute, evaluatedPath);
        GeoPoint outgoing = NavigationEngine.pointAlongRoute(
                branchRoute, NavigationEngine.TURN_GEOMETRY_LOOKAHEAD_METRES);
        return classifyBranchDirection(saved.incomingPoint, saved.decisionPoint, outgoing);
    }

    public BranchGeometry classifyBranchDirection(GeoPoint incoming, GeoPoint decision, GeoPoint outgoing) {
        if (incoming == null || decision == null || outgoing == null) return null;
        double incomingBearing = GeoPathUtils.bearingBetween(incoming, decision);
        double outgoingBearing = GeoPathUtils.bearingBetween(decision, outgoing);
        double angle = GeoPathUtils.signedAngleDelta(outgoingBearing, incomingBearing);
        return new BranchGeometry(incoming, decision, outgoing, incomingBearing, outgoingBearing,
                angle, directionLabelForAngle(angle));
    }

    public double branchSeparationDegrees(BranchGeometry saved, BranchGeometry alternate) {
        if (saved == null || alternate == null) return 0;
        return Math.abs(GeoPathUtils.signedAngleDelta(
                alternate.outgoingBearingDegrees, saved.outgoingBearingDegrees));
    }

    public static final class BranchGeometry {
        public final GeoPoint incomingPoint;
        public final GeoPoint decisionPoint;
        public final GeoPoint outgoingPoint;
        public final double incomingBearingDegrees;
        public final double outgoingBearingDegrees;
        public final double signedAngleDegrees;
        public final String direction;

        BranchGeometry(GeoPoint incomingPoint, GeoPoint decisionPoint, GeoPoint outgoingPoint,
                       double incomingBearingDegrees, double outgoingBearingDegrees,
                       double signedAngleDegrees, String direction) {
            this.incomingPoint = incomingPoint;
            this.decisionPoint = decisionPoint;
            this.outgoingPoint = outgoingPoint;
            this.incomingBearingDegrees = incomingBearingDegrees;
            this.outgoingBearingDegrees = outgoingBearingDegrees;
            this.signedAngleDegrees = signedAngleDegrees;
            this.direction = direction;
        }
    }

    private double minutes(double meters) {
        return meters / walkingSpeedMetersPerSecond / 60.0;
    }

    private String nodeId(DecisionPoint junction) {
        if (junction == null) {
            return null;
        }
        return junction.getOsmNodeId() != null ? junction.getOsmNodeId() : junction.getId();
    }

    private boolean sameBranch(Branch a, Branch b) {
        return a != null && b != null && a.getNodeId() != null && a.getNodeId().equals(b.getNodeId());
    }

    private Branch branchById(List<Branch> branches, String branchId) {
        if (branchId == null) {
            return null;
        }
        for (Branch branch : branches) {
            if (branch != null && branchId.equals(branch.getNodeId())) {
                return branch;
            }
        }
        return null;
    }

    private GeoPoint point(OsmNode node) {
        return new GeoPoint(node.getLatitude(), node.getLongitude());
    }

    private double distanceToBoundaryMeters(OsmNode node, RouteBoundingBox bounds) {
        if (node == null || bounds == null) {
            return Double.MAX_VALUE;
        }
        double lat = node.getLatitude();
        double lon = node.getLongitude();
        if (lat >= bounds.getNorth() || lat <= bounds.getSouth() || lon >= bounds.getEast() || lon <= bounds.getWest()) {
            return 0.0;
        }
        GeoPoint point = point(node);
        double north = point.distanceToAsDouble(new GeoPoint(bounds.getNorth(), lon));
        double south = point.distanceToAsDouble(new GeoPoint(bounds.getSouth(), lon));
        double east = point.distanceToAsDouble(new GeoPoint(lat, bounds.getEast()));
        double west = point.distanceToAsDouble(new GeoPoint(lat, bounds.getWest()));
        return Math.min(Math.min(north, south), Math.min(east, west));
    }

    private static final class NodeDistance {
        final String nodeId;
        final double distanceMeters;

        NodeDistance(String nodeId, double distanceMeters) {
            this.nodeId = nodeId;
            this.distanceMeters = distanceMeters;
        }
    }

    private static final class Projection {
        double progressMeters = Double.NaN;
        double distanceToRouteMeters = Double.MAX_VALUE;
    }

    private static final class SearchResult {
        boolean reachesDestination;
        boolean reconnectsToSavedRoute;
        double reconnectProgressMeters = Double.NaN;
        double bestTotalDistanceMeters = Double.MAX_VALUE;
        String reconnectNodeId;
        List<String> pathNodeIds = Collections.emptyList();
        String reason = String.format(Locale.US, "not searched");
        AlternativePathResult.Status failureStatus;
        int exploredNodeCount;
        boolean searchLimitReached;
        List<String> exploredNodeIds = new ArrayList<>();
        List<String> terminalNodeIds = new ArrayList<>();
        double nearestBoundaryDistanceMeters = Double.MAX_VALUE;
    }
}
