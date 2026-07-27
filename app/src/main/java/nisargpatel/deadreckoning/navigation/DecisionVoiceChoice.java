package nisargpatel.deadreckoning.navigation;

import java.util.Locale;

/** Deterministic two-option speech matching for an already-open return decision panel. */
public final class DecisionVoiceChoice {
    public static final long CAPTURE_DURATION_MS = 5000L;
    public enum Choice { SAVED, ALTERNATIVE, UNKNOWN }

    private DecisionVoiceChoice() {
    }

    public static Choice classify(String transcript, ReturnDecisionOptions options) {
        String text = normalize(transcript);
        if (text.isEmpty()) return Choice.UNKNOWN;
        if (containsAny(text,
                "saved path", "same path", "same route", "original path", "original route",
                "recorded path", "recorded route", "way i came", "go back the way i came",
                "take the way i came")) {
            return Choice.SAVED;
        }
        if (containsAny(text,
                "alternative path", "alternative route", "separate path", "another path",
                "another route", "different path", "different route", "other path",
                "other route", "new path", "new route")) {
            return Choice.ALTERNATIVE;
        }
        if (matchesDirection(text, options == null ? null : options.getSavedDirection())) return Choice.SAVED;
        if (matchesDirection(text, options == null ? null : options.getAlternateDirection())) return Choice.ALTERNATIVE;
        return Choice.UNKNOWN;
    }

    private static boolean matchesDirection(String text, String branchLabel) {
        String direction = directionFromLabel(branchLabel);
        if (direction.isEmpty()) return false;
        if ("straight".equals(direction)) {
            return containsAny(text, "straight", "go straight", "take straight", "keep straight",
                    "continue straight", "straight ahead", "keep going straight");
        }
        return containsAny(text, direction, "take " + direction, "go " + direction, "turn " + direction);
    }

    private static String directionFromLabel(String label) {
        String value = normalize(label);
        if (value.contains("straight")) return "straight";
        if (value.contains("left")) return "left";
        if (value.contains("right")) return "right";
        return "";
    }

    private static boolean containsAny(String text, String... phrases) {
        for (String phrase : phrases) {
            if (text.contains(phrase)) return true;
        }
        return false;
    }

    private static String normalize(String value) {
        return value == null ? "" : value.toLowerCase(Locale.US)
                .replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
    }
}
