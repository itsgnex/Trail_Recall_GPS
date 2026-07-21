package nisargpatel.deadreckoning.navigation;

import org.junit.Test;

import java.util.Arrays;

import nisargpatel.deadreckoning.model.DecisionPoint;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ReturnDecisionTrackerTest {
    @Test
    public void reportsApproachThenPendingWithLiveDistance() {
        ReturnDecisionTracker tracker = new ReturnDecisionTracker();
        DecisionPoint point = point("dp_3", 100);

        assertEquals(ReturnDecisionTracker.State.NONE, tracker.update(Arrays.asList(point), 68, true).state);
        ReturnDecisionTracker.Update near = tracker.update(Arrays.asList(point), 81, true);
        assertEquals(ReturnDecisionTracker.State.APPROACHING, near.state);
        assertTrue(near.announceApproach);
        assertEquals(19.0, near.distanceMetres, 0.001);
        ReturnDecisionTracker.Update pending = tracker.update(Arrays.asList(point), 96, true);
        assertEquals(ReturnDecisionTracker.State.PENDING, pending.state);
        assertEquals(4.0, pending.distanceMetres, 0.001);
    }

    @Test
    public void crossingDecisionCreatesPendingAndResolutionMovesToNext() {
        ReturnDecisionTracker tracker = new ReturnDecisionTracker();
        DecisionPoint first = point("dp_1", 100);
        DecisionPoint second = point("dp_2", 160);

        tracker.update(Arrays.asList(first, second), 90, true);
        ReturnDecisionTracker.Update crossed = tracker.update(Arrays.asList(first, second), 104, true);
        assertEquals(ReturnDecisionTracker.State.PENDING, crossed.state);
        assertTrue(crossed.crossed);
        assertTrue(tracker.hasPendingDecision());

        tracker.select("dp_1", 104);
        tracker.update(Arrays.asList(first, second), 105, true);
        ReturnDecisionTracker.Update resolved = tracker.update(Arrays.asList(first, second), 117, true);
        assertEquals(ReturnDecisionTracker.State.RESOLVED, resolved.state);
        ReturnDecisionTracker.Update next = tracker.update(Arrays.asList(first, second), 141, true);
        assertEquals("dp_2", next.point.getId());
        assertEquals(ReturnDecisionTracker.State.APPROACHING, next.state);
        assertFalse(tracker.hasPendingDecision());
    }

    @Test
    public void resetClearsPendingAndOldResolutions() {
        ReturnDecisionTracker tracker = new ReturnDecisionTracker();
        DecisionPoint point = point("dp", 100);
        tracker.update(Arrays.asList(point), 97, true);
        tracker.select("dp", 97);
        tracker.update(Arrays.asList(point), 98, true);
        assertEquals(ReturnDecisionTracker.State.RESOLVED, tracker.update(Arrays.asList(point), 110, true).state);

        tracker.reset();
        assertEquals(ReturnDecisionTracker.State.PENDING, tracker.update(Arrays.asList(point), 97, true).state);
    }

    private static DecisionPoint point(String id, double progress) {
        DecisionPoint point = new DecisionPoint();
        point.setId(id);
        point.setPassId(id);
        point.setDistanceAlongRouteMeters(progress);
        return point;
    }
}
