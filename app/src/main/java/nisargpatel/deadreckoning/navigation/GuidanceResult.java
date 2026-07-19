package nisargpatel.deadreckoning.navigation;

import nisargpatel.deadreckoning.model.DecisionPoint;
import nisargpatel.deadreckoning.model.RouteStatus;

public class GuidanceResult {

    private final String instruction;
    private final double distanceToRouteMeters;
    private final Double distanceToNextDecisionPointMeters;
    private final DecisionPoint nextDecisionPoint;
    private final RouteStatus routeStatus;
    private final boolean shouldSpeak;
    private final Double turnDeltaDegrees;
    private final Double routeBearingDegrees;
    private final int routeIndex;
    private final String debugSummary;
    private final double routeProgressMeters;
    private final String speechText;
    private final String speechKind;
    private final boolean warningAlreadySpoken;
    private final boolean directionAlreadySpoken;
    private final boolean junctionPassed;
    private final double warningThresholdMeters;
    private final double directionThresholdMeters;
    private final String suppressionReason;

    public GuidanceResult(String instruction,
                          double distanceToRouteMeters,
                          Double distanceToNextDecisionPointMeters,
                          DecisionPoint nextDecisionPoint,
                          RouteStatus routeStatus,
                          boolean shouldSpeak,
                          Double turnDeltaDegrees,
                          Double routeBearingDegrees,
                          int routeIndex,
                          String debugSummary) {
        this(instruction, distanceToRouteMeters, distanceToNextDecisionPointMeters, nextDecisionPoint,
                routeStatus, shouldSpeak, turnDeltaDegrees, routeBearingDegrees, routeIndex, debugSummary,
                Double.NaN, shouldSpeak ? instruction : null, shouldSpeak ? "status" : null,
                false, false, false, Double.NaN, Double.NaN, null);
    }

    public GuidanceResult(String instruction,
                          double distanceToRouteMeters,
                          Double distanceToNextDecisionPointMeters,
                          DecisionPoint nextDecisionPoint,
                          RouteStatus routeStatus,
                          boolean shouldSpeak,
                          Double turnDeltaDegrees,
                          Double routeBearingDegrees,
                          int routeIndex,
                          String debugSummary,
                          double routeProgressMeters,
                          String speechText,
                          String speechKind,
                          boolean warningAlreadySpoken,
                          boolean directionAlreadySpoken,
                          boolean junctionPassed,
                          double warningThresholdMeters,
                          double directionThresholdMeters,
                          String suppressionReason) {
        this.instruction = instruction;
        this.distanceToRouteMeters = distanceToRouteMeters;
        this.distanceToNextDecisionPointMeters = distanceToNextDecisionPointMeters;
        this.nextDecisionPoint = nextDecisionPoint;
        this.routeStatus = routeStatus;
        this.shouldSpeak = shouldSpeak;
        this.turnDeltaDegrees = turnDeltaDegrees;
        this.routeBearingDegrees = routeBearingDegrees;
        this.routeIndex = routeIndex;
        this.debugSummary = debugSummary;
        this.routeProgressMeters = routeProgressMeters;
        this.speechText = speechText;
        this.speechKind = speechKind;
        this.warningAlreadySpoken = warningAlreadySpoken;
        this.directionAlreadySpoken = directionAlreadySpoken;
        this.junctionPassed = junctionPassed;
        this.warningThresholdMeters = warningThresholdMeters;
        this.directionThresholdMeters = directionThresholdMeters;
        this.suppressionReason = suppressionReason;
    }

    public String getInstruction() {
        return instruction;
    }

    public double getDistanceToRouteMeters() {
        return distanceToRouteMeters;
    }

    public Double getDistanceToNextDecisionPointMeters() {
        return distanceToNextDecisionPointMeters;
    }

    public DecisionPoint getNextDecisionPoint() {
        return nextDecisionPoint;
    }

    public RouteStatus getRouteStatus() {
        return routeStatus;
    }

    public boolean shouldSpeak() {
        return shouldSpeak;
    }

    public Double getTurnDeltaDegrees() {
        return turnDeltaDegrees;
    }

    public Double getRouteBearingDegrees() {
        return routeBearingDegrees;
    }

    public int getRouteIndex() {
        return routeIndex;
    }

    public String getDebugSummary() {
        return debugSummary;
    }

    public double getRouteProgressMeters() {
        return routeProgressMeters;
    }

    public String getSpeechText() {
        return speechText;
    }

    public String getSpeechKind() {
        return speechKind;
    }

    public boolean isWarningAlreadySpoken() {
        return warningAlreadySpoken;
    }

    public boolean isDirectionAlreadySpoken() {
        return directionAlreadySpoken;
    }

    public boolean isJunctionPassed() {
        return junctionPassed;
    }

    public double getWarningThresholdMeters() {
        return warningThresholdMeters;
    }

    public double getDirectionThresholdMeters() {
        return directionThresholdMeters;
    }

    public String getSuppressionReason() {
        return suppressionReason;
    }
}
