package nisargpatel.deadreckoning.storage;

import com.google.gson.reflect.TypeToken;

import org.junit.Test;
import org.osmdroid.util.GeoPoint;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;

import nisargpatel.deadreckoning.model.Trip;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class TripStorageGsonTest {

    @Test
    public void listTripRoundTrip_preservesPathPoints() {
        Trip trip = new Trip("Saved route");
        trip.addPoint(new GeoPoint(33.4484, -112.0740));
        trip.addPoint(new GeoPoint(33.4490, -112.0730));
        trip.addPoint(new GeoPoint(33.4495, -112.0720));
        trip.finish();

        List<Trip> trips = new ArrayList<>();
        trips.add(trip);

        String json = TripJson.createGson().toJson(trips);
        Type type = new TypeToken<ArrayList<Trip>>() {}.getType();
        List<Trip> restored = TripJson.createGson().fromJson(json, type);

        assertNotNull(restored);
        assertEquals(1, restored.size());

        Trip restoredTrip = restored.get(0);
        assertEquals(3, restoredTrip.getRoutePoints().size());
        assertEquals(33.4484, restoredTrip.getRoutePoints().get(0).getLatitude(), 0.000001);
        assertEquals(-112.0720, restoredTrip.getRoutePoints().get(2).getLongitude(), 0.000001);
        assertTrue(restoredTrip.hasNavigableRoute());
    }

    @Test
    public void legacyGeoPointFieldsStillDeserialize() {
        String json = "[{\"id\":\"1\",\"startLatitude\":1.0,\"startLongitude\":2.0,\"endLatitude\":3.0,\"endLongitude\":4.0,"
                + "\"pathPoints\":[{\"mLatitude\":1.0,\"mLongitude\":2.0,\"mAltitude\":0.0},"
                + "{\"mLatitude\":3.0,\"mLongitude\":4.0,\"mAltitude\":0.0}]}]";

        Type type = new TypeToken<ArrayList<Trip>>() {}.getType();
        List<Trip> restored = TripJson.createGson().fromJson(json, type);

        assertEquals(2, restored.get(0).getRoutePoints().size());
        assertTrue(restored.get(0).hasNavigableRoute());
    }
}
