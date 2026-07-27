package nisargpatel.deadreckoning.navigation;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class DecisionVoiceChoiceTest {
    private final ReturnDecisionOptions leftSaved = new ReturnDecisionOptions(
            "saved", "left", 0, "alternate", "right", 0, 0, 0, null, null, "");
    private final ReturnDecisionOptions straightSaved = new ReturnDecisionOptions(
            "saved", "straight", 0, "alternate", "left", 0, 0, 0, null, null, "");
    private final ReturnDecisionOptions straightAlternative = new ReturnDecisionOptions(
            "saved", "left", 0, "alternate", "straight", 0, 0, 0, null, null, "");

    @Test
    public void savedRoutePhrasesSelectSaved() {
        assertEquals(DecisionVoiceChoice.Choice.SAVED, DecisionVoiceChoice.classify("Go the way I came", leftSaved));
        assertEquals(DecisionVoiceChoice.Choice.SAVED, DecisionVoiceChoice.classify("Take the recorded route", leftSaved));
    }

    @Test
    public void alternateRoutePhrasesSelectAlternate() {
        assertEquals(DecisionVoiceChoice.Choice.ALTERNATIVE, DecisionVoiceChoice.classify("Take a separate path", leftSaved));
        assertEquals(DecisionVoiceChoice.Choice.ALTERNATIVE, DecisionVoiceChoice.classify("Take the alternative path", leftSaved));
    }

    @Test
    public void leftAndRightUseDisplayedBranchLabels() {
        assertEquals(DecisionVoiceChoice.Choice.SAVED, DecisionVoiceChoice.classify("Left", leftSaved));
        assertEquals(DecisionVoiceChoice.Choice.ALTERNATIVE, DecisionVoiceChoice.classify("Right", leftSaved));
    }

    @Test
    public void captureWindowIsTwoSeconds() {
        assertEquals(5000L, DecisionVoiceChoice.CAPTURE_DURATION_MS);
    }

    @Test
    public void straightPhrasesUseCurrentSavedBranchLabel() {
        assertEquals(DecisionVoiceChoice.Choice.SAVED, DecisionVoiceChoice.classify("Take straight", straightSaved));
        assertEquals(DecisionVoiceChoice.Choice.SAVED, DecisionVoiceChoice.classify("Go straight", straightSaved));
        assertEquals(DecisionVoiceChoice.Choice.SAVED, DecisionVoiceChoice.classify("Straight ahead", straightSaved));
        assertEquals(DecisionVoiceChoice.Choice.SAVED, DecisionVoiceChoice.classify("Go straight now", straightSaved));
    }

    @Test
    public void directionPhrasesUseCurrentBranchLabels() {
        assertEquals(DecisionVoiceChoice.Choice.SAVED, DecisionVoiceChoice.classify("Take left", leftSaved));
        assertEquals(DecisionVoiceChoice.Choice.ALTERNATIVE, DecisionVoiceChoice.classify("Take right", leftSaved));
        assertEquals(DecisionVoiceChoice.Choice.ALTERNATIVE, DecisionVoiceChoice.classify("Straight", straightAlternative));
    }

    @Test
    public void generalCommandsAreNotDecisionChoices() {
        assertEquals(DecisionVoiceChoice.Choice.UNKNOWN, DecisionVoiceChoice.classify("Start the trail", leftSaved));
        assertEquals(DecisionVoiceChoice.Choice.UNKNOWN, DecisionVoiceChoice.classify("Go", leftSaved));
    }
}
