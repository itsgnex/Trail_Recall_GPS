package nisargpatel.deadreckoning.model;

public class OsmEdge {

    private String fromNodeId;
    private String toNodeId;
    private long wayId;
    private String highwayType;

    public OsmEdge() {
    }

    public OsmEdge(String fromNodeId, String toNodeId, long wayId, String highwayType) {
        this.fromNodeId = fromNodeId;
        this.toNodeId = toNodeId;
        this.wayId = wayId;
        this.highwayType = highwayType;
    }

    public String getFromNodeId() {
        return fromNodeId;
    }

    public String getToNodeId() {
        return toNodeId;
    }

    public long getWayId() {
        return wayId;
    }

    public String getHighwayType() {
        return highwayType;
    }
}
