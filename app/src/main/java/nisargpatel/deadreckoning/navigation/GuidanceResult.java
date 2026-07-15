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
}
