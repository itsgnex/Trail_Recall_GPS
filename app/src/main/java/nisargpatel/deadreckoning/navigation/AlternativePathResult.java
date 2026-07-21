package nisargpatel.deadreckoning.navigation;

import org.osmdroid.util.GeoPoint;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class AlternativePathResult {

    public enum Status {
        REACHES_DESTINATION,
        RECONNECTS_TO_SAVED_ROUTE,
        SAME_TIME,
        DOES_NOT_CONNECT,
        UNCERTAIN,
        CONFIRMED_DEAD_END,
        NO_ROUTE_WITHIN_LIMIT,
        INSUFFICIENT_MAP_DATA,
        INSUFFICIENT_MAP_COVERAGE,
        SEARCH_LIMIT_REACHED,
        AMBIGUOUS_BRANCH
    }

    private final Status status;
    private final String branchDirection;
    private final boolean reachesDestination;
    private final boolean reconnectsToSavedRoute;
    private final double reconnectProgressMeters;
    private final double totalDistanceMeters;
    private final double savedRemainingDistanceMeters;
    private final double extraDistanceMeters;
    private final double estimatedMinutes;
    private final double extraMinutes;
    private final double confidence;
    private final String reason;
    private final int graphNodeCount;
    private final String startNodeId;
    private final String destinationNodeId;
    private final String reconnectNodeId;
    private final List<GeoPoint> pathPoints;
    private final int exploredNodeCount;
    private final boolean searchLimitReached;
    private final List<String> terminalNodeIds;
    private final double nearestBoundaryDistanceMeters;

    public AlternativePathResult(Status status,
                                 String branchDirection,
                                 boolean reachesDestination,
                                 boolean reconnectsToSavedRoute,
                                 double reconnectProgressMeters,
                                 double totalDistanceMeters,
                                 double savedRemainingDistanceMeters,
                                 double extraDistanceMeters,
                                 double estimatedMinutes,
                                 double extraMinutes,
                                 double confidence,
                                 String reason,
                                 int graphNodeCount,
                                 String startNodeId,
                                 String destinationNodeId,
                                 String reconnectNodeId) {
        this(status, branchDirection, reachesDestination, reconnectsToSavedRoute,
                reconnectProgressMeters, totalDistanceMeters, savedRemainingDistanceMeters,
                extraDistanceMeters, estimatedMinutes, extraMinutes, confidence, reason,
                graphNodeCount, startNodeId, destinationNodeId, reconnectNodeId, Collections.emptyList());
    }

    public AlternativePathResult(Status status,
                                 String branchDirection,
                                 boolean reachesDestination,
                                 boolean reconnectsToSavedRoute,
                                 double reconnectProgressMeters,
                                 double totalDistanceMeters,
                                 double savedRemainingDistanceMeters,
                                 double extraDistanceMeters,
                                 double estimatedMinutes,
                                 double extraMinutes,
                                 double confidence,
                                 String reason,
                                 int graphNodeCount,
                                 String startNodeId,
                                 String destinationNodeId,
                                 String reconnectNodeId,
                                 List<GeoPoint> pathPoints) {
        this(status, branchDirection, reachesDestination, reconnectsToSavedRoute,
                reconnectProgressMeters, totalDistanceMeters, savedRemainingDistanceMeters,
                extraDistanceMeters, estimatedMinutes, extraMinutes, confidence, reason,
                graphNodeCount, startNodeId, destinationNodeId, reconnectNodeId, pathPoints, 0, false);
    }

    public AlternativePathResult(Status status,
                                 String branchDirection,
                                 boolean reachesDestination,
                                 boolean reconnectsToSavedRoute,
                                 double reconnectProgressMeters,
                                 double totalDistanceMeters,
                                 double savedRemainingDistanceMeters,
                                 double extraDistanceMeters,
                                 double estimatedMinutes,
                                 double extraMinutes,
                                 double confidence,
                                 String reason,
                                 int graphNodeCount,
                                 String startNodeId,
                                 String destinationNodeId,
                                 String reconnectNodeId,
                                 List<GeoPoint> pathPoints,
                                 int exploredNodeCount,
                                 boolean searchLimitReached) {
        this.status = status;
        this.branchDirection = branchDirection;
        this.reachesDestination = reachesDestination;
        this.reconnectsToSavedRoute = reconnectsToSavedRoute;
        this.reconnectProgressMeters = reconnectProgressMeters;
        this.totalDistanceMeters = totalDistanceMeters;
        this.savedRemainingDistanceMeters = savedRemainingDistanceMeters;
        this.extraDistanceMeters = extraDistanceMeters;
        this.estimatedMinutes = estimatedMinutes;
        this.extraMinutes = extraMinutes;
        this.confidence = confidence;
        this.reason = reason;
        this.graphNodeCount = graphNodeCount;
        this.startNodeId = startNodeId;
        this.destinationNodeId = destinationNodeId;
        this.reconnectNodeId = reconnectNodeId;
        this.pathPoints = pathPoints == null ? Collections.emptyList() : new ArrayList<>(pathPoints);
        this.exploredNodeCount = exploredNodeCount;
        this.searchLimitReached = searchLimitReached;
        this.terminalNodeIds = Collections.emptyList();
        this.nearestBoundaryDistanceMeters = Double.NaN;
    }

    public AlternativePathResult(Status status,
                                 String branchDirection,
                                 boolean reachesDestination,
                                 boolean reconnectsToSavedRoute,
                                 double reconnectProgressMeters,
                                 double totalDistanceMeters,
                                 double savedRemainingDistanceMeters,
                                 double extraDistanceMeters,
                                 double estimatedMinutes,
                                 double extraMinutes,
                                 double confidence,
                                 String reason,
                                 int graphNodeCount,
                                 String startNodeId,
                                 String destinationNodeId,
                                 String reconnectNodeId,
                                 List<GeoPoint> pathPoints,
                                 int exploredNodeCount,
                                 boolean searchLimitReached,
                                 List<String> terminalNodeIds,
                                 double nearestBoundaryDistanceMeters) {
        this.status = status;
        this.branchDirection = branchDirection;
        this.reachesDestination = reachesDestination;
        this.reconnectsToSavedRoute = reconnectsToSavedRoute;
        this.reconnectProgressMeters = reconnectProgressMeters;
        this.totalDistanceMeters = totalDistanceMeters;
        this.savedRemainingDistanceMeters = savedRemainingDistanceMeters;
        this.extraDistanceMeters = extraDistanceMeters;
        this.estimatedMinutes = estimatedMinutes;
        this.extraMinutes = extraMinutes;
        this.confidence = confidence;
        this.reason = reason;
        this.graphNodeCount = graphNodeCount;
        this.startNodeId = startNodeId;
        this.destinationNodeId = destinationNodeId;
        this.reconnectNodeId = reconnectNodeId;
        this.pathPoints = pathPoints == null ? Collections.emptyList() : new ArrayList<>(pathPoints);
        this.exploredNodeCount = exploredNodeCount;
        this.searchLimitReached = searchLimitReached;
        this.terminalNodeIds = terminalNodeIds == null ? Collections.emptyList() : new ArrayList<>(terminalNodeIds);
        this.nearestBoundaryDistanceMeters = nearestBoundaryDistanceMeters;
    }

    public Status getStatus() { return status; }
    public String getBranchDirection() { return branchDirection; }
    public boolean isReachesDestination() { return reachesDestination; }
    public boolean isReconnectsToSavedRoute() { return reconnectsToSavedRoute; }
    public double getReconnectProgressMeters() { return reconnectProgressMeters; }
    public double getTotalDistanceMeters() { return totalDistanceMeters; }
    public double getSavedRemainingDistanceMeters() { return savedRemainingDistanceMeters; }
    public double getExtraDistanceMeters() { return extraDistanceMeters; }
    public double getEstimatedMinutes() { return estimatedMinutes; }
    public double getExtraMinutes() { return extraMinutes; }
    public double getConfidence() { return confidence; }
    public String getReason() { return reason; }
    public int getGraphNodeCount() { return graphNodeCount; }
    public String getStartNodeId() { return startNodeId; }
    public String getDestinationNodeId() { return destinationNodeId; }
    public String getReconnectNodeId() { return reconnectNodeId; }
    public List<GeoPoint> getPathPoints() { return new ArrayList<>(pathPoints); }
    public int getExploredNodeCount() { return exploredNodeCount; }
    public boolean isSearchLimitReached() { return searchLimitReached; }
    public List<String> getTerminalNodeIds() { return new ArrayList<>(terminalNodeIds); }
    public double getNearestBoundaryDistanceMeters() { return nearestBoundaryDistanceMeters; }
}
