package nisargpatel.deadreckoning.trail;

/**
 * Suppresses adjacent copies of one SDK lifecycle event delivered through the
 * owner listener, activity listener, and blocking method result. A lifecycle
 * change starts a new occurrence, so later reconnect cycles remain observable.
 */
public final class StreamEventDeduplicator {
    private String lastStreamId;
    private String lastStatus;
    private boolean lastHadResolvedVideo;
    private boolean hasLast;

    public synchronized boolean shouldProcess(String streamId, String status,
                                              boolean hasResolvedVideo) {
        String normalizedStreamId = safe(streamId);
        String normalizedStatus = safe(status).toUpperCase();
        boolean sameLifecycleEvent = hasLast
                && normalizedStreamId.equals(lastStreamId)
                && normalizedStatus.equals(lastStatus);

        if (sameLifecycleEvent) {
            if (!lastHadResolvedVideo && hasResolvedVideo) {
                lastHadResolvedVideo = true;
                return true; // metadata enrichment, not a second start operation
            }
            return false;
        }

        lastStreamId = normalizedStreamId;
        lastStatus = normalizedStatus;
        lastHadResolvedVideo = hasResolvedVideo;
        hasLast = true;
        return true;
    }

    public synchronized void clear() {
        lastStreamId = null;
        lastStatus = null;
        lastHadResolvedVideo = false;
        hasLast = false;
    }

    private static String safe(String value) {
        return value == null ? "<null>" : value.trim();
    }
}
