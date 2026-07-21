package nisargpatel.deadreckoning.navigation;

import java.util.HashSet;
import java.util.Set;

public class NavigationState {

    private int routeIndex = -1;
    private int nextDecisionPointIndex = -1;
    private String lastInstruction;
    private String lastDecisionPointId;
    private boolean arrived;
    private double lastRouteDistanceMeters = Double.NaN;
    private int sampleCount;
    private boolean requireExplicitDecisionChoice;
    private final Set<String> warnedJunctionPassIds = new HashSet<>();
    private final Set<String> directedJunctionPassIds = new HashSet<>();
    private final Set<String> passedJunctionPassIds = new HashSet<>();

    public int getRouteIndex() {
        return routeIndex;
    }

    public void setRouteIndex(int routeIndex) {
        this.routeIndex = routeIndex;
    }

    public int getNextDecisionPointIndex() {
        return nextDecisionPointIndex;
    }

    public void setNextDecisionPointIndex(int nextDecisionPointIndex) {
        this.nextDecisionPointIndex = nextDecisionPointIndex;
    }

    public String getLastInstruction() {
        return lastInstruction;
    }

    public void setLastInstruction(String lastInstruction) {
        this.lastInstruction = lastInstruction;
    }

    public String getLastDecisionPointId() {
        return lastDecisionPointId;
    }

    public void setLastDecisionPointId(String lastDecisionPointId) {
        this.lastDecisionPointId = lastDecisionPointId;
    }

    public boolean isArrived() {
        return arrived;
    }

    public void setArrived(boolean arrived) {
        this.arrived = arrived;
    }

    public double getLastRouteDistanceMeters() {
        return lastRouteDistanceMeters;
    }

    public void setLastRouteDistanceMeters(double lastRouteDistanceMeters) {
        this.lastRouteDistanceMeters = lastRouteDistanceMeters;
    }

    public int getSampleCount() {
        return sampleCount;
    }

    public void setSampleCount(int sampleCount) {
        this.sampleCount = sampleCount;
    }

    public boolean requiresExplicitDecisionChoice() {
        return requireExplicitDecisionChoice;
    }

    public void setRequireExplicitDecisionChoice(boolean requireExplicitDecisionChoice) {
        this.requireExplicitDecisionChoice = requireExplicitDecisionChoice;
    }

    public boolean hasWarned(String passId) {
        return warnedJunctionPassIds.contains(passId);
    }

    public void markWarned(String passId) {
        if (passId != null) {
            warnedJunctionPassIds.add(passId);
        }
    }

    public boolean hasDirected(String passId) {
        return directedJunctionPassIds.contains(passId);
    }

    public void markDirected(String passId) {
        if (passId != null) {
            directedJunctionPassIds.add(passId);
        }
    }

    public boolean hasPassed(String passId) {
        return passedJunctionPassIds.contains(passId);
    }

    public void markPassed(String passId) {
        if (passId != null) {
            passedJunctionPassIds.add(passId);
        }
    }
}
