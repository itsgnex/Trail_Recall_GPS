package nisargpatel.deadreckoning.model;

import java.util.LinkedHashSet;
import java.util.Set;

public class OsmNode {

    private String id;
    private double latitude;
    private double longitude;
    private Set<String> connectedNodeIds = new LinkedHashSet<>();

    public OsmNode() {
    }

    public OsmNode(String id, double latitude, double longitude) {
        this.id = id;
        this.latitude = latitude;
        this.longitude = longitude;
    }

    public String getId() {
        return id;
    }

    public double getLatitude() {
        return latitude;
    }

    public double getLongitude() {
        return longitude;
    }

    public Set<String> getConnectedNodeIds() {
        return connectedNodeIds;
    }
}
