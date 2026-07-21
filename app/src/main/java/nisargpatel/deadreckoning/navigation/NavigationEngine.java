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
    private static final String VOICE_TAG = "JunctionVoiceDebug";
    public static final double ROUTE_SNAP_THRESHOLD_METERS = 20.0;
    public static final double JUNCTION_WARNING_THRESHOLD_METERS = 90.0;
    public static final double JUNCTION_DIRECTION_DEFAULT_THRESHOLD_METERS = 35.0;
    public static final double JUNCTION_DIRECTION_BASE_METERS = 20.0;
    public static final double JUNCTION_REACTION_TIME_SECONDS = 5.0;
    public static final double JUNCTION_DIRECTION_MIN_METERS = 20.0;
    public static final double JUNCTION_DIRECTION_MAX_METERS = 50.0;
    public static final double JUNCTION_PASSED_MARGIN_METERS = 3.0;
    public static final double PRECISE_GUIDANCE_MAX_ACCURACY_METERS = 25.0;
    public static final double ROUTE_END_THRESHOLD_METERS = 8.0;
    public static final double BRANCH_MATCH_TOLERANCE_DEGREES = 35.0;
    public static final double TURN_GEOMETRY_LOOKBACK_METRES = 15.0;
    public static final double TURN_GEOMETRY_LOOKAHEAD_METRES = 15.0;
    public static final double TURN_DIRECTION_THRESHOLD_DEGREES = 25.0;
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
        double totalRouteDistance = routeDistanceMeters(travelRoute);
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
        JunctionInstruction junctionInstruction = null;
        double directionThreshold = directionThresholdMeters(location);

        if (snap.distanceMeters > ROUTE_SNAP_THRESHOLD_METERS) {
            routeStatus = RouteStatus.OFF_ROUTE;
            instruction = "You left the saved route.";
            fallbackReason = "off route";
        } else if (totalRouteDistance - progressMeters <= ROUTE_END_THRESHOLD_METERS
                && snap.distanceMeters <= ROUTE_END_THRESHOLD_METERS) {
            routeStatus = RouteStatus.ARRIVED;
            instruction = "Arrived.";
            fallbackReason = "route complete";
        } else {
            routeStatus = RouteStatus.ON_ROUTE;
            if (nextDecisionPoint != null) {
                nextDecisionDistance = Math.max(0, nextDecisionPoint.getDistanceAlongRouteMeters() - progressMeters);
                branchMatch = matchBranch(nextDecisionPoint, travelRoute);
                junctionInstruction = chooseJunctionInstruction(nextDecisionPoint, nextDecisionDistance, branchMatch,
                        hasMovementHistory, state, location, directionThreshold);
                instruction = junctionInstruction.instruction;
                fallbackReason = junctionInstruction.reason;
                turnDelta = branchMatch != null && branchMatch.selectedBranch != null
                        ? branchMatch.turnDeltaDegrees
                        : null;
            }
        }

        String lastInstruction = state != null ? state.getLastInstruction() : null;
        boolean shouldSpeak = junctionInstruction != null && junctionInstruction.speechText != null;
        if (junctionInstruction == null) {
            shouldSpeak = instruction != null && !instruction.equals(lastInstruction);
        }
        if (routeStatus != RouteStatus.ON_ROUTE) {
            shouldSpeak = instruction != null && !instruction.equals(lastInstruction);
        }

        if (state != null) {
            state.setRouteIndex(snap.routeIndex);
            state.setLastRouteDistanceMeters(progressMeters);
            state.setSampleCount(state.getSampleCount() + 1);
            markPassedDecisionPoints(decisionPoints, progressMeters, state);
        }

        logDebug(nextDecisionPoint, snap, branchMatch, instruction, routeStatus, hasMovementHistory);
        logVoiceDebug(nextDecisionPoint, location, progressMeters, nextDecisionDistance, junctionInstruction, directionThreshold);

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
                buildDebugSummary(nextDecisionPoint, snap, branchMatch, instruction, routeStatus, hasMovementHistory, fallbackReason),
                progressMeters,
                junctionInstruction != null ? junctionInstruction.speechText : shouldSpeak ? instruction : null,
                junctionInstruction != null ? junctionInstruction.speechKind : shouldSpeak ? "status" : null,
                junctionInstruction != null && junctionInstruction.warningAlreadySpoken,
                junctionInstruction != null && junctionInstruction.directionAlreadySpoken,
                junctionInstruction != null && junctionInstruction.junctionPassed,
                JUNCTION_WARNING_THRESHOLD_METERS,
                directionThreshold,
                junctionInstruction != null ? junctionInstruction.reason : fallbackReason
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

    private JunctionInstruction chooseJunctionInstruction(DecisionPoint point, double distance, BranchMatch match,
                                                         boolean hasMovementHistory, NavigationState state,
                                                         NavigationLocation location, double directionThresholdMeters) {
        if (point == null) {
            return new JunctionInstruction(null, null, null, "no junction", false, false, false);
        }

        String junctionPrefix = "Decision point";
        String passId = passId(point);
        boolean warningAlreadySpoken = state != null && state.hasWarned(passId);
        boolean directionAlreadySpoken = state != null && state.hasDirected(passId);
        boolean junctionPassed = state != null && state.hasPassed(passId);

        if (state != null && state.requiresExplicitDecisionChoice() && isChoiceDecision(point)) {
            return new JunctionInstruction(null, null, null, "explicit branch choice required",
                    warningAlreadySpoken, directionAlreadySpoken, false);
        }

        if (junctionPassed || distance <= JUNCTION_PASSED_MARGIN_METERS) {
            if (state != null) {
                state.markPassed(passId);
            }
            return new JunctionInstruction(null, null, null, "junction passed", warningAlreadySpoken, directionAlreadySpoken, true);
        }

        if (match == null || match.selectedBranch == null) {
            return fallbackInstruction(junctionPrefix, distance, state, passId, warningAlreadySpoken, directionAlreadySpoken, "no matching branch");
        }

        if (!hasMovementHistory) {
            return fallbackInstruction(junctionPrefix, distance, state, passId, warningAlreadySpoken, directionAlreadySpoken, "insufficient movement history");
        }

        if (!match.confident) {
            return fallbackInstruction(junctionPrefix, distance, state, passId, warningAlreadySpoken, directionAlreadySpoken,
                    String.format(Locale.US, "branch outside tolerance (nearest %.0f° > %.0f°)",
                            match.deltaToOutgoingDegrees, match.toleranceDegrees));
        }

        String directionInstruction = directionInstruction(junctionPrefix, match.direction, match.turnDeltaDegrees);
        if (distance <= directionThresholdMeters) {
            if (!location.isSimulated() && !Float.isNaN(location.getAccuracyMeters())
                    && location.getAccuracyMeters() > PRECISE_GUIDANCE_MAX_ACCURACY_METERS) {
                return fallbackInstruction(junctionPrefix, distance, state, passId, warningAlreadySpoken, directionAlreadySpoken,
                        "poor GPS accuracy delays precise guidance");
            }
            if (!directionAlreadySpoken) {
                if (state != null) {
                    state.markDirected(passId);
                }
                return new JunctionInstruction(directionInstruction, directionInstruction, "direction",
                        "direction threshold reached", warningAlreadySpoken, false, false);
            }
            return new JunctionInstruction(directionInstruction, null, null,
                    "direction already spoken", warningAlreadySpoken, true, false);
        }

        String warning = formatDistanceChoice(distance);
        if (distance <= JUNCTION_WARNING_THRESHOLD_METERS && !warningAlreadySpoken) {
            if (state != null) {
                state.markWarned(passId);
            }
            return new JunctionInstruction(warning, warning, "warning",
                    "warning threshold reached", false, directionAlreadySpoken, false);
        }
        return new JunctionInstruction(warning, null, null,
                distance > JUNCTION_WARNING_THRESHOLD_METERS ? "junction outside warning threshold" : "warning already spoken",
                warningAlreadySpoken, directionAlreadySpoken, false);
    }

    private JunctionInstruction fallbackInstruction(String junctionPrefix, double distance, NavigationState state, String passId,
                                                    boolean warningAlreadySpoken, boolean directionAlreadySpoken, String reason) {
        String text = junctionPrefix + " ahead. Follow the saved route.";
        if (distance <= JUNCTION_WARNING_THRESHOLD_METERS && !warningAlreadySpoken) {
            if (state != null) {
                state.markWarned(passId);
            }
            return new JunctionInstruction(text, text, "warning", reason, false, directionAlreadySpoken, false);
        }
        return new JunctionInstruction(text, null, null, reason, warningAlreadySpoken, directionAlreadySpoken, false);
    }

    private String directionInstruction(String junctionPrefix, Branch.RelativeDirection direction, double turnDeltaDegrees) {
        double absTurnDelta = Math.abs(turnDeltaDegrees);
        if (absTurnDelta >= 55.0 && absTurnDelta < 125.0) {
            return turnInstruction(junctionPrefix, direction);
        }

        if (absTurnDelta >= 15.0 && absTurnDelta < 55.0) {
            return stayInstruction(junctionPrefix, direction);
        }
        if (direction == Branch.RelativeDirection.LEFT || direction == Branch.RelativeDirection.SLIGHT_LEFT) {
            return stayInstruction(junctionPrefix, direction);
        }
        if (direction == Branch.RelativeDirection.RIGHT || direction == Branch.RelativeDirection.SLIGHT_RIGHT) {
            return stayInstruction(junctionPrefix, direction);
        }
        return junctionPrefix + " ahead. Continue straight.";
    }

    private double directionThresholdMeters(NavigationLocation location) {
        if (location != null && location.getSpeedMetersPerSecond() != null) {
            double adaptive = JUNCTION_DIRECTION_BASE_METERS
                    + location.getSpeedMetersPerSecond() * JUNCTION_REACTION_TIME_SECONDS;
            return Math.max(JUNCTION_DIRECTION_MIN_METERS, Math.min(JUNCTION_DIRECTION_MAX_METERS, adaptive));
        }
        return JUNCTION_DIRECTION_DEFAULT_THRESHOLD_METERS;
    }

    private void markPassedDecisionPoints(List<DecisionPoint> decisionPoints, double routeProgressMeters, NavigationState state) {
        if (decisionPoints == null || state == null) {
            return;
        }
        for (DecisionPoint point : decisionPoints) {
            if (point != null && !(state.requiresExplicitDecisionChoice() && isChoiceDecision(point))
                    && point.getDistanceAlongRouteMeters() < routeProgressMeters - JUNCTION_PASSED_MARGIN_METERS) {
                state.markPassed(passId(point));
            }
        }
    }

    private boolean isChoiceDecision(DecisionPoint point) {
        return point != null && point.getBranches() != null && point.getBranches().size() >= 3;
    }

    public static Branch.RelativeDirection directionForTurnAngle(double delta) {
        double abs = Math.abs(delta);
        if (abs < TURN_DIRECTION_THRESHOLD_DEGREES) {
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

    private Branch.RelativeDirection directionForDelta(double delta) {
        return directionForTurnAngle(delta);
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

    private double routeDistanceMeters(List<GeoPoint> route) {
        if (route == null || route.size() < 2) {
            return 0;
        }
        double total = 0;
        for (int i = 1; i < route.size(); i++) {
            total += route.get(i - 1).distanceToAsDouble(route.get(i));
        }
        return total;
    }

    private BranchMatch matchBranch(DecisionPoint point, List<GeoPoint> travelRoute) {
        if (point == null || point.getBranches() == null || point.getBranches().isEmpty()) {
            return null;
        }

        TurnGeometry geometry = turnGeometry(travelRoute, point.getDistanceAlongRouteMeters());
        double incomingBearing = geometry.incomingBearingDegrees;
        double outgoingBearing = geometry.outgoingBearingDegrees;
        Branch selectedBranch = null;
        double selectedDelta = Double.MAX_VALUE;
        for (Branch branch : point.getBranches()) {
            double delta = Math.abs(GeoPathUtils.signedAngleDelta(branch.getBearing(), outgoingBearing));
            if (delta < selectedDelta) {
                selectedDelta = delta;
                selectedBranch = branch;
            }
        }

        double turnDelta = GeoPathUtils.signedAngleDelta(outgoingBearing, incomingBearing);
        Branch.RelativeDirection direction = selectedBranch != null
                ? directionForDelta(turnDelta)
                : Branch.RelativeDirection.UNKNOWN;
        double tolerance = branchMatchToleranceDegrees(point);
        boolean confident = selectedBranch != null && selectedDelta <= tolerance;
        return new BranchMatch(selectedBranch, incomingBearing, outgoingBearing, turnDelta, selectedDelta, direction, confident, tolerance);
    }

    public static TurnGeometry turnGeometry(List<GeoPoint> route, double decisionProgressMeters) {
        GeoPoint decision = pointAlongRoute(route, decisionProgressMeters);
        GeoPoint incoming = pointAlongRoute(route, Math.max(0, decisionProgressMeters - TURN_GEOMETRY_LOOKBACK_METRES));
        GeoPoint outgoing = pointAlongRoute(route, decisionProgressMeters + TURN_GEOMETRY_LOOKAHEAD_METRES);
        double incomingBearing = GeoPathUtils.bearingBetween(incoming, decision);
        double outgoingBearing = GeoPathUtils.bearingBetween(decision, outgoing);
        double angle = GeoPathUtils.signedAngleDelta(outgoingBearing, incomingBearing);
        return new TurnGeometry(incoming, decision, outgoing, incomingBearing, outgoingBearing, angle);
    }

    public static GeoPoint pointAlongRoute(List<GeoPoint> route, double targetDistanceMeters) {
        if (route == null || route.isEmpty()) {
            return null;
        }
        if (route.size() == 1 || targetDistanceMeters <= 0) {
            return route.get(0);
        }
        double travelled = 0;
        for (int i = 1; i < route.size(); i++) {
            GeoPoint start = route.get(i - 1);
            GeoPoint end = route.get(i);
            double segment = start.distanceToAsDouble(end);
            if (travelled + segment >= targetDistanceMeters) {
                double fraction = segment == 0 ? 0 : (targetDistanceMeters - travelled) / segment;
                return interpolate(start, end, Math.max(0, Math.min(1, fraction)));
            }
            travelled += segment;
        }
        return route.get(route.size() - 1);
    }

    private static GeoPoint interpolate(GeoPoint start, GeoPoint end, double fraction) {
        return new GeoPoint(
                start.getLatitude() + (end.getLatitude() - start.getLatitude()) * fraction,
                start.getLongitude() + (end.getLongitude() - start.getLongitude()) * fraction);
    }

    private double branchMatchToleranceDegrees(DecisionPoint point) {
        if (point != null && point.getBranches() != null && point.getBranches().size() == 3) {
            return CLEAR_JUNCTION_BRANCH_MATCH_TOLERANCE_DEGREES;
        }
        return BRANCH_MATCH_TOLERANCE_DEGREES;
    }

    private String formatDistanceChoice(double distance) {
        if (distance <= 10.0) {
            return String.format(Locale.US, "Decision point in %.0f metres.", Math.max(0, distance));
        }
        return "Decision point ahead.";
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
        String incoming = match != null ? String.format(Locale.US, "%.0f°", match.incomingBearingDegrees)
                : String.format(Locale.US, "%.0f°", snap.routeBearingDegrees);
        String delta = match != null ? String.format(Locale.US, "%.0f°", match.turnDeltaDegrees) : "--";
        String confidence = match != null && match.confident ? "HIGH" : "LOW";
        String reason = fallbackReason != null ? fallbackReason
                : (match != null && match.confident ? "confident match" : "branch outside tolerance");
        String nearestBranchDelta = match != null ? String.format(Locale.US, "%.0f°", match.deltaToOutgoingDegrees) : "--";
        String threshold = match != null ? String.format(Locale.US, "%.0f°", match.toleranceDegrees) : "--";
        String branchDetails = describeBranches(point, match);
        return String.format(Locale.US,
                "Junction ID: %s\nPass ID: %s\nType: %s\nIncoming bearing: %s\nOutgoing bearing: %s\nSigned angle: %s\nNearest branch difference: %s\nThreshold: %s\nSelected branch: %s\nBranches: %s\nDistance: %.0f m\nWarning threshold: %.0f m\nDirection threshold: %.0f m\nSegment: %d\nMovement history: %s\nConfidence: %s\nFallback reason: %s\nInstruction: %s\nStatus: %s",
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
                JUNCTION_WARNING_THRESHOLD_METERS,
                JUNCTION_DIRECTION_DEFAULT_THRESHOLD_METERS,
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
            return "At the " + junctionPrefix + ", stay left.";
        }
        if (direction == Branch.RelativeDirection.RIGHT || direction == Branch.RelativeDirection.SLIGHT_RIGHT) {
            return "At the " + junctionPrefix + ", stay right.";
        }
        return junctionPrefix + " ahead.";
    }

    private String turnInstruction(String junctionPrefix, Branch.RelativeDirection direction) {
        if (direction == Branch.RelativeDirection.LEFT || direction == Branch.RelativeDirection.SLIGHT_LEFT) {
            return "At the " + junctionPrefix + ", turn left.";
        }
        if (direction == Branch.RelativeDirection.RIGHT || direction == Branch.RelativeDirection.SLIGHT_RIGHT) {
            return "At the " + junctionPrefix + ", turn right.";
        }
        return junctionPrefix + " ahead.";
    }

    private String passId(DecisionPoint point) {
        if (point == null) {
            return null;
        }
        if (point.getPassId() != null && !point.getPassId().isEmpty()) {
            return point.getPassId();
        }
        return point.getId() + ":" + Math.round(point.getDistanceAlongRouteMeters());
    }

    private void logVoiceDebug(DecisionPoint point, NavigationLocation location, double progressMeters,
                               Double nextDecisionDistance, JunctionInstruction instruction, double directionThresholdMeters) {
        if (point == null) {
            return;
        }
        try {
            Log.d(VOICE_TAG, String.format(Locale.US,
                    "progress=%.1f junction=%.1f distance=%.1f accuracy=%.1f warningThreshold=%.1f directionThreshold=%.1f instructionCreated=%d ttsRequest=-- ttsStart=-- passed=%s suppression=%s finalText=%s",
                    progressMeters,
                    point.getDistanceAlongRouteMeters(),
                    nextDecisionDistance != null ? nextDecisionDistance : Double.NaN,
                    location != null ? location.getAccuracyMeters() : Float.NaN,
                    JUNCTION_WARNING_THRESHOLD_METERS,
                    directionThresholdMeters,
                    System.currentTimeMillis(),
                    instruction != null && instruction.junctionPassed,
                    instruction != null ? instruction.reason : "--",
                    instruction != null && instruction.speechText != null ? instruction.speechText : "--"));
        } catch (RuntimeException ignored) {
            // Unit tests run without Android logging support.
        }
    }

    private static final class BranchMatch {
        final Branch selectedBranch;
        final double incomingBearingDegrees;
        final double outgoingBearingDegrees;
        final double turnDeltaDegrees;
        final double deltaToOutgoingDegrees;
        final Branch.RelativeDirection direction;
        final boolean confident;
        final double toleranceDegrees;

        BranchMatch(Branch selectedBranch, double incomingBearingDegrees, double outgoingBearingDegrees, double turnDeltaDegrees, double deltaToOutgoingDegrees,
                    Branch.RelativeDirection direction, boolean confident, double toleranceDegrees) {
            this.selectedBranch = selectedBranch;
            this.incomingBearingDegrees = incomingBearingDegrees;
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
        final String speechText;
        final String speechKind;
        final String reason;
        final boolean warningAlreadySpoken;
        final boolean directionAlreadySpoken;
        final boolean junctionPassed;

        JunctionInstruction(String instruction, String speechText, String speechKind, String reason,
                            boolean warningAlreadySpoken, boolean directionAlreadySpoken, boolean junctionPassed) {
            this.instruction = instruction;
            this.speechText = speechText;
            this.speechKind = speechKind;
            this.reason = reason;
            this.warningAlreadySpoken = warningAlreadySpoken;
            this.directionAlreadySpoken = directionAlreadySpoken;
            this.junctionPassed = junctionPassed;
        }
    }

    public static final class TurnGeometry {
        public final GeoPoint incomingPoint;
        public final GeoPoint decisionPoint;
        public final GeoPoint outgoingPoint;
        public final double incomingBearingDegrees;
        public final double outgoingBearingDegrees;
        public final double signedTurnAngleDegrees;

        TurnGeometry(GeoPoint incomingPoint, GeoPoint decisionPoint, GeoPoint outgoingPoint,
                     double incomingBearingDegrees, double outgoingBearingDegrees, double signedTurnAngleDegrees) {
            this.incomingPoint = incomingPoint;
            this.decisionPoint = decisionPoint;
            this.outgoingPoint = outgoingPoint;
            this.incomingBearingDegrees = incomingBearingDegrees;
            this.outgoingBearingDegrees = outgoingBearingDegrees;
            this.signedTurnAngleDegrees = signedTurnAngleDegrees;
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
