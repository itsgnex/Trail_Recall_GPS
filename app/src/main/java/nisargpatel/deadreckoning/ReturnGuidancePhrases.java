package nisargpatel.deadreckoning;

import java.util.Random;

/**
 * Short, natural return-navigation phrases. Picks a random variant per direction type.
 */
public final class ReturnGuidancePhrases {

    private static final Random RANDOM = new Random();

    /** Small heading change — continue forward. */
    private static final double STRAIGHT_DEGREES = 20.0;
    /** Large heading change — U-turn wording instead of left/right. */
    private static final double TURN_AROUND_DEGREES = 110.0;

    public enum Direction {
        OFF_ROUTE,
        STRAIGHT,
        LEFT,
        RIGHT,
        TURN_AROUND
    }

    private static final String[] OFF_ROUTE = {
            "Head back toward the trail.",
            "Get back on the path.",
            "Walk toward the recorded route.",
            "Rejoin the trail when you can."
    };

    private static final String[] STRAIGHT = {
            "Go straight.",
            "Keep going.",
            "Head straight.",
            "Continue ahead."
    };

    private static final String[] LEFT = {
            "Turn left.",
            "Take a left.",
            "Go left."
    };

    private static final String[] RIGHT = {
            "Turn right.",
            "Take a right.",
            "Go right."
    };

    private static final String[] TURN_AROUND = {
            "Turn around.",
            "Face the other way.",
            "Make a U-turn."
    };

    private ReturnGuidancePhrases() {
    }

    public static Direction directionFor(double turnDeltaDegrees, boolean offRoute) {
        if (offRoute) {
            return Direction.OFF_ROUTE;
        }
        double abs = Math.abs(turnDeltaDegrees);
        if (abs < STRAIGHT_DEGREES) {
            return Direction.STRAIGHT;
        }
        if (abs >= TURN_AROUND_DEGREES) {
            return Direction.TURN_AROUND;
        }
        return turnDeltaDegrees > 0 ? Direction.RIGHT : Direction.LEFT;
    }

    public static String pick(Direction direction) {
        String[] pool;
        switch (direction) {
            case OFF_ROUTE:
                pool = OFF_ROUTE;
                break;
            case STRAIGHT:
                pool = STRAIGHT;
                break;
            case LEFT:
                pool = LEFT;
                break;
            case RIGHT:
                pool = RIGHT;
                break;
            case TURN_AROUND:
                pool = TURN_AROUND;
                break;
            default:
                pool = STRAIGHT;
                break;
        }
        return pool[RANDOM.nextInt(pool.length)];
    }
}
