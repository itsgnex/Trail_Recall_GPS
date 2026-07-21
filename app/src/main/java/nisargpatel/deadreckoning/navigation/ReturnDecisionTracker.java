package nisargpatel.deadreckoning.navigation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import nisargpatel.deadreckoning.model.DecisionPoint;

/** Provider-independent, one-way lifecycle for a return-route decision pass. */
public class ReturnDecisionTracker {
    public static final double APPROACH_DISTANCE_METRES = 20.0;
    public static final double PENDING_DISTANCE_METRES = 7.0;
    public static final double EXIT_DISTANCE_METRES = 12.0;
    public static final double CROSSING_TOLERANCE_METRES = 10.0;

    public enum State { NONE, APPROACHING, PENDING, SELECTED, EXITING, RESOLVED }

    private final Set<String> resolvedPassIds = new HashSet<>();
    private final Set<String> announcedPassIds = new HashSet<>();
    private String activePassId;
    private State state = State.NONE;
    private double activeDecisionProgressMetres = Double.NaN;
    private double previousProgressMetres = Double.NaN;

    public Update update(List<DecisionPoint> points, double progressMetres, boolean onRoute) {
        State from = state;
        if (!onRoute || Double.isNaN(progressMetres)) {
            return new Update(pointByPassId(points, activePassId), null, state, false, false, from != state);
        }
        DecisionPoint point = activePassId == null ? nextUnresolved(points, progressMetres) : pointByPassId(points, activePassId);
        if (state == State.SELECTED) {
            state = State.EXITING;
        }
        if (state == State.EXITING) {
            previousProgressMetres = maxProgress(progressMetres);
            if (!Double.isNaN(activeDecisionProgressMetres) && progressMetres >= activeDecisionProgressMetres + EXIT_DISTANCE_METRES) {
                resolvedPassIds.add(activePassId);
                activePassId = null;
                state = State.RESOLVED;
                return new Update(point, 0.0, state, false, false, from != state);
            }
            return new Update(point, distance(point, progressMetres), state, false, false, from != state);
        }
        if (point == null) {
            previousProgressMetres = progressMetres;
            state = State.NONE;
            return new Update(null, null, state, false, false, from != state);
        }

        activePassId = passId(point);
        activeDecisionProgressMetres = point.getDistanceAlongRouteMeters();
        boolean crossed = !Double.isNaN(previousProgressMetres)
                && previousProgressMetres < activeDecisionProgressMetres
                && progressMetres >= activeDecisionProgressMetres;
        previousProgressMetres = maxProgress(progressMetres);
        double distance = distance(point, progressMetres);
        if (state == State.PENDING) {
            return new Update(point, distance, state, false, crossed, false);
        }
        if (distance <= PENDING_DISTANCE_METRES || crossed) {
            state = State.PENDING;
            return new Update(point, distance, state, false, crossed, from != state);
        }
        if (point.getDistanceAlongRouteMeters() >= progressMetres
                && point.getDistanceAlongRouteMeters() - progressMetres <= APPROACH_DISTANCE_METRES) {
            state = State.APPROACHING;
            return new Update(point, distance, state, announcedPassIds.add(activePassId), crossed, from != state);
        }
        state = State.NONE;
        activePassId = null;
        return new Update(point, distance, state, false, crossed, from != state);
    }

    public void select(String passId, double progressMetres) {
        if (passId != null && passId.equals(activePassId) && state == State.PENDING) {
            state = State.SELECTED;
            activeDecisionProgressMetres = progressMetres;
        }
    }

    public void restorePending(String passId) {
        activePassId = passId;
        state = State.PENDING;
    }

    public void restartProgressTracking() {
        previousProgressMetres = Double.NaN;
        if (state == State.SELECTED || state == State.EXITING) {
            activeDecisionProgressMetres = 0.0;
        }
    }

    public void reset() {
        resolvedPassIds.clear();
        announcedPassIds.clear();
        activePassId = null;
        state = State.NONE;
        activeDecisionProgressMetres = Double.NaN;
        previousProgressMetres = Double.NaN;
    }

    public boolean hasPendingDecision() {
        return state == State.PENDING;
    }

    public boolean suppressesStraightGuidance() {
        return state == State.APPROACHING || state == State.PENDING || state == State.SELECTED || state == State.EXITING;
    }

    public State getState() {
        return state;
    }

    private DecisionPoint nextUnresolved(List<DecisionPoint> points, double progress) {
        if (points == null) return null;
        List<DecisionPoint> ordered = new ArrayList<>(points);
        Collections.sort(ordered, Comparator.comparingDouble(DecisionPoint::getDistanceAlongRouteMeters));
        for (DecisionPoint point : ordered) {
            if (point != null && !resolvedPassIds.contains(passId(point))
                    && point.getDistanceAlongRouteMeters() >= progress - CROSSING_TOLERANCE_METRES) return point;
        }
        return null;
    }

    private DecisionPoint pointByPassId(List<DecisionPoint> points, String passId) {
        if (points != null && passId != null) for (DecisionPoint point : points)
            if (point != null && passId(point).equals(passId)) return point;
        return null;
    }

    private double distance(DecisionPoint point, double progress) {
        return point == null ? Double.NaN : Math.abs(point.getDistanceAlongRouteMeters() - progress);
    }

    private double maxProgress(double progress) {
        return Double.isNaN(previousProgressMetres) ? progress : Math.max(previousProgressMetres, progress);
    }

    private String passId(DecisionPoint point) {
        return point.getPassId() != null && !point.getPassId().isEmpty()
                ? point.getPassId() : point.getId() + ":" + Math.round(point.getDistanceAlongRouteMeters());
    }

    public static final class Update {
        public final DecisionPoint point;
        public final Double distanceMetres;
        public final State state;
        public final boolean announceApproach;
        public final boolean crossed;
        public final boolean transitioned;

        Update(DecisionPoint point, Double distanceMetres, State state, boolean announceApproach, boolean crossed, boolean transitioned) {
            this.point = point; this.distanceMetres = distanceMetres; this.state = state;
            this.announceApproach = announceApproach; this.crossed = crossed; this.transitioned = transitioned;
        }
    }
}
