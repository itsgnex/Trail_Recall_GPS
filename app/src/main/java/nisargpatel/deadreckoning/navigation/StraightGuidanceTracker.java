package nisargpatel.deadreckoning.navigation;

public class StraightGuidanceTracker {
    public static final String RETURN_START_TEXT = "Please turn around and keep walking straight.";
    public static final String STRAIGHT_TEXT = "Keep going straight.";
    public static final double PROGRESS_EPSILON_METRES = 1.0;
    public static final long MIN_PROMPT_COOLDOWN_MS = 3000L;

    private final double intervalMetres;
    private double lastPromptProgressMetres = Double.NaN;
    private double nextPromptProgressMetres = Double.NaN;
    private double maxConfirmedProgressMetres = Double.NaN;
    private long lastPromptTimeMillis = Long.MIN_VALUE;

    public StraightGuidanceTracker(double intervalMetres) {
        this.intervalMetres = intervalMetres;
    }

    public void reset() {
        lastPromptProgressMetres = Double.NaN;
        nextPromptProgressMetres = Double.NaN;
        maxConfirmedProgressMetres = Double.NaN;
        lastPromptTimeMillis = Long.MIN_VALUE;
    }

    public void seed(double progressMetres) {
        if (!Double.isNaN(progressMetres)) {
            lastPromptProgressMetres = progressMetres;
            maxConfirmedProgressMetres = progressMetres;
            nextPromptProgressMetres = progressMetres + intervalMetres;
        }
    }

    public boolean shouldPrompt(double progressMetres, boolean suppress, boolean onRoute, boolean poorGps, long nowMillis) {
        if (suppress || !onRoute || poorGps || Double.isNaN(progressMetres)) {
            return false;
        }
        if (Double.isNaN(maxConfirmedProgressMetres)) {
            seed(progressMetres);
            return false;
        }
        maxConfirmedProgressMetres = Math.max(maxConfirmedProgressMetres, progressMetres);
        return maxConfirmedProgressMetres + PROGRESS_EPSILON_METRES >= nextPromptProgressMetres
                && (lastPromptTimeMillis == Long.MIN_VALUE
                || nowMillis - lastPromptTimeMillis >= MIN_PROMPT_COOLDOWN_MS);
    }

    public void markPrompted(long nowMillis) {
        lastPromptProgressMetres = maxConfirmedProgressMetres;
        lastPromptTimeMillis = nowMillis;
        while (nextPromptProgressMetres <= maxConfirmedProgressMetres) {
            nextPromptProgressMetres += intervalMetres;
        }
    }

    public double getLastPromptProgressMetres() {
        return lastPromptProgressMetres;
    }

    public double getNextPromptProgressMetres() {
        return nextPromptProgressMetres;
    }

    public double getMaxConfirmedProgressMetres() {
        return maxConfirmedProgressMetres;
    }

    public double deltaProgressMetres(double currentProgressMetres) {
        return Double.isNaN(lastPromptProgressMetres) || Double.isNaN(currentProgressMetres)
                ? Double.NaN : Math.max(0, currentProgressMetres - lastPromptProgressMetres);
    }

    public double getIntervalMetres() {
        return intervalMetres;
    }
}
