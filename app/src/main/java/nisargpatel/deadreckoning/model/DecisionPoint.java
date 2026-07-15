package nisargpatel.deadreckoning.model;

import java.util.ArrayList;
import java.util.List;

public class DecisionPoint {

    private String id;
    private double latitude;
    private double longitude;
    private int routeSegmentIndex;
    private double routeFraction;
    private double distanceAlongRouteMeters;
    private List<Branch> branches = new ArrayList<>();
    private JunctionType junctionType = JunctionType.UNKNOWN;
    private String passId;
    private boolean uncertain;
    private double distanceToRouteMeters;
    private String osmNodeId;

    public DecisionPoint() {
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public double getLatitude() {
        return latitude;
    }

    public void setLatitude(double latitude) {
        this.latitude = latitude;
    }

    public double getLongitude() {
        return longitude;
    }

    public void setLongitude(double longitude) {
        this.longitude = longitude;
    }

    public int getRouteSegmentIndex() {
        return routeSegmentIndex;
    }

    public void setRouteSegmentIndex(int routeSegmentIndex) {
        this.routeSegmentIndex = routeSegmentIndex;
    }

    public double getRouteFraction() {
        return routeFraction;
    }

    public void setRouteFraction(double routeFraction) {
        this.routeFraction = routeFraction;
    }

    public double getDistanceAlongRouteMeters() {
        return distanceAlongRouteMeters;
    }

    public void setDistanceAlongRouteMeters(double distanceAlongRouteMeters) {
        this.distanceAlongRouteMeters = distanceAlongRouteMeters;
    }

    public List<Branch> getBranches() {
        return branches;
    }

    public void setBranches(List<Branch> branches) {
        this.branches = branches != null ? branches : new ArrayList<>();
    }

    public JunctionType getJunctionType() {
        return junctionType;
    }

    public void setJunctionType(JunctionType junctionType) {
        this.junctionType = junctionType;
    }

    public String getPassId() {
        return passId;
    }

    public void setPassId(String passId) {
        this.passId = passId;
    }

    public boolean isUncertain() {
        return uncertain;
    }

    public void setUncertain(boolean uncertain) {
        this.uncertain = uncertain;
    }

    public double getDistanceToRouteMeters() {
        return distanceToRouteMeters;
    }

    public void setDistanceToRouteMeters(double distanceToRouteMeters) {
        this.distanceToRouteMeters = distanceToRouteMeters;
    }

    public String getOsmNodeId() {
        return osmNodeId;
    }

    public void setOsmNodeId(String osmNodeId) {
        this.osmNodeId = osmNodeId;
    }
}
