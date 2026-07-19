package nisargpatel.deadreckoning.navigation;

/** The single owner of a navigation trip's direction and lifecycle. */
public enum TripState {
    OUTBOUND_TRAVELLING(NavigationMode.OUTBOUND),
    OUTBOUND_ARRIVED(NavigationMode.OUTBOUND),
    RETURN_TRAVELLING(NavigationMode.RETURN),
    APPROACHING_RETURN_JUNCTION(NavigationMode.RETURN),
    WAITING_FOR_JUNCTION_CHOICE(NavigationMode.RETURN),
    PROCESSING_JUNCTION_CHOICE(NavigationMode.RETURN),
    RETURN_TRAVELLING_AFTER_CHOICE(NavigationMode.RETURN),
    RETURN_ARRIVED(NavigationMode.RETURN),
    COMPLETED(NavigationMode.RETURN);

    private final NavigationMode navigationMode;

    TripState(NavigationMode navigationMode) {
        this.navigationMode = navigationMode;
    }

    public NavigationMode getNavigationMode() {
        return navigationMode;
    }

    public boolean isReturn() {
        return navigationMode == NavigationMode.RETURN;
    }
}
