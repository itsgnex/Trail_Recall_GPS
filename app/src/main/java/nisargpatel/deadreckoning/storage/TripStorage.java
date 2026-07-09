package nisargpatel.deadreckoning.storage;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import nisargpatel.deadreckoning.model.Trip;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.List;

public class TripStorage {

    private static final String PREFS_NAME = "TripStorage";
    private static final String TRIPS_KEY = "trips";

    private final SharedPreferences prefs;
    private final Gson gson;

    public TripStorage(Context context) {
        this.prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        this.gson = TripJson.createGson();
    }

    public void saveTrip(Trip trip) {
        List<Trip> trips = getAllTrips();
        trips.removeIf(t -> t.getId().equals(trip.getId()));
        trips.add(trip);

        String json = gson.toJson(trips);
        prefs.edit().putString(TRIPS_KEY, json).apply();
    }

    public List<Trip> getAllTrips() {
        String json = prefs.getString(TRIPS_KEY, "[]");
        Type type = new TypeToken<ArrayList<Trip>>(){}.getType();
        List<Trip> trips = gson.fromJson(json, type);
        return trips != null ? trips : new ArrayList<>();
    }

    public Trip getTrip(String id) {
        List<Trip> trips = getAllTrips();
        for (Trip trip : trips) {
            if (trip.getId().equals(id)) {
                return trip;
            }
        }
        return null;
    }

    public void deleteTrip(String id) {
        List<Trip> trips = getAllTrips();
        trips.removeIf(t -> t.getId().equals(id));

        String json = gson.toJson(trips);
        prefs.edit().putString(TRIPS_KEY, json).apply();
    }

    public List<Trip> getRecentTrips(int count) {
        List<Trip> trips = getAllTrips();
        trips.sort((t1, t2) -> Long.compare(t2.getStartTime(), t1.getStartTime()));
        return trips.subList(0, Math.min(count, trips.size()));
    }

    public Trip getLatestTrip() {
        List<Trip> trips = getRecentTrips(1);
        return trips.isEmpty() ? null : trips.get(0);
    }

    public int getTotalTrips() {
        return getAllTrips().size();
    }

    public double getTotalDistance() {
        double total = 0;
        for (Trip trip : getAllTrips()) {
            total += trip.getTotalDistance();
        }
        return total;
    }

    public int getTotalSteps() {
        int total = 0;
        for (Trip trip : getAllTrips()) {
            total += trip.getTotalSteps();
        }
        return total;
    }
}
