package nisargpatel.deadreckoning.storage;

import android.util.Xml;

import org.osmdroid.util.GeoPoint;
import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

public final class DeveloperRouteGpxParser {

    private static final double MIN_VALID_LAT = -90.0;
    private static final double MAX_VALID_LAT = 90.0;
    private static final double MIN_VALID_LON = -180.0;
    private static final double MAX_VALID_LON = 180.0;

    private DeveloperRouteGpxParser() {
    }

    public static List<GeoPoint> parseLongestRoute(InputStream inputStream) throws XmlPullParserException, java.io.IOException {
        List<List<GeoPoint>> segments = parseSegments(inputStream);
        List<GeoPoint> best = new ArrayList<>();
        for (List<GeoPoint> segment : segments) {
            if (segment != null && segment.size() > best.size()) {
                best = segment;
            }
        }
        return best;
    }

    public static List<List<GeoPoint>> parseSegments(InputStream inputStream) throws XmlPullParserException, java.io.IOException {
        List<List<GeoPoint>> segments = new ArrayList<>();
        if (inputStream == null) {
            return segments;
        }

        XmlPullParser parser = Xml.newPullParser();
        parser.setInput(inputStream, null);
        int eventType = parser.getEventType();
        List<GeoPoint> currentSegment = null;

        while (eventType != XmlPullParser.END_DOCUMENT) {
            String name = parser.getName();
            if (eventType == XmlPullParser.START_TAG) {
                if ("trkseg".equals(name) || "rte".equals(name)) {
                    currentSegment = new ArrayList<>();
                } else if ("trkpt".equals(name) || "rtept".equals(name)) {
                    GeoPoint point = parsePoint(parser);
                    if (point != null && currentSegment != null) {
                        appendIfUnique(currentSegment, point);
                    }
                }
            } else if (eventType == XmlPullParser.END_TAG) {
                if (("trkseg".equals(name) || "rte".equals(name)) && currentSegment != null) {
                    if (currentSegment.size() >= 2) {
                        segments.add(currentSegment);
                    }
                    currentSegment = null;
                }
            }
            eventType = parser.next();
        }

        return segments;
    }

    private static GeoPoint parsePoint(XmlPullParser parser) {
        try {
            String latAttr = parser.getAttributeValue(null, "lat");
            String lonAttr = parser.getAttributeValue(null, "lon");
            if (latAttr == null || lonAttr == null) {
                return null;
            }

            double lat = Double.parseDouble(latAttr);
            double lon = Double.parseDouble(lonAttr);
            if (lat < MIN_VALID_LAT || lat > MAX_VALID_LAT || lon < MIN_VALID_LON || lon > MAX_VALID_LON) {
                return null;
            }
            return new GeoPoint(lat, lon);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static void appendIfUnique(List<GeoPoint> points, GeoPoint point) {
        if (points.isEmpty()) {
            points.add(point);
            return;
        }
        GeoPoint last = points.get(points.size() - 1);
        if (last.distanceToAsDouble(point) > 0.25) {
            points.add(point);
        }
    }
}
