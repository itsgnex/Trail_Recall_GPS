package nisargpatel.deadreckoning;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ReturnGuidancePhrasesTest {

    @Test
    public void directionFor_offRoute() {
        assertEquals(ReturnGuidancePhrases.Direction.OFF_ROUTE,
                ReturnGuidancePhrases.directionFor(90, true));
    }

    @Test
    public void directionFor_straight() {
        assertEquals(ReturnGuidancePhrases.Direction.STRAIGHT,
                ReturnGuidancePhrases.directionFor(10, false));
        assertEquals(ReturnGuidancePhrases.Direction.STRAIGHT,
                ReturnGuidancePhrases.directionFor(-15, false));
    }

    @Test
    public void directionFor_turnAround() {
        assertEquals(ReturnGuidancePhrases.Direction.TURN_AROUND,
                ReturnGuidancePhrases.directionFor(150, false));
        assertEquals(ReturnGuidancePhrases.Direction.TURN_AROUND,
                ReturnGuidancePhrases.directionFor(-160, false));
        assertEquals(ReturnGuidancePhrases.Direction.TURN_AROUND,
                ReturnGuidancePhrases.directionFor(120, false));
    }

    @Test
    public void directionFor_leftAndRight() {
        assertEquals(ReturnGuidancePhrases.Direction.RIGHT,
                ReturnGuidancePhrases.directionFor(45, false));
        assertEquals(ReturnGuidancePhrases.Direction.LEFT,
                ReturnGuidancePhrases.directionFor(-60, false));
    }

    @Test
    public void pick_returnsNonEmptyPhrase() {
        for (ReturnGuidancePhrases.Direction d : ReturnGuidancePhrases.Direction.values()) {
            String phrase = ReturnGuidancePhrases.pick(d);
            assertFalse(phrase.isEmpty());
        }
    }
}
