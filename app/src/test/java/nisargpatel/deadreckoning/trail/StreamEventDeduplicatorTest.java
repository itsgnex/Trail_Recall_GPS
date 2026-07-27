package nisargpatel.deadreckoning.trail;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class StreamEventDeduplicatorTest {

    @Test
    public void returnedResultAndListenerCopyAreProcessedOnce() {
        StreamEventDeduplicator deduplicator = new StreamEventDeduplicator();

        assertTrue(deduplicator.shouldProcess("stream-1", "STREAMING", false));
        assertFalse(deduplicator.shouldProcess("stream-1", "STREAMING", false));
    }

    @Test
    public void laterResolvedConfigurationIsNotDiscardedAsDuplicate() {
        StreamEventDeduplicator deduplicator = new StreamEventDeduplicator();

        assertTrue(deduplicator.shouldProcess("stream-1", "STREAMING", false));
        assertTrue(deduplicator.shouldProcess("stream-1", "STREAMING", true));
        assertFalse(deduplicator.shouldProcess("stream-1", "STREAMING", true));
    }

    @Test
    public void resolvedMetadataIsNotRegressedByAConfiglessDuplicate() {
        StreamEventDeduplicator deduplicator = new StreamEventDeduplicator();

        assertTrue(deduplicator.shouldProcess("stream-1", "STREAMING", true));
        assertFalse(deduplicator.shouldProcess("stream-1", "STREAMING", false));
    }

    @Test
    public void lifecycleChangesAreNotDuplicates() {
        StreamEventDeduplicator deduplicator = new StreamEventDeduplicator();

        assertTrue(deduplicator.shouldProcess("stream-1", "INITIALIZING", false));
        assertTrue(deduplicator.shouldProcess("stream-1", "STREAMING", false));
        assertTrue(deduplicator.shouldProcess("stream-1", "RECONNECTING", false));
        assertTrue(deduplicator.shouldProcess("stream-1", "RECONNECTED", false));
        assertTrue(deduplicator.shouldProcess("stream-1", "RECONNECTING", false));
    }
}
