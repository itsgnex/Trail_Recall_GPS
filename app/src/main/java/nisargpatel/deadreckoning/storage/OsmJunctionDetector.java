package nisargpatel.deadreckoning.storage;

import com.google.gson.Gson;
import com.google.gson.annotations.SerializedName;

import org.osmdroid.util.GeoPoint;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import nisargpatel.deadreckoning.model.Branch;
import nisargpatel.deadreckoning.model.DecisionPoint;
import nisargpatel.deadreckoning.model.JunctionType;
import nisargpatel.deadreckoning.model.OsmEdge;
import nisargpatel.deadreckoning.model.OsmGraph;
import nisargpatel.deadreckoning.model.OsmNode;
import nisargpatel.deadreckoning.util.GeoPathUtils;

public final class OsmJunctionDetector {

    public static final double JUNCTION_ROUTE_SNAP_RADIUS_METERS = 20.0;
    private static final double CLUSTER_RADIUS_METERS = 8.0;
    private static final double ROUTE_START_IGNORE_METERS = 15.0;
    private static final double ROUTE_END_IGNORE_METERS = 15.0;
    private static final double SAVED_BRANCH_TOLERANCE_DEGREES = 35.0;
    private static final double CLEAR_Y_JUNCTION_TOLERANCE_DEGREES = 50.0;

    private OsmJunctionDetector() {
    }

    public static OsmGraph parseGraph(String rawJson) {
        OsmGraph graph = new OsmGraph();
        if (rawJson == null || rawJson.isEmpty()) {
            return graph;
        }

        OverpassResponse response;
        try {
            response = new Gson().fromJson(rawJson, OverpassResponse.class);
        } catch (RuntimeException e) {
            return graph;
        }
        if (response == null || response.elements == null) {
            return graph;
        }

        Map<Long, OverpassNode> nodesById = new LinkedHashMap<>();
        List<OverpassWay> ways = new ArrayList<>();
        for (OverpassElement element : response.elements) {
            if (element == null || element.type == null) {
                continue;
            }
            if ("node".equals(element.type) && element.lat != null && element.lon != null) {
                nodesById.put(element.id, new OverpassNode(element.id, element.lat, element.lon));
                graph.getNodes().put(String.valueOf(element.id), new OsmNode(String.valueOf(element.id), element.lat, element.lon));
            } else if ("way".equals(element.type) && element.nodes != null) {
                ways.add(new OverpassWay(element.id, element.nodes, element.tags));
            }
        }

        Set<String> edgeKeys = new LinkedHashSet<>();
        for (OverpassWay way : ways) {
            if (!isWalkable(way.tags)) {
                continue;
            }
            for (int i = 1; i < way.nodes.size(); i++) {
                Long fromId = way.nodes.get(i - 1);
                Long toId = way.nodes.get(i);
                if (fromId == null || toId == null || fromId.equals(toId)) {
                    continue;
                }
                OverpassNode from = nodesById.get(fromId);
                OverpassNode to = nodesById.get(toId);
                if (from == null || to == null) {
                    continue;
                }
                String fromKey = String.valueOf(fromId);
                String toKey = String.valueOf(toId);
                String key = fromKey.compareTo(toKey) < 0 ? fromKey + ":" + toKey : toKey + ":" + fromKey;
                if (!edgeKeys.add(key)) {
                    continue;
                }
                graph.getEdges().add(new OsmEdge(fromKey, toKey, way.id, way.highwayType()));
                graph.getNodes().get(fromKey).getConnectedNodeIds().add(toKey);
                graph.getNodes().get(toKey).getConnectedNodeIds().add(fromKey);
            }
        }
        return graph;
    }

    public static List<DecisionPoint> detectDecisionPoints(List<GeoPoint> route, String rawJson) {
        if (route == null || route.size() < 2) {
            return Collections.emptyList();
        }

        OsmGraph graph = parseGraph(rawJson);
        if (graph.getNodes().isEmpty()) {
            return Collections.emptyList();
        }

        double[] routeDistances = cumulativeDistances(route);
        List<Candidate> candidates = new ArrayList<>();
        for (OsmNode node : graph.getNodes().values()) {
            if (node.getConnectedNodeIds().size() < 3) {
                continue;
            }
            Candidate candidate = projectCandidate(node, route, routeDistances);
            if (candidate != null && candidate.distanceToRouteMeters <= JUNCTION_ROUTE_SNAP_RADIUS_METERS) {
                candidates.add(candidate);
            }
        }

        if (candidates.isEmpty()) {
            return Collections.emptyList();
        }

        List<CandidateCluster> clusters = clusterCandidates(candidates);
        List<DecisionPoint> decisionPoints = new ArrayList<>();
        for (CandidateCluster cluster : clusters) {
            DecisionPoint point = buildDecisionPoint(cluster.bestCandidate, graph, route);
            if (point != null) {
                decisionPoints.add(point);
            }
        }
        decisionPoints.sort((a, b) -> Double.compare(a.getDistanceAlongRouteMeters(), b.getDistanceAlongRouteMeters()));
        return decisionPoints;
    }

    private static DecisionPoint buildDecisionPoint(Candidate candidate, OsmGraph graph, List<GeoPoint> route) {
        if (candidate == null) {
            return null;
        }

        OsmNode node = graph.getNodes().get(candidate.nodeId);
        if (node == null) {
            return null;
        }

        DecisionPoint decisionPoint = new DecisionPoint();
        decisionPoint.setId(candidate.nodeId);
        decisionPoint.setOsmNodeId(candidate.nodeId);
        decisionPoint.setLatitude(node.getLatitude());
        decisionPoint.setLongitude(node.getLongitude());
        decisionPoint.setRouteSegmentIndex(candidate.routeSegmentIndex);
        decisionPoint.setRouteFraction(candidate.routeFraction);
        decisionPoint.setDistanceAlongRouteMeters(candidate.distanceAlongRouteMeters);
        decisionPoint.setDistanceToRouteMeters(candidate.distanceToRouteMeters);
        decisionPoint.setPassId(candidate.nodeId + ":" + Math.round(candidate.distanceAlongRouteMeters));
        double routeBearingDegrees = GeoPathUtils.bearingAlongRoute(route, candidate.distanceAlongRouteMeters + 0.5);

        List<Branch> branches = new ArrayList<>();
        for (String connectedNodeId : node.getConnectedNodeIds()) {
            OsmNode connected = graph.getNodes().get(connectedNodeId);
            if (connected == null) {
                continue;
            }
            Branch branch = new Branch(connectedNodeId,
                    GeoPathUtils.bearingBetween(new GeoPoint(node.getLatitude(), node.getLongitude()),
                            new GeoPoint(connected.getLatitude(), connected.getLongitude())),
                    null);
            branches.add(branch);
        }

        branches = dedupeBranches(branches, routeBearingDegrees);
        for (Branch branch : branches) {
            branch.setRelativeDirection(relativeDirection(branch.getBearing(), routeBearingDegrees));
        }

        double savedBranchTolerance = branches.size() == 3 ? CLEAR_Y_JUNCTION_TOLERANCE_DEGREES : SAVED_BRANCH_TOLERANCE_DEGREES;
        Branch savedBranch = chooseSavedBranch(branches, routeBearingDegrees, savedBranchTolerance);
        if (savedBranch != null) {
            savedBranch.setSavedRouteBranch(true);
        }
        decisionPoint.setBranches(branches);
        JunctionType junctionType = determineJunctionType(branches, routeBearingDegrees);
        decisionPoint.setJunctionType(junctionType);
        decisionPoint.setUncertain(savedBranch == null || branches.size() < 3 || junctionType == JunctionType.UNKNOWN);
        return decisionPoint;
    }

    private static Branch chooseSavedBranch(List<Branch> branches, double routeBearingDegrees, double toleranceDegrees) {
        Branch best = null;
        double bestDelta = Double.MAX_VALUE;
        for (Branch branch : branches) {
            double delta = Math.abs(GeoPathUtils.signedAngleDelta(branch.getBearing(), routeBearingDegrees));
            if (delta < bestDelta) {
                bestDelta = delta;
                best = branch;
            }
        }
        if (best != null && bestDelta <= toleranceDegrees) {
            return best;
        }
        return null;
    }

    private static JunctionType determineJunctionType(List<Branch> branches, double routeBearingDegrees) {
        if (branches == null) {
            return JunctionType.UNKNOWN;
        }
        int count = branches.size();
        if (count <= 2) {
            return JunctionType.UNKNOWN;
        }
        if (count > 4) {
            return JunctionType.COMPLEX;
        }

        List<Double> deltas = new ArrayList<>();
        for (Branch branch : branches) {
            deltas.add(GeoPathUtils.signedAngleDelta(branch.getBearing(), routeBearingDegrees));
        }

        if (count == 3) {
            long straightLike = deltas.stream().filter(delta -> Math.abs(delta) < 30.0).count();
            boolean hasLeft = deltas.stream().anyMatch(delta -> delta < -30.0);
            boolean hasRight = deltas.stream().anyMatch(delta -> delta > 30.0);
            if (straightLike == 1 && hasLeft && hasRight) {
                return JunctionType.T_JUNCTION;
            }
            if (straightLike == 0) {
                return JunctionType.Y_JUNCTION;
            }
            return JunctionType.THREE_WAY;
        }

        if (count == 4) {
            int oppositePairs = 0;
            for (int i = 0; i < deltas.size(); i++) {
                for (int j = i + 1; j < deltas.size(); j++) {
                    double diff = Math.abs(GeoPathUtils.normalizeBearingDelta(deltas.get(i) - deltas.get(j)));
                    if (diff > 150.0) {
                        oppositePairs++;
                    }
                }
            }
            if (oppositePairs >= 2) {
                return JunctionType.CROSSROAD;
            }
            return JunctionType.FOUR_WAY;
        }

        return JunctionType.COMPLEX;
    }

    private static List<Branch> dedupeBranches(List<Branch> branches, double routeBearingDegrees) {
        if (branches == null || branches.isEmpty()) {
            return Collections.emptyList();
        }

        List<Branch> ordered = new ArrayList<>(branches);
        ordered.sort((a, b) -> Double.compare(normalizeBearing360(a.getBearing()), normalizeBearing360(b.getBearing())));
        List<Branch> deduped = new ArrayList<>();
        for (Branch branch : ordered) {
            if (branch == null) {
                continue;
            }
            if (deduped.isEmpty()) {
                deduped.add(branch);
                continue;
            }
            Branch last = deduped.get(deduped.size() - 1);
            double delta = Math.abs(GeoPathUtils.signedAngleDelta(branch.getBearing(), last.getBearing()));
            if (delta <= 15.0) {
                double lastDelta = Math.abs(GeoPathUtils.signedAngleDelta(last.getBearing(), routeBearingDegrees));
                double currentDelta = Math.abs(GeoPathUtils.signedAngleDelta(branch.getBearing(), routeBearingDegrees));
                if (currentDelta < lastDelta) {
                    branch.setSavedRouteBranch(branch.isSavedRouteBranch() || last.isSavedRouteBranch());
                    deduped.set(deduped.size() - 1, branch);
                } else if (branch.isSavedRouteBranch()) {
                    last.setSavedRouteBranch(true);
                }
                continue;
            }
            deduped.add(branch);
        }
        if (deduped.size() > 1) {
            Branch first = deduped.get(0);
            Branch last = deduped.get(deduped.size() - 1);
            double wrapDelta = Math.abs(GeoPathUtils.signedAngleDelta(first.getBearing(), last.getBearing()));
            if (wrapDelta <= 15.0) {
                Branch keep = closerToRoute(first, last, routeBearingDegrees);
                keep.setSavedRouteBranch(first.isSavedRouteBranch() || last.isSavedRouteBranch());
                deduped.set(0, keep);
                deduped.remove(deduped.size() - 1);
            }
        }
        return deduped;
    }

    private static Branch closerToRoute(Branch a, Branch b, double routeBearingDegrees) {
        double aDelta = Math.abs(GeoPathUtils.signedAngleDelta(a.getBearing(), routeBearingDegrees));
        double bDelta = Math.abs(GeoPathUtils.signedAngleDelta(b.getBearing(), routeBearingDegrees));
        return aDelta <= bDelta ? a : b;
    }

    private static double normalizeBearing360(double bearing) {
        double result = bearing % 360.0;
        return result < 0 ? result + 360.0 : result;
    }

    private static List<CandidateCluster> clusterCandidates(List<Candidate> candidates) {
        List<CandidateCluster> clusters = new ArrayList<>();
        for (Candidate candidate : candidates) {
            CandidateCluster cluster = null;
            for (CandidateCluster existing : clusters) {
                if (existing.isNear(candidate)) {
                    cluster = existing;
                    break;
                }
            }
            if (cluster == null) {
                clusters.add(new CandidateCluster(candidate));
            } else {
                cluster.add(candidate);
            }
        }
        return clusters;
    }

    private static Candidate projectCandidate(OsmNode node, List<GeoPoint> route, double[] routeDistances) {
        Candidate best = null;
        for (int i = 0; i < route.size() - 1; i++) {
            GeoPoint a = route.get(i);
            GeoPoint b = route.get(i + 1);
            GeoPoint projected = GeoPathUtils.projectPointToSegment(new GeoPoint(node.getLatitude(), node.getLongitude()), a, b);
            double distance = projected.distanceToAsDouble(new GeoPoint(node.getLatitude(), node.getLongitude()));
            if (best == null || distance < best.distanceToRouteMeters) {
                double segmentDistance = a.distanceToAsDouble(b);
                double routeFraction = segmentDistance == 0 ? 0 : a.distanceToAsDouble(projected) / segmentDistance;
                double routeDistance = routeDistances[i] + (segmentDistance * routeFraction);
                best = new Candidate(node.getId(), node.getLatitude(), node.getLongitude(), i, routeFraction,
                        routeDistance, distance, GeoPathUtils.bearingBetween(a, b));
            }
        }
        if (best == null) {
            return null;
        }
        if (best.distanceAlongRouteMeters < ROUTE_START_IGNORE_METERS) {
            return null;
        }
        if (best.distanceAlongRouteMeters > routeDistances[routeDistances.length - 1] - ROUTE_END_IGNORE_METERS) {
            return null;
        }
        return best;
    }

    private static double[] cumulativeDistances(List<GeoPoint> route) {
        double[] cumulative = new double[route.size()];
        cumulative[0] = 0;
        double total = 0;
        for (int i = 1; i < route.size(); i++) {
            total += route.get(i - 1).distanceToAsDouble(route.get(i));
            cumulative[i] = total;
        }
        return cumulative;
    }

    private static Branch.RelativeDirection relativeDirection(double branchBearing, double routeBearing) {
        double delta = GeoPathUtils.signedAngleDelta(branchBearing, routeBearing);
        double abs = Math.abs(delta);
        if (abs < 20) {
            return Branch.RelativeDirection.STRAIGHT;
        }
        if (abs > 150) {
            return Branch.RelativeDirection.UTURN;
        }
        if (delta < 0) {
            return abs < 45 ? Branch.RelativeDirection.SLIGHT_LEFT : Branch.RelativeDirection.LEFT;
        }
        return abs < 45 ? Branch.RelativeDirection.SLIGHT_RIGHT : Branch.RelativeDirection.RIGHT;
    }

    private static final class Candidate {
        final String nodeId;
        final double latitude;
        final double longitude;
        final int routeSegmentIndex;
        final double routeFraction;
        final double distanceAlongRouteMeters;
        final double distanceToRouteMeters;
        final double routeBearingDegrees;

        Candidate(String nodeId, double latitude, double longitude, int routeSegmentIndex, double routeFraction,
                  double distanceAlongRouteMeters, double distanceToRouteMeters, double routeBearingDegrees) {
            this.nodeId = nodeId;
            this.latitude = latitude;
            this.longitude = longitude;
            this.routeSegmentIndex = routeSegmentIndex;
            this.routeFraction = routeFraction;
            this.distanceAlongRouteMeters = distanceAlongRouteMeters;
            this.distanceToRouteMeters = distanceToRouteMeters;
            this.routeBearingDegrees = routeBearingDegrees;
        }
    }

    private static final class CandidateCluster {
        private final List<Candidate> candidates = new ArrayList<>();
        private Candidate bestCandidate;

        CandidateCluster(Candidate candidate) {
            add(candidate);
        }

        void add(Candidate candidate) {
            candidates.add(candidate);
            if (bestCandidate == null || candidate.distanceToRouteMeters < bestCandidate.distanceToRouteMeters) {
                bestCandidate = candidate;
            }
        }

        boolean isNear(Candidate candidate) {
            for (Candidate existing : candidates) {
                double distance = new GeoPoint(existing.latitude, existing.longitude)
                        .distanceToAsDouble(new GeoPoint(candidate.latitude, candidate.longitude));
                if (distance <= CLUSTER_RADIUS_METERS) {
                    return true;
                }
            }
            return false;
        }
    }

    private static final class OverpassResponse {
        List<OverpassElement> elements;
    }

    private static final class OverpassElement {
        String type;
        long id;
        Double lat;
        Double lon;
        List<Long> nodes;
        Map<String, String> tags;
    }

    private static final class OverpassNode {
        final long id;
        final double lat;
        final double lon;

        OverpassNode(long id, double lat, double lon) {
            this.id = id;
            this.lat = lat;
            this.lon = lon;
        }
    }

    private static final class OverpassWay {
        final long id;
        final List<Long> nodes;
        final Map<String, String> tags;

        OverpassWay(long id, List<Long> nodes, Map<String, String> tags) {
            this.id = id;
            this.nodes = nodes;
            this.tags = tags != null ? tags : new HashMap<>();
        }

        String highwayType() {
            return tags.get("highway");
        }
    }

    private static boolean isWalkable(Map<String, String> tags) {
        if (tags == null || tags.isEmpty()) {
            return false;
        }
        String highway = tags.get("highway");
        if (highway == null) {
            return false;
        }
        if ("yes".equals(tags.get("area"))) {
            return false;
        }
        if (!highway.matches("^(footway|path|pedestrian|steps|track|living_street|residential|service)$")) {
            return false;
        }
        String access = tags.get("access");
        if ("private".equals(access) || "no".equals(access) || "destination".equals(access)) {
            return false;
        }
        String foot = tags.get("foot");
        return !"no".equals(foot) && !"private".equals(foot);
    }
}
