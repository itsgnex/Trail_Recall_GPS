package nisargpatel.deadreckoning.navigation;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class DecisionVoiceSessionTest {

    @Test
    public void recognitionCannotStartBeforeQuestionCompletes() {
        DecisionVoiceSession session = new DecisionVoiceSession();
        int generation = session.begin();

        assertFalse(session.markListenerAttached(generation, 1));
        assertFalse(session.markRecognizerStarted(generation, 1));
        assertFalse(session.isTimeoutArmed());
    }

    @Test
    public void listenerMustAttachBeforeRecognitionStarts() {
        DecisionVoiceSession session = new DecisionVoiceSession();
        int generation = session.begin();

        assertTrue(session.markQuestionCompleted(generation));
        assertFalse(session.markRecognizerStarted(generation, 1));
        assertTrue(session.markListenerAttached(generation, 1));
        assertTrue(session.markRecognizerStarted(generation, 1));
    }

    @Test
    public void timeoutArmsOnlyAfterRecognizerStarts() {
        DecisionVoiceSession session = new DecisionVoiceSession();
        int generation = session.begin();

        assertTrue(session.markQuestionCompleted(generation));
        assertTrue(session.markListenerAttached(generation, 1));
        assertFalse(session.isTimeoutArmed());
        assertTrue(session.markRecognizerStarted(generation, 1));
        assertTrue(session.isTimeoutArmed());
    }

    @Test
    public void noMatchCanRetryOnlyOnce() {
        DecisionVoiceSession session = startedSession();
        int generation = session.getGeneration();

        assertTrue(session.retry(generation, 1));
        assertFalse(session.retry(generation, 2));
    }

    @Test
    public void retryRejectsCallbacksFromFirstAttempt() {
        DecisionVoiceSession session = startedSession();
        int generation = session.getGeneration();

        assertTrue(session.retry(generation, 1));
        assertFalse(session.isCurrent(generation, 1));
        assertTrue(session.isCurrent(generation, 2));
    }

    @Test
    public void selectionCancelsTimeout() {
        DecisionVoiceSession session = startedSession();

        session.cancelTimeout();

        assertFalse(session.isTimeoutArmed());
    }

    @Test
    public void cleanupResumesOnlyOnceAndRejectsLateCallbacks() {
        DecisionVoiceSession session = startedSession();
        int generation = session.getGeneration();

        assertTrue(session.finish());
        assertFalse(session.finish());
        assertFalse(session.isCurrent(generation, 1));
        assertFalse(session.isActive());
    }

    private DecisionVoiceSession startedSession() {
        DecisionVoiceSession session = new DecisionVoiceSession();
        int generation = session.begin();
        assertTrue(session.markQuestionCompleted(generation));
        assertTrue(session.markListenerAttached(generation, 1));
        assertTrue(session.markRecognizerStarted(generation, 1));
        return session;
    }
}
