package nisargpatel.deadreckoning.navigation;

public class NavigationState {

    private int routeIndex = -1;
    private int nextDecisionPointIndex = -1;
    private String lastInstruction;
    private String lastDecisionPointId;
    private boolean arrived;
    private double lastRouteDistanceMeters = Double.NaN;
    private int sampleCount;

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
}
