package nisargpatel.deadreckoning.trail;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class MinimalStreamAttemptGateTest {

    @Test
    public void pendingAttemptRejectsEveryAdditionalStart() {
        MinimalStreamAttemptGate gate = new MinimalStreamAttemptGate();

        assertTrue(gate.begin(100L));
        assertFalse(gate.begin(101L));
        assertTrue(gate.isPending());
        assertEquals(1, gate.getStartCallCount());
    }

    @Test
    public void timeoutIsFailureAndNeverAReceivedResult() {
        MinimalStreamAttemptGate gate = new MinimalStreamAttemptGate();
        gate.begin(100L);

        gate.fail("Timed out waiting for glasses response", 30_100L);

        assertFalse(gate.isPending());
        assertTrue(gate.isFailed());
        assertFalse(gate.isResultReceived());
        assertEquals("Timed out waiting for glasses response", gate.getMessage());
        assertEquals(30_000L, gate.getElapsedMs());
    }

    @Test
    public void completedAttemptCannotStartAgainUntilSdkSessionReset() {
        MinimalStreamAttemptGate gate = new MinimalStreamAttemptGate();
        gate.begin(100L);
        gate.completeResult("STREAMING", 500L);

        assertTrue(gate.isResultReceived());
        assertFalse(gate.begin(600L));

        gate.reset();
        assertTrue(gate.begin(700L));
        assertEquals(1, gate.getStartCallCount());
    }
}
