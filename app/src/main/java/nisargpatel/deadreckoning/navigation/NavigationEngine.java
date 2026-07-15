package nisargpatel.deadreckoning.navigation;

import android.util.Log;

import org.osmdroid.util.GeoPoint;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import nisargpatel.deadreckoning.model.Branch;
import nisargpatel.deadreckoning.model.DecisionPoint;
import nisargpatel.deadreckoning.model.JunctionType;
import nisargpatel.deadreckoning.model.RouteStatus;
import nisargpatel.deadreckoning.util.GeoPathUtils;

public class NavigationEngine {

    private static final String TAG = "JunctionDebug";
    public static final double ROUTE_SNAP_THRESHOLD_METERS = 20.0;
    public static final double JUNCTION_APPROACH_THRESHOLD_METERS = 30.0;
    public static final double JUNCTION_TURN_THRESHOLD_METERS = 12.0;
    public static final double ROUTE_END_THRESHOLD_METERS = 8.0;
    public static final double BRANCH_MATCH_TOLERANCE_DEGREES = 35.0;
    private static final double CLEAR_JUNCTION_BRANCH_MATCH_TOLERANCE_DEGREES = 50.0;
    private static final double JUNCTION_LOOKAHEAD_METERS = 0.5;

    public GuidanceResult evaluate(List<GeoPoint> travelRoute,
                                   NavigationLocation location,
                                   List<DecisionPoint> decisionPoints,
                                   NavigationState state) {
        if (travelRoute == null || travelRoute.isEmpty() || location == null) {
            return new GuidanceResult(null, Double.NaN, null, null, RouteStatus.OFF_ROUTE, false, null, null, -1, null);
        }

        GeoPoint point = location.toGeoPoint();
        SnapResult snap = snapToRoute(point, travelRoute);
        double previousRouteDistance = state != null ? state.getLastRouteDistanceMeters() : Double.NaN;
        double progressMeters = Double.isNaN(previousRouteDistance)
                ? snap.routeDistanceMeters
                : Math.max(snap.routeDistanceMeters, previousRouteDistance - 1.0);
        boolean hasMovementHistory = state != null && state.getSampleCount() > 0;
        DecisionPoint nextDecisionPoint = findNextDecisionPoint(decisionPoints, progressMeters);
        RouteStatus routeStatus;
        String instruction = null;
        String fallbackReason = null;
        Double turnDelta = null;
        Double routeBearing = snap.routeBearingDegrees;
        Double nextDecisionDistance = null;
        BranchMatch branchMatch = null;

        if (snap.distanceMeters > ROUTE_SNAP_THRESHOLD_METERS) {
            routeStatus = RouteStatus.OFF_ROUTE;
            instruction = "You left the saved route.";
            fallbackReason = "off route";
        } else if (snap.routeIndex >= travelRoute.size() - 1 && snap.distanceMeters <= ROUTE_END_THRESHOLD_METERS) {
            routeStatus = RouteStatus.ARRIVED;
            instruction = "Arrived.";
            fallbackReason = "route complete";
        } else {
            routeStatus = RouteStatus.ON_ROUTE;
            if (nextDecisionPoint != null) {
                nextDecisionDistance = Math.max(0, nextDecisionPoint.getDistanceAlongRouteMeters() - progressMeters);
                branchMatch = matchBranch(nextDecisionPoint, travelRoute, snap.routeBearingDegrees);
                JunctionInstruction junctionInstruction = chooseJunctionInstruction(nextDecisionPoint, snap, branchMatch, hasMovementHistory);
                instruction = junctionInstruction.instruction;
                fallbackReason = junctionInstruction.reason;
                turnDelta = branchMatch != null && branchMatch.selectedBranch != null
                        ? branchMatch.turnDeltaDegrees
                        : null;
            }
        }

        String lastInstruction = state != null ? state.getLastInstruction() : null;
        boolean shouldSpeak = instruction != null && !instruction.equals(lastInstruction);
        if (routeStatus != RouteStatus.ON_ROUTE) {
            shouldSpeak = instruction != null && !instruction.equals(lastInstruction);
        }

        if (state != null) {
            state.setRouteIndex(snap.routeIndex);
            state.setLastRouteDistanceMeters(progressMeters);
            state.setSampleCount(state.getSampleCount() + 1);
        }

        logDebug(nextDecisionPoint, snap, branchMatch, instruction, routeStatus, hasMovementHistory);

        return new GuidanceResult(
                instruction,
                snap.distanceMeters,
                nextDecisionDistance,
                nextDecisionPoint,
                routeStatus,
                shouldSpeak,
                turnDelta,
                routeBearing,
                snap.routeIndex,
                buildDebugSummary(nextDecisionPoint, snap, branchMatch, instruction, routeStatus, hasMovementHistory, fallbackReason)
        );
    }

    public SnapResult snapToRoute(GeoPoint point, List<GeoPoint> route) {
        if (route == null || route.isEmpty()) {
            return new SnapResult(0, point, Double.POSITIVE_INFINITY, 0.0, 0.0, 0.0, 0);
        }
        if (route.size() == 1) {
            return new SnapResult(0, route.get(0), point.distanceToAsDouble(route.get(0)), 0.0, 0.0, 0.0, 0);
        }

        double bestDistance = Double.POSITIVE_INFINITY;
        GeoPoint bestPoint = route.get(0);
        int bestIndex = 0;
        double bestFraction = 0;
        double bestRouteDistance = 0;
        double[] cumulative = cumulativeDistances(route);

        for (int i = 0; i < route.size() - 1; i++) {
            GeoPoint a = route.get(i);
            GeoPoint b = route.get(i + 1);
            GeoPoint snapped = GeoPathUtils.projectPointToSegment(point, a, b);
            double dist = point.distanceToAsDouble(snapped);
            if (dist < bestDistance) {
                bestDistance = dist;
                bestPoint = snapped;
                bestIndex = i + 1;
                double segmentDistance = a.distanceToAsDouble(b);
                bestFraction = segmentDistance == 0 ? 0 : a.distanceToAsDouble(snapped) / segmentDistance;
                bestRouteDistance = cumulative[i] + (segmentDistance * bestFraction);
            }
        }

        double routeBearing = bestIndex < route.size()
                ? GeoPathUtils.bearingBetween(route.get(Math.max(0, bestIndex - 1)), route.get(bestIndex))
                : 0;
        return new SnapResult(bestIndex, bestPoint, bestDistance, bestRouteDistance, routeBearing, 0.0, bestFraction);
    }

    private JunctionInstruction chooseJunctionInstruction(DecisionPoint point, SnapResult snap, BranchMatch match, boolean hasMovementHistory) {
        if (point == null) {
            return new JunctionInstruction(null, "no junction");
        }

        double distance = Math.max(0, point.getDistanceAlongRouteMeters() - snap.routeDistanceMeters);
        String junctionPrefix = formatJunctionPrefix(point.getJunctionType());
        if (match == null || match.selectedBranch == null) {
            return new JunctionInstruction(junctionPrefix + " ahead. Follow the saved route.", "no matching branch");
        }

        if (!hasMovementHistory) {
            return new JunctionInstruction(junctionPrefix + " ahead. Follow the saved route.", "insufficient movement history");
        }

        if (!match.confident) {
            return new JunctionInstruction(
                    junctionPrefix + " ahead. Follow the saved route.",
                    String.format(Locale.US, "branch outside tolerance (nearest %.0f° > %.0f°)",
                            match.deltaToOutgoingDegrees, match.toleranceDegrees));
        }

        if (distance > JUNCTION_APPROACH_THRESHOLD_METERS) {
            return new JunctionInstruction(junctionPrefix + " ahead.", "junction still ahead");
        }

        Branch.RelativeDirection direction = match.direction;
        double absTurnDelta = Math.abs(match.turnDeltaDegrees);
        if (absTurnDelta >= 15.0 && absTurnDelta < 55.0) {
            if (distance > JUNCTION_TURN_THRESHOLD_METERS) {
                return new JunctionInstruction(stayInstruction(junctionPrefix, direction), "confident stay instruction");
            }
            return new JunctionInstruction(turnInstruction(junctionPrefix, direction), "confident turn instruction");
        }

        if (absTurnDelta >= 55.0 && absTurnDelta < 125.0) {
            return new JunctionInstruction(turnInstruction(junctionPrefix, direction), "confident turn instruction");
        }

        if (direction == Branch.RelativeDirection.LEFT || direction == Branch.RelativeDirection.SLIGHT_LEFT) {
            return new JunctionInstruction(stayInstruction(junctionPrefix, direction), "confident stay instruction");
        }
        if (direction == Branch.RelativeDirection.RIGHT || direction == Branch.RelativeDirection.SLIGHT_RIGHT) {
            return new JunctionInstruction(stayInstruction(junctionPrefix, direction), "confident stay instruction");
        }
        return new JunctionInstruction(junctionPrefix + " ahead. Follow the saved route.", "unsupported turn angle");
    }

    private Branch.RelativeDirection directionForDelta(double delta) {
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

    private DecisionPoint findNextDecisionPoint(List<DecisionPoint> decisionPoints, double routeDistanceMeters) {
        if (decisionPoints == null || decisionPoints.isEmpty()) {
            return null;
        }
        return decisionPoints.stream()
                .filter(point -> point.getDistanceAlongRouteMeters() > routeDistanceMeters + 1.0)
                .min(Comparator.comparingDouble(DecisionPoint::getDistanceAlongRouteMeters))
                .orElse(null);
    }

    private double[] cumulativeDistances(List<GeoPoint> route) {
        double[] cumulative = new double[route.size()];
        double total = 0;
        cumulative[0] = 0;
        for (int i = 1; i < route.size(); i++) {
            total += route.get(i - 1).distanceToAsDouble(route.get(i));
            cumulative[i] = total;
        }
        return cumulative;
    }

    private BranchMatch matchBranch(DecisionPoint point, List<GeoPoint> travelRoute, double incomingBearingDegrees) {
        if (point == null || point.getBranches() == null || point.getBranches().isEmpty()) {
            return null;
        }

        double outgoingBearing = GeoPathUtils.bearingAlongRoute(travelRoute, point.getDistanceAlongRouteMeters() + JUNCTION_LOOKAHEAD_METERS);
        Branch selectedBranch = null;
        double selectedDelta = Double.MAX_VALUE;
        for (Branch branch : point.getBranches()) {
            double delta = Math.abs(GeoPathUtils.signedAngleDelta(branch.getBearing(), outgoingBearing));
            if (delta < selectedDelta) {
                selectedDelta = delta;
                selectedBranch = branch;
            }
        }

        double turnDelta = GeoPathUtils.signedAngleDelta(outgoingBearing, incomingBearingDegrees);
        Branch.RelativeDirection direction = selectedBranch != null
                ? directionForDelta(turnDelta)
                : Branch.RelativeDirection.UNKNOWN;
        double tolerance = branchMatchToleranceDegrees(point);
        boolean confident = selectedBranch != null && selectedDelta <= tolerance;
        return new BranchMatch(selectedBranch, outgoingBearing, turnDelta, selectedDelta, direction, confident, tolerance);
    }

    private double branchMatchToleranceDegrees(DecisionPoint point) {
        if (point != null && point.getBranches() != null && point.getBranches().size() == 3) {
            return CLEAR_JUNCTION_BRANCH_MATCH_TOLERANCE_DEGREES;
        }
        return BRANCH_MATCH_TOLERANCE_DEGREES;
    }

    private String formatJunctionPrefix(JunctionType type) {
        if (type == null) {
            return "Junction";
        }
        switch (type) {
            case Y_JUNCTION:
                return "Y-junction";
            case T_JUNCTION:
                return "T-junction";
            case THREE_WAY:
                return "Three-way junction";
            case CROSSROAD:
            case FOUR_WAY:
                return "Crossroads";
            case COMPLEX:
                return "Complex junction";
            default:
                return "Junction";
        }
    }

    private void logDebug(DecisionPoint point, SnapResult snap, BranchMatch match, String instruction,
                          RouteStatus routeStatus, boolean hasMovementHistory) {
        String summary = buildDebugSummary(point, snap, match, instruction, routeStatus, hasMovementHistory, null);
        if (summary != null) {
            try {
                Log.d(TAG, summary.replace('\n', ' '));
            } catch (RuntimeException ignored) {
                // Unit tests run without Android logging support.
            }
        }
    }

    private String buildDebugSummary(DecisionPoint point, SnapResult snap, BranchMatch match, String instruction,
                                     RouteStatus routeStatus, boolean hasMovementHistory, String fallbackReason) {
        if (point == null) {
            return null;
        }
        double distance = Math.max(0, point.getDistanceAlongRouteMeters() - snap.routeDistanceMeters);
        String selected = match != null && match.selectedBranch != null
                ? String.format(Locale.US, "%s %.0f°", match.selectedBranch.getNodeId(), match.selectedBranch.getBearing())
                : "--";
        String outgoing = match != null ? String.format(Locale.US, "%.0f°", match.outgoingBearingDegrees) : "--";
        String incoming = String.format(Locale.US, "%.0f°", snap.routeBearingDegrees);
        String delta = match != null ? String.format(Locale.US, "%.0f°", match.turnDeltaDegrees) : "--";
        String confidence = match != null && match.confident ? "HIGH" : "LOW";
        String reason = fallbackReason != null ? fallbackReason
                : (match != null && match.confident ? "confident match" : "branch outside tolerance");
        String nearestBranchDelta = match != null ? String.format(Locale.US, "%.0f°", match.deltaToOutgoingDegrees) : "--";
        String threshold = match != null ? String.format(Locale.US, "%.0f°", match.toleranceDegrees) : "--";
        String branchDetails = describeBranches(point, match);
        return String.format(Locale.US,
                "Junction ID: %s\nPass ID: %s\nType: %s\nIncoming bearing: %s\nOutgoing bearing: %s\nSigned angle: %s\nNearest branch difference: %s\nThreshold: %s\nSelected branch: %s\nBranches: %s\nDistance: %.0f m\nSegment: %d\nMovement history: %s\nConfidence: %s\nFallback reason: %s\nInstruction: %s\nStatus: %s",
                point.getId(),
                point.getPassId(),
                point.getJunctionType(),
                incoming,
                outgoing,
                delta,
                nearestBranchDelta,
                threshold,
                selected,
                branchDetails,
                distance,
                point.getRouteSegmentIndex(),
                hasMovementHistory ? "yes" : "no",
                confidence,
                reason,
                instruction != null ? instruction : "--",
                routeStatus);
    }

    private String describeBranches(DecisionPoint point, BranchMatch match) {
        if (point == null || point.getBranches() == null || point.getBranches().isEmpty()) {
            return "--";
        }
        List<String> values = new ArrayList<>();
        for (Branch branch : point.getBranches()) {
            if (branch == null) {
                continue;
            }
            double delta = match != null
                    ? Math.abs(GeoPathUtils.signedAngleDelta(branch.getBearing(), match.outgoingBearingDegrees))
                    : Double.NaN;
            String label = String.format(Locale.US, "%s %.0f° (Δ %.0f°)%s",
                    branch.getNodeId(),
                    branch.getBearing(),
                    delta,
                    branch.isSavedRouteBranch() ? " saved" : "");
            values.add(label);
        }
        return values.isEmpty() ? "--" : String.join(" | ", values);
    }

    private String stayInstruction(String junctionPrefix, Branch.RelativeDirection direction) {
        if (direction == Branch.RelativeDirection.LEFT || direction == Branch.RelativeDirection.SLIGHT_LEFT) {
            return junctionPrefix + " ahead. Stay left.";
        }
        if (direction == Branch.RelativeDirection.RIGHT || direction == Branch.RelativeDirection.SLIGHT_RIGHT) {
            return junctionPrefix + " ahead. Stay right.";
        }
        return junctionPrefix + " ahead.";
    }

    private String turnInstruction(String junctionPrefix, Branch.RelativeDirection direction) {
        if (direction == Branch.RelativeDirection.LEFT || direction == Branch.RelativeDirection.SLIGHT_LEFT) {
            return junctionPrefix + " ahead. Turn left.";
        }
        if (direction == Branch.RelativeDirection.RIGHT || direction == Branch.RelativeDirection.SLIGHT_RIGHT) {
            return junctionPrefix + " ahead. Turn right.";
        }
        return junctionPrefix + " ahead.";
    }

    private static final class BranchMatch {
        final Branch selectedBranch;
        final double outgoingBearingDegrees;
        final double turnDeltaDegrees;
        final double deltaToOutgoingDegrees;
        final Branch.RelativeDirection direction;
        final boolean confident;
        final double toleranceDegrees;

        BranchMatch(Branch selectedBranch, double outgoingBearingDegrees, double turnDeltaDegrees, double deltaToOutgoingDegrees,
                    Branch.RelativeDirection direction, boolean confident, double toleranceDegrees) {
            this.selectedBranch = selectedBranch;
            this.outgoingBearingDegrees = outgoingBearingDegrees;
            this.turnDeltaDegrees = turnDeltaDegrees;
            this.deltaToOutgoingDegrees = deltaToOutgoingDegrees;
            this.direction = direction;
            this.confident = confident;
            this.toleranceDegrees = toleranceDegrees;
        }
    }

    private static final class JunctionInstruction {
        final String instruction;
        final String reason;

        JunctionInstruction(String instruction, String reason) {
            this.instruction = instruction;
            this.reason = reason;
        }
    }

    public static final class SnapResult {
        public final int routeIndex;
        public final GeoPoint snappedPoint;
        public final double distanceMeters;
        public final double routeDistanceMeters;
        public final double routeBearingDegrees;
        public final double turnDeltaDegrees;
        public final double routeFraction;

        public SnapResult(int routeIndex, GeoPoint snappedPoint, double distanceMeters,
                          double routeDistanceMeters, double routeBearingDegrees,
                          double turnDeltaDegrees, double routeFraction) {
            this.routeIndex = routeIndex;
            this.snappedPoint = snappedPoint;
            this.distanceMeters = distanceMeters;
            this.routeDistanceMeters = routeDistanceMeters;
            this.routeBearingDegrees = routeBearingDegrees;
            this.turnDeltaDegrees = turnDeltaDegrees;
            this.routeFraction = routeFraction;
        }
    }
}
