package nisargpatel.deadreckoning.model;

public class Branch {

    public enum RelativeDirection {
        LEFT,
        RIGHT,
        SLIGHT_LEFT,
        SLIGHT_RIGHT,
        STRAIGHT,
        UTURN,
        UNKNOWN
    }

    private String nodeId;
    private double bearing;
    private RelativeDirection relativeDirection = RelativeDirection.UNKNOWN;
    private boolean savedRouteBranch;
    private boolean explored;
    private String highwayType;

    public Branch() {
    }

    public Branch(String nodeId, double bearing, String highwayType) {
        this.nodeId = nodeId;
        this.bearing = bearing;
        this.highwayType = highwayType;
    }

    public String getNodeId() {
        return nodeId;
    }

    public void setNodeId(String nodeId) {
        this.nodeId = nodeId;
    }

    public double getBearing() {
        return bearing;
    }

    public void setBearing(double bearing) {
        this.bearing = bearing;
    }

    public RelativeDirection getRelativeDirection() {
        return relativeDirection;
    }

    public void setRelativeDirection(RelativeDirection relativeDirection) {
        this.relativeDirection = relativeDirection;
    }

    public boolean isSavedRouteBranch() {
        return savedRouteBranch;
    }

    public void setSavedRouteBranch(boolean savedRouteBranch) {
        this.savedRouteBranch = savedRouteBranch;
    }

    public boolean isExplored() {
        return explored;
    }

    public void setExplored(boolean explored) {
        this.explored = explored;
    }

    public String getHighwayType() {
        return highwayType;
    }

    public void setHighwayType(String highwayType) {
        this.highwayType = highwayType;
    }
}
