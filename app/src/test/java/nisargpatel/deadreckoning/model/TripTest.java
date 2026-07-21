package nisargpatel.deadreckoning.model;

import com.google.gson.Gson;

import nisargpatel.deadreckoning.storage.TripJson;

import org.junit.Test;
import org.osmdroid.util.GeoPoint;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class TripTest {

    @Test
    public void recalculateMetricsFromPath_populatesDistanceAndEndpoints() {
        Trip trip = new Trip();
        trip.addPoint(new GeoPoint(0.0, 0.0));
        trip.addPoint(new GeoPoint(0.0, 0.001));

        trip.recalculateMetricsFromPath();

        assertTrue(trip.getTotalDistance() > 0.0);
        assertEquals(0.0, trip.getStartLatitude(), 0.000001);
        assertEquals(0.0, trip.getStartLongitude(), 0.000001);
        assertEquals(0.0, trip.getEndLatitude(), 0.000001);
        assertEquals(0.001, trip.getEndLongitude(), 0.000001);
    }

    @Test
    public void gsonRoundTrip_preservesPathPoints() {
        Trip trip = new Trip("RoundTrip");
        trip.addPoint(new GeoPoint(12.345678, 98.765432));
        trip.addPoint(new GeoPoint(12.346000, 98.766000));
        trip.recalculateMetricsFromPath();

        Gson gson = TripJson.createGson();
        String json = gson.toJson(trip);
        Trip restored = gson.fromJson(json, Trip.class);

        assertTrue(restored.getPathPoints() != null);
        assertEquals(2, restored.getPathPoints().size());
        assertEquals(12.345678, restored.getPathPoints().get(0).getLatitude(), 0.000001);
        assertEquals(98.766000, restored.getPathPoints().get(1).getLongitude(), 0.000001);
    }

    @Test
    public void gsonRoundTrip_preservesGpsPointMetadata() {
        Trip trip = new Trip("Metadata");
        trip.addPoint(new GeoPoint(12.345678, 98.765432), 1234L, 6.5f, 91.0, "REAL_GPS");

        Gson gson = TripJson.createGson();
        Trip restored = gson.fromJson(gson.toJson(trip), Trip.class);

        assertEquals(1234L, (long) restored.getPathTimestamps().get(0));
        assertEquals(6.5f, restored.getPathAccuracies().get(0), 0.001f);
        assertEquals(91.0, restored.getPathHeadings().get(0), 0.001);
        assertEquals("REAL_GPS", restored.getPathSources().get(0));
    }

    @Test
    public void hasNavigableRoute_requiresRecordedPath_notEndpointFallback() {
        Trip trip = new Trip("Endpoints only");
        trip.setStartLatitude(33.0);
        trip.setStartLongitude(-112.0);
        trip.setEndLatitude(33.01);
        trip.setEndLongitude(-112.01);

        assertEquals(0, trip.getRoutePoints().size());
        assertFalse(trip.hasNavigableRoute());
    }
}
