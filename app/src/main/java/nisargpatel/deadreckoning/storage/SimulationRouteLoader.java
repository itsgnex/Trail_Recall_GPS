package nisargpatel.deadreckoning.storage;

import android.content.Context;
import android.content.res.AssetManager;

import com.google.gson.Gson;

import org.osmdroid.util.GeoPoint;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public final class SimulationRouteLoader {

    private SimulationRouteLoader() {
    }

    public static SimulationRoute load(Context context, String assetName) {
        try {
            AssetManager assets = context.getAssets();
            try (InputStream inputStream = assets.open("simulation_routes/" + assetName);
                 InputStreamReader reader = new InputStreamReader(inputStream, StandardCharsets.UTF_8)) {
                return new Gson().fromJson(reader, SimulationRoute.class);
            }
        } catch (Exception e) {
            return null;
        }
    }

    public static final class SimulationRoute {
        private String name;
        private List<Point> points = new ArrayList<>();

        public String getName() {
            return name;
        }

        public List<Point> getPoints() {
            return points;
        }

        public List<GeoPoint> toGeoPoints() {
            List<GeoPoint> geoPoints = new ArrayList<>();
            for (Point point : points) {
                if (point != null) {
                    geoPoints.add(new GeoPoint(point.latitude, point.longitude));
                }
            }
            return geoPoints;
        }
    }

    public static final class Point {
        private double latitude;
        private double longitude;
    }
}
