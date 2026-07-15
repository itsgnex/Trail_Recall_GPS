package nisargpatel.deadreckoning.util;

import org.osmdroid.util.GeoPoint;

import java.util.ArrayList;
import java.util.List;

public final class GeoPathUtils {

    private static final double MIN_POINT_SPACING_METERS = 0.5;
    private static final double EARTH_RADIUS_METERS = 6371000.0;

    private GeoPathUtils() {
    }

    public static double distanceBetween(GeoPoint a, GeoPoint b) {
        return a.distanceToAsDouble(b);
    }

    public static GeoPoint projectPointToSegment(GeoPoint p, GeoPoint a, GeoPoint b) {
        double refLat = Math.toRadians(p.getLatitude());
        double cosLat = Math.cos(refLat);

        double ax = Math.toRadians(a.getLongitude()) * EARTH_RADIUS_METERS * cosLat;
        double ay = Math.toRadians(a.getLatitude()) * EARTH_RADIUS_METERS;
        double bx = Math.toRadians(b.getLongitude()) * EARTH_RADIUS_METERS * cosLat;
        double by = Math.toRadians(b.getLatitude()) * EARTH_RADIUS_METERS;
        double px = Math.toRadians(p.getLongitude()) * EARTH_RADIUS_METERS * cosLat;
        double py = Math.toRadians(p.getLatitude()) * EARTH_RADIUS_METERS;

        double abx = bx - ax;
        double aby = by - ay;
        double apx = px - ax;
        double apy = py - ay;
        double abLenSq = abx * abx + aby * aby;
        double t = abLenSq == 0 ? 0 : (apx * abx + apy * aby) / abLenSq;
        t = Math.max(0, Math.min(1, t));

        double sx = ax + t * abx;
        double sy = ay + t * aby;
        double lat = Math.toDegrees(sy / EARTH_RADIUS_METERS);
        double lon = Math.toDegrees(sx / (EARTH_RADIUS_METERS * cosLat));
        return new GeoPoint(lat, lon);
    }

    public static double bearingBetween(GeoPoint from, GeoPoint to) {
        double lat1 = Math.toRadians(from.getLatitude());
        double lat2 = Math.toRadians(to.getLatitude());
        double dLon = Math.toRadians(to.getLongitude() - from.getLongitude());
        double y = Math.sin(dLon) * Math.cos(lat2);
        double x = Math.cos(lat1) * Math.sin(lat2)
                - Math.sin(lat1) * Math.cos(lat2) * Math.cos(dLon);
        return (Math.toDegrees(Math.atan2(y, x)) + 360.0) % 360.0;
    }

    public static double normalizeBearingDelta(double delta) {
        return (delta + 540.0) % 360.0 - 180.0;
    }

    public static double signedAngleDelta(double outgoingBearing, double incomingBearing) {
        return normalizeBearingDelta(outgoingBearing - incomingBearing);
    }

    public static double bearingAlongRoute(List<GeoPoint> route, double distanceMeters) {
        if (route == null || route.size() < 2) {
            return 0;
        }
        if (distanceMeters <= 0) {
            return bearingBetween(route.get(0), route.get(1));
        }

        double traveled = 0;
        for (int i = 1; i < route.size(); i++) {
            GeoPoint start = route.get(i - 1);
            GeoPoint end = route.get(i);
            if (start == null || end == null) {
                continue;
            }
            double segment = start.distanceToAsDouble(end);
            if (traveled + segment >= distanceMeters) {
                return bearingBetween(start, end);
            }
            traveled += segment;
        }
        return bearingBetween(route.get(route.size() - 2), route.get(route.size() - 1));
    }

    public static List<GeoPoint> interpolateRoute(List<GeoPoint> route, double stepMeters) {
        List<GeoPoint> interpolated = new ArrayList<>();
        if (route == null || route.isEmpty()) {
            return interpolated;
        }

        interpolated.add(route.get(0));
        for (int i = 1; i < route.size(); i++) {
            GeoPoint start = route.get(i - 1);
            GeoPoint end = route.get(i);
            if (start == null || end == null) {
                continue;
            }

            double segmentDistance = start.distanceToAsDouble(end);
            if (segmentDistance <= stepMeters) {
                if (interpolated.get(interpolated.size() - 1).distanceToAsDouble(end) > MIN_POINT_SPACING_METERS) {
                    interpolated.add(end);
                }
                continue;
            }

            int samples = Math.max(1, (int) Math.floor(segmentDistance / stepMeters));
            for (int sample = 1; sample <= samples; sample++) {
                double fraction = Math.min(1.0, (sample * stepMeters) / segmentDistance);
                double lat = start.getLatitude() + (end.getLatitude() - start.getLatitude()) * fraction;
                double lon = start.getLongitude() + (end.getLongitude() - start.getLongitude()) * fraction;
                GeoPoint point = new GeoPoint(lat, lon);
                if (interpolated.get(interpolated.size() - 1).distanceToAsDouble(point) > MIN_POINT_SPACING_METERS) {
                    interpolated.add(point);
                }
            }
            if (interpolated.get(interpolated.size() - 1).distanceToAsDouble(end) > MIN_POINT_SPACING_METERS) {
                interpolated.add(end);
            }
        }
        return interpolated;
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
