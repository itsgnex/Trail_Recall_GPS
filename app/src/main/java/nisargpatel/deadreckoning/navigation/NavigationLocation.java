package nisargpatel.deadreckoning.navigation;

import org.osmdroid.util.GeoPoint;

public class NavigationLocation {

    private final double latitude;
    private final double longitude;
    private final float accuracyMeters;
    private final Double headingDegrees;
    private final long timestampMillis;
    private final boolean simulated;

    public NavigationLocation(double latitude, double longitude, float accuracyMeters,
                              Double headingDegrees, long timestampMillis, boolean simulated) {
        this.latitude = latitude;
        this.longitude = longitude;
        this.accuracyMeters = accuracyMeters;
        this.headingDegrees = headingDegrees;
        this.timestampMillis = timestampMillis;
        this.simulated = simulated;
    }

    public double getLatitude() {
        return latitude;
    }

    public double getLongitude() {
        return longitude;
    }

    public float getAccuracyMeters() {
        return accuracyMeters;
    }

    public Double getHeadingDegrees() {
        return headingDegrees;
    }

    public long getTimestampMillis() {
        return timestampMillis;
    }

    public boolean isSimulated() {
        return simulated;
    }

    public GeoPoint toGeoPoint() {
        return new GeoPoint(latitude, longitude);
    }
}
