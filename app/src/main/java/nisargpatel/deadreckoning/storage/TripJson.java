package nisargpatel.deadreckoning.storage;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import org.osmdroid.util.GeoPoint;

public final class TripJson {

    private TripJson() {
    }

    public static Gson createGson() {
        return new GsonBuilder()
                .registerTypeAdapter(GeoPoint.class, new GeoPointTypeAdapter())
                .create();
    }
}
