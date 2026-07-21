package nisargpatel.deadreckoning.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class RouteContextDescription {

    public enum DataCoverageStatus {
        AVAILABLE,
        NO_SEMANTIC_DATA,
        INCOMPLETE
    }

    private double routeDistanceMeters;
    private List<RouteContextFeature> features = new ArrayList<>();
    private String summaryText;
    private DataCoverageStatus dataCoverageStatus = DataCoverageStatus.NO_SEMANTIC_DATA;
    private RouteBoundingBox contextBounds;
    private int semanticFeatureCount;
    private int matchedFeatureCount;
    private int ignoredFeatureCount;

    public double getRouteDistanceMeters() {
        return routeDistanceMeters;
    }

    public void setRouteDistanceMeters(double routeDistanceMeters) {
        this.routeDistanceMeters = routeDistanceMeters;
    }

    public List<RouteContextFeature> getFeatures() {
        return new ArrayList<>(features);
    }

    public void setFeatures(List<RouteContextFeature> features) {
        this.features = features != null ? new ArrayList<>(features) : Collections.emptyList();
    }

    public String getSummaryText() {
        return summaryText;
    }

    public void setSummaryText(String summaryText) {
        this.summaryText = summaryText;
    }

    public DataCoverageStatus getDataCoverageStatus() {
        return dataCoverageStatus;
    }

    public void setDataCoverageStatus(DataCoverageStatus dataCoverageStatus) {
        this.dataCoverageStatus = dataCoverageStatus != null ? dataCoverageStatus : DataCoverageStatus.NO_SEMANTIC_DATA;
    }

    public RouteBoundingBox getContextBounds() {
        return contextBounds;
    }

    public void setContextBounds(RouteBoundingBox contextBounds) {
        this.contextBounds = contextBounds;
    }

    public int getSemanticFeatureCount() {
        return semanticFeatureCount;
    }

    public void setSemanticFeatureCount(int semanticFeatureCount) {
        this.semanticFeatureCount = semanticFeatureCount;
    }

    public int getMatchedFeatureCount() {
        return matchedFeatureCount;
    }

    public void setMatchedFeatureCount(int matchedFeatureCount) {
        this.matchedFeatureCount = matchedFeatureCount;
    }

    public int getIgnoredFeatureCount() {
        return ignoredFeatureCount;
    }

    public void setIgnoredFeatureCount(int ignoredFeatureCount) {
        this.ignoredFeatureCount = ignoredFeatureCount;
    }
}
