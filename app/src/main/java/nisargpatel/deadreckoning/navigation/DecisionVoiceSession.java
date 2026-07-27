package nisargpatel.deadreckoning.navigation;

/** Guards one decision-point speech session and rejects stale recognizer callbacks. */
public final class DecisionVoiceSession {
    private int generation;
    private int attempt;
    private boolean active;
    private boolean questionCompleted;
    private boolean listenerAttached;
    private boolean recognizerStarted;
    private boolean timeoutArmed;

    public int begin() {
        if (active) return -1;
        generation++;
        attempt = 1;
        active = true;
        resetAttempt();
        return generation;
    }

    public boolean markQuestionCompleted(int expectedGeneration) {
        if (!isCurrent(expectedGeneration, attempt)) return false;
        questionCompleted = true;
        return true;
    }

    public boolean markListenerAttached(int expectedGeneration, int expectedAttempt) {
        if (!isCurrent(expectedGeneration, expectedAttempt) || !questionCompleted) return false;
        listenerAttached = true;
        return true;
    }

    public boolean markRecognizerStarted(int expectedGeneration, int expectedAttempt) {
        if (!isCurrent(expectedGeneration, expectedAttempt) || !listenerAttached) return false;
        recognizerStarted = true;
        timeoutArmed = true;
        return true;
    }

    public boolean retry(int expectedGeneration, int expectedAttempt) {
        if (!isCurrent(expectedGeneration, expectedAttempt) || attempt != 1) return false;
        attempt = 2;
        resetAttempt();
        return true;
    }

    public boolean finish() {
        if (!active) return false;
        active = false;
        timeoutArmed = false;
        recognizerStarted = false;
        listenerAttached = false;
        questionCompleted = false;
        return true;
    }

    public boolean isCurrent(int expectedGeneration, int expectedAttempt) {
        return active && generation == expectedGeneration && attempt == expectedAttempt;
    }

    public void cancelTimeout() {
        timeoutArmed = false;
    }

    public boolean isActive() {
        return active;
    }

    public int getGeneration() {
        return generation;
    }

    public int getAttempt() {
        return attempt;
    }

    public boolean isRecognizerStarted() {
        return recognizerStarted;
    }

    public boolean isTimeoutArmed() {
        return timeoutArmed;
    }

    private void resetAttempt() {
        questionCompleted = false;
        listenerAttached = false;
        recognizerStarted = false;
        timeoutArmed = false;
    }
}
