package nisargpatel.deadreckoning.navigation;

public class DecisionPanelState {
    private String pendingPassId;
    private boolean minimized;
    private String selectedBranchId;

    public void show(String passId) {
        if (pendingPassId == null || !pendingPassId.equals(passId)) {
            minimized = false;
            selectedBranchId = null;
        }
        pendingPassId = passId;
    }

    public void minimize() {
        if (pendingPassId != null) {
            minimized = true;
        }
    }

    public void expand() {
        minimized = false;
    }

    public void selectBranch(String branchId) {
        selectedBranchId = branchId;
        pendingPassId = null;
        minimized = false;
    }

    public void hide() {
        pendingPassId = null;
        minimized = false;
    }

    public void reset() {
        pendingPassId = null;
        minimized = false;
        selectedBranchId = null;
    }

    public void restore(String pendingPassId, boolean minimized, String selectedBranchId) {
        this.pendingPassId = pendingPassId;
        this.minimized = minimized && pendingPassId != null;
        this.selectedBranchId = selectedBranchId;
    }

    public String getPendingPassId() {
        return pendingPassId;
    }

    public boolean isMinimized() {
        return minimized;
    }

    public String getSelectedBranchId() {
        return selectedBranchId;
    }
}
