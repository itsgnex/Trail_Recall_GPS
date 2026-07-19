package nisargpatel.deadreckoning.navigation;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class TripStateTest {

    @Test
    public void fullCycleChangesDirectionOnlyAfterOutboundArrival() {
        assertEquals(NavigationMode.OUTBOUND, TripState.OUTBOUND_TRAVELLING.getNavigationMode());
        assertEquals(NavigationMode.OUTBOUND, TripState.OUTBOUND_ARRIVED.getNavigationMode());
        assertEquals(NavigationMode.RETURN, TripState.RETURN_TRAVELLING.getNavigationMode());
        assertEquals(NavigationMode.RETURN, TripState.RETURN_ARRIVED.getNavigationMode());
        assertTrue(TripState.RETURN_TRAVELLING.isReturn());
        assertFalse(TripState.OUTBOUND_TRAVELLING.isReturn());
    }

    @Test
    public void junctionChoiceStatesRemainReturnOnly() {
        assertTrue(TripState.APPROACHING_RETURN_JUNCTION.isReturn());
        assertTrue(TripState.WAITING_FOR_JUNCTION_CHOICE.isReturn());
        assertTrue(TripState.PROCESSING_JUNCTION_CHOICE.isReturn());
        assertTrue(TripState.RETURN_TRAVELLING_AFTER_CHOICE.isReturn());
    }
}
