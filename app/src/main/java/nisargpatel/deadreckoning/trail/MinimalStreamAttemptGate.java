package nisargpatel.deadreckoning.trail;

/** One startStream call is allowed per fresh SDK session. */
public final class MinimalStreamAttemptGate {
    private boolean consumed;
    private boolean pending;
    private boolean resultReceived;
    private boolean failed;
    private int startCallCount;
    private long startedAtMs;
    private long elapsedMs;
    private String message = "Ready — connect one device, then press the test button once.";

    public synchronized boolean begin(long nowMs) {
        if (consumed || pending) {
            return false;
        }
        consumed = true;
        pending = true;
        resultReceived = false;
        failed = false;
        startCallCount++;
        startedAtMs = nowMs;
        elapsedMs = 0L;
        message = "Waiting for glasses response...";
        return true;
    }

    public synchronized void completeResult(String result, long nowMs) {
        if (!pending || result == null) {
            return;
        }
        pending = false;
        resultReceived = true;
        failed = false;
        elapsedMs = Math.max(0L, nowMs - startedAtMs);
        message = "Result: " + result;
    }

    public synchronized void fail(String failure, long nowMs) {
        if (!pending) {
            return;
        }
        pending = false;
        resultReceived = false;
        failed = true;
        elapsedMs = Math.max(0L, nowMs - startedAtMs);
        message = failure == null || failure.trim().isEmpty() ? "Stream test failed" : failure;
    }

    public synchronized void reset() {
        consumed = false;
        pending = false;
        resultReceived = false;
        failed = false;
        startCallCount = 0;
        startedAtMs = 0L;
        elapsedMs = 0L;
        message = "SDK session reset. Reconnect explicitly, then press the test button once.";
    }

    public synchronized boolean isPending() {
        return pending;
    }

    public synchronized boolean isResultReceived() {
        return resultReceived;
    }

    public synchronized boolean isFailed() {
        return failed;
    }

    public synchronized int getStartCallCount() {
        return startCallCount;
    }

    public synchronized long getStartedAtMs() {
        return startedAtMs;
    }

    public synchronized long getElapsedMs() {
        return elapsedMs;
    }

    public synchronized String getMessage() {
        return message;
    }
}
