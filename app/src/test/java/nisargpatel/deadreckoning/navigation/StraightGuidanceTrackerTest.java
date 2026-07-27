package nisargpatel.deadreckoning.navigation;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class StraightGuidanceTrackerTest {

    @Test
    public void returnStartTextIsImmediateInstruction() {
        assertEquals("Please turn around and keep walking straight.", StraightGuidanceTracker.RETURN_START_TEXT);
    }

    @Test
    public void twelveMetreRoutePromptsNearFiveAndTenMetres() {
        StraightGuidanceTracker tracker = new StraightGuidanceTracker(5.0);
        tracker.seed(0.0);

        assertFalse(tracker.shouldPrompt(3.8, false, true, false, 3000));
        assertTrue(tracker.shouldPrompt(7.2, false, true, false, 4000));
        tracker.markPrompted(4000);
        assertEquals(10.0, tracker.getNextPromptProgressMetres(), 0.001);
        assertTrue(tracker.shouldPrompt(13.0, false, true, false, 7000));
        tracker.markPrompted(7000);
        assertEquals(15.0, tracker.getNextPromptProgressMetres(), 0.001);
    }

    @Test
    public void shortRouteStillHasStartInstruction() {
        StraightGuidanceTracker tracker = new StraightGuidanceTracker(5.0);

        assertEquals("Please turn around and keep walking straight.", StraightGuidanceTracker.RETURN_START_TEXT);
        assertFalse(tracker.shouldPrompt(3.0, false, true, false, 3000));
    }

    @Test
    public void jitterDoesNotTriggerFalseProgress() {
        StraightGuidanceTracker tracker = new StraightGuidanceTracker(5.0);
        tracker.seed(10.0);

        assertFalse(tracker.shouldPrompt(10.6, false, true, false, 3000));
        assertFalse(tracker.shouldPrompt(9.8, false, true, false, 6000));
    }

    @Test
    public void backwardMovementDoesNotResetCounter() {
        StraightGuidanceTracker tracker = new StraightGuidanceTracker(5.0);
        tracker.seed(10.0);

        assertFalse(tracker.shouldPrompt(8.0, false, true, false, 3000));
        assertTrue(tracker.shouldPrompt(15.1, false, true, false, 6000));
    }

    @Test
    public void pendingDecisionSuppressesOnlyUntilResolved() {
        StraightGuidanceTracker tracker = new StraightGuidanceTracker(5.0);
        tracker.seed(0.0);

        assertFalse(tracker.shouldPrompt(6.0, true, true, false, 3000));
        assertTrue(tracker.shouldPrompt(6.0, false, true, false, 6000));
    }

    @Test
    public void resetAfterBranchSelectionAllowsNewInterval() {
        StraightGuidanceTracker tracker = new StraightGuidanceTracker(5.0);
        tracker.seed(20.0);
        tracker.reset();

        assertFalse(tracker.shouldPrompt(20.0, false, true, false, 3000));
        assertTrue(tracker.shouldPrompt(25.1, false, true, false, 6000));
    }

    @Test
    public void jitterAtMilestoneDoesNotRepeatPrompt() {
        StraightGuidanceTracker tracker = new StraightGuidanceTracker(5.0);
        tracker.seed(0.0);
        assertTrue(tracker.shouldPrompt(5.1, false, true, false, 3000));
        tracker.markPrompted(3000);
        assertFalse(tracker.shouldPrompt(4.7, false, true, false, 7000));
        assertFalse(tracker.shouldPrompt(5.2, false, true, false, 10000));
    }
}
