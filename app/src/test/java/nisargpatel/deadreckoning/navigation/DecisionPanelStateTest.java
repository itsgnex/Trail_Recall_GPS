package nisargpatel.deadreckoning.navigation;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class DecisionPanelStateTest {

    @Test
    public void minimizePreservesPendingDecision() {
        DecisionPanelState state = new DecisionPanelState();
        state.show("junction-1");

        state.minimize();

        assertTrue(state.isMinimized());
        assertEquals("junction-1", state.getPendingPassId());
        assertNull(state.getSelectedBranchId());
    }

    @Test
    public void expandRestoresPendingDecisionWithoutSelectingBranch() {
        DecisionPanelState state = new DecisionPanelState();
        state.show("junction-1");
        state.minimize();

        state.expand();

        assertFalse(state.isMinimized());
        assertEquals("junction-1", state.getPendingPassId());
        assertNull(state.getSelectedBranchId());
    }

    @Test
    public void branchSelectionClosesPanel() {
        DecisionPanelState state = new DecisionPanelState();
        state.show("junction-1");
        state.minimize();

        state.selectBranch("saved");

        assertFalse(state.isMinimized());
        assertNull(state.getPendingPassId());
        assertEquals("saved", state.getSelectedBranchId());
    }

    @Test
    public void restoredMinimizedStateKeepsPendingDecision() {
        DecisionPanelState state = new DecisionPanelState();

        state.restore("junction-1", true, null);

        assertTrue(state.isMinimized());
        assertEquals("junction-1", state.getPendingPassId());
    }
}
