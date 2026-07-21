package nisargpatel.deadreckoning.model;

import org.osmdroid.util.GeoPoint;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class DeveloperRoute {

    public enum Source {
        DRAWN,
        GPX
    }

    private String id = UUID.randomUUID().toString();
    private String name;
    private long createdAt = System.currentTimeMillis();
    private long updatedAt = System.currentTimeMillis();
    private Source source = Source.DRAWN;
    private List<GeoPoint> originalPoints = new ArrayList<>();
    private List<GeoPoint> simulationPoints = new ArrayList<>();
    private GeoPoint startPoint;
    private GeoPoint destinationPoint;
    private RouteBoundingBox boundingBox;
    private String osmCacheStatus = "Not processed";
    private List<DecisionPoint> decisionPoints = new ArrayList<>();
    private String osmRawJson;
    private RouteBoundingBox osmCacheBounds;
    private long osmFetchTimestamp;
    private int osmCacheExpansionLevel;

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
        touch();
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(long createdAt) {
        this.createdAt = createdAt;
    }

    public long getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(long updatedAt) {
        this.updatedAt = updatedAt;
    }

    public Source getSource() {
        return source;
    }

    public void setSource(Source source) {
        this.source = source;
        touch();
    }

    public List<GeoPoint> getOriginalPoints() {
        return originalPoints;
    }

    public void setOriginalPoints(List<GeoPoint> originalPoints) {
        this.originalPoints = originalPoints != null ? originalPoints : new ArrayList<>();
        syncEndpointsFromOriginalPoints();
        touch();
    }

    public List<GeoPoint> getSimulationPoints() {
        return simulationPoints;
    }

    public void setSimulationPoints(List<GeoPoint> simulationPoints) {
        this.simulationPoints = simulationPoints != null ? simulationPoints : new ArrayList<>();
        touch();
    }

    public GeoPoint getStartPoint() {
        if (startPoint != null) {
            return startPoint;
        }
        return originalPoints != null && !originalPoints.isEmpty() ? originalPoints.get(0) : null;
    }

    public void setStartPoint(GeoPoint startPoint) {
        this.startPoint = startPoint;
        touch();
    }

    public GeoPoint getDestinationPoint() {
        if (destinationPoint != null) {
            return destinationPoint;
        }
        return originalPoints != null && !originalPoints.isEmpty() ? originalPoints.get(originalPoints.size() - 1) : null;
    }

    public void setDestinationPoint(GeoPoint destinationPoint) {
        this.destinationPoint = destinationPoint;
        touch();
    }

    public boolean hasValidEndpoints() {
        return getStartPoint() != null && getDestinationPoint() != null;
    }

    public void syncEndpointsFromOriginalPoints() {
        if (originalPoints == null || originalPoints.isEmpty()) {
            startPoint = null;
            destinationPoint = null;
            return;
        }
        startPoint = originalPoints.get(0);
        destinationPoint = originalPoints.get(originalPoints.size() - 1);
    }

    public RouteBoundingBox getBoundingBox() {
        return boundingBox;
    }

    public void setBoundingBox(RouteBoundingBox boundingBox) {
        this.boundingBox = boundingBox;
        touch();
    }

    public String getOsmCacheStatus() {
        return osmCacheStatus;
    }

    public void setOsmCacheStatus(String osmCacheStatus) {
        this.osmCacheStatus = osmCacheStatus;
        touch();
    }

    public List<DecisionPoint> getDecisionPoints() {
        return decisionPoints;
    }

    public void setDecisionPoints(List<DecisionPoint> decisionPoints) {
        this.decisionPoints = decisionPoints != null ? decisionPoints : new ArrayList<>();
        touch();
    }

    public String getOsmRawJson() {
        return osmRawJson;
    }

    public void setOsmRawJson(String osmRawJson) {
        this.osmRawJson = osmRawJson;
        touch();
    }

    public RouteBoundingBox getOsmCacheBounds() {
        return osmCacheBounds;
    }

    public void setOsmCacheBounds(RouteBoundingBox osmCacheBounds) {
        this.osmCacheBounds = osmCacheBounds;
        touch();
    }

    public long getOsmFetchTimestamp() {
        return osmFetchTimestamp;
    }

    public void setOsmFetchTimestamp(long osmFetchTimestamp) {
        this.osmFetchTimestamp = osmFetchTimestamp;
        touch();
    }

    public int getOsmCacheExpansionLevel() {
        return osmCacheExpansionLevel;
    }

    public void setOsmCacheExpansionLevel(int osmCacheExpansionLevel) {
        this.osmCacheExpansionLevel = osmCacheExpansionLevel;
        touch();
    }

    public void touch() {
        this.updatedAt = System.currentTimeMillis();
    }
}
