package nisargpatel.deadreckoning.model;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

public class RouteContextFeature {

    public enum FeatureType {
        TRAIL,
        FOOTPATH,
        PARKING_AREA,
        ROAD,
        SERVICE_ROAD,
        BUILDING,
        SPORTS_FIELD,
        PARK,
        BRIDGE,
        STAIRS,
        STREAM,
        ENTRANCE,
        PEDESTRIAN_AREA,
        UNKNOWN
    }

    public enum RelationToRoute {
        ON_ROUTE,
        THROUGH,
        CROSSES,
        BESIDE,
        NEAR,
        APPROACHES,
        RECONNECTS_TO_SAVED_ROUTE
    }

    private String featureId;
    private FeatureType featureType = FeatureType.UNKNOWN;
    private String name;
    private RelationToRoute relationToRoute = RelationToRoute.NEAR;
    private double startProgressMeters;
    private double endProgressMeters;
    private double nearestDistanceMeters;
    private double confidence;
    private Map<String, String> sourceTags = new HashMap<>();

    public String getFeatureId() {
        return featureId;
    }

    public void setFeatureId(String featureId) {
        this.featureId = featureId;
    }

    public FeatureType getFeatureType() {
        return featureType;
    }

    public void setFeatureType(FeatureType featureType) {
        this.featureType = featureType != null ? featureType : FeatureType.UNKNOWN;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public RelationToRoute getRelationToRoute() {
        return relationToRoute;
    }

    public void setRelationToRoute(RelationToRoute relationToRoute) {
        this.relationToRoute = relationToRoute != null ? relationToRoute : RelationToRoute.NEAR;
    }

    public double getStartProgressMeters() {
        return startProgressMeters;
    }

    public void setStartProgressMeters(double startProgressMeters) {
        this.startProgressMeters = startProgressMeters;
    }

    public double getEndProgressMeters() {
        return endProgressMeters;
    }

    public void setEndProgressMeters(double endProgressMeters) {
        this.endProgressMeters = endProgressMeters;
    }

    public double getNearestDistanceMeters() {
        return nearestDistanceMeters;
    }

    public void setNearestDistanceMeters(double nearestDistanceMeters) {
        this.nearestDistanceMeters = nearestDistanceMeters;
    }

    public double getConfidence() {
        return confidence;
    }

    public void setConfidence(double confidence) {
        this.confidence = confidence;
    }

    public Map<String, String> getSourceTags() {
        return new HashMap<>(sourceTags);
    }

    public void setSourceTags(Map<String, String> sourceTags) {
        this.sourceTags = sourceTags != null ? new HashMap<>(sourceTags) : Collections.emptyMap();
    }
}
