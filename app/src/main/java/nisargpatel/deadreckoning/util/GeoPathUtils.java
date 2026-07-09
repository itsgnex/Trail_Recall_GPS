package nisargpatel.deadreckoning.util;

import org.osmdroid.util.GeoPoint;

import java.util.List;

public final class GeoPathUtils {

    private static final double MIN_POINT_SPACING_METERS = 0.5;

    private GeoPathUtils() {
    }

    public static double distanceBetween(GeoPoint a, GeoPoint b) {
        return a.distanceToAsDouble(b);
    }

    public static void appendUniquePoints(List<GeoPoint> destination, List<GeoPoint> source) {
        if (source == null || source.isEmpty()) {
            return;
        }

        for (GeoPoint point : source) {
            if (point == null) {
                continue;
            }

            if (destination.isEmpty()) {
                destination.add(point);
                continue;
            }

            GeoPoint last = destination.get(destination.size() - 1);
            if (last.distanceToAsDouble(point) > MIN_POINT_SPACING_METERS) {
                destination.add(point);
            }
        }
    }
}
