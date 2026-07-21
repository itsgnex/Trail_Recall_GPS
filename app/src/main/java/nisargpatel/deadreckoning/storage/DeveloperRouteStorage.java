package nisargpatel.deadreckoning.storage;

import android.content.Context;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;

import org.osmdroid.util.GeoPoint;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.lang.reflect.Type;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import nisargpatel.deadreckoning.model.DeveloperRoute;
import nisargpatel.deadreckoning.model.RouteBoundingBox;
import nisargpatel.deadreckoning.util.GeoPathUtils;

public class DeveloperRouteStorage {

    private static final String FILE_NAME = "developer_routes.json";

    private final File storageFile;
    private final Gson gson;

    public DeveloperRouteStorage(Context context) {
        this(new File(context.getFilesDir(), FILE_NAME));
    }

    DeveloperRouteStorage(File storageFile) {
        this.storageFile = storageFile;
        this.gson = TripJson.createGson();
    }

    public synchronized List<DeveloperRoute> getAllRoutes() {
        if (!storageFile.exists()) {
            return new ArrayList<>();
        }
        try (FileReader reader = new FileReader(storageFile)) {
            Type type = new TypeToken<ArrayList<DeveloperRoute>>(){}.getType();
            List<DeveloperRoute> routes = gson.fromJson(reader, type);
            return routes != null ? routes : new ArrayList<>();
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    public synchronized DeveloperRoute getRoute(String id) {
        for (DeveloperRoute route : getAllRoutes()) {
            if (route != null && route.getId() != null && route.getId().equals(id)) {
                return route;
            }
        }
        return null;
    }

    public synchronized void saveRoute(DeveloperRoute route) {
        if (route == null || route.getId() == null) {
            return;
        }
        List<DeveloperRoute> routes = getAllRoutes();
        boolean replaced = false;
        for (int i = 0; i < routes.size(); i++) {
            DeveloperRoute existing = routes.get(i);
            if (existing != null && route.getId().equals(existing.getId())) {
                routes.set(i, route);
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            routes.add(route);
        }
        write(routes);
    }

    public synchronized void deleteRoute(String id) {
        List<DeveloperRoute> routes = getAllRoutes();
        routes.removeIf(route -> route != null && id.equals(route.getId()));
        write(routes);
    }

    public synchronized void renameRoute(String id, String newName) {
        DeveloperRoute route = getRoute(id);
        if (route == null) {
            return;
        }
        route.setName(newName);
        saveRoute(route);
    }

    public synchronized DeveloperRoute duplicateRoute(String id) {
        DeveloperRoute original = getRoute(id);
        if (original == null) {
            return null;
        }
        DeveloperRoute copy = new DeveloperRoute();
        String baseName = original.getName() != null && !original.getName().isEmpty() ? original.getName() : "Route";
        copy.setName(baseName + " Copy");
        copy.setSource(original.getSource());
        copy.setOriginalPoints(new ArrayList<>(original.getOriginalPoints() != null ? original.getOriginalPoints() : new ArrayList<>()));
        copy.setStartPoint(original.getStartPoint());
        copy.setDestinationPoint(original.getDestinationPoint());
        copy.setSimulationPoints(new ArrayList<>(original.getSimulationPoints() != null ? original.getSimulationPoints() : new ArrayList<>()));
        copy.setBoundingBox(original.getBoundingBox());
        copy.setOsmCacheStatus(original.getOsmCacheStatus());
        copy.setDecisionPoints(new ArrayList<>(original.getDecisionPoints() != null ? original.getDecisionPoints() : new ArrayList<>()));
        copy.setOsmRawJson(original.getOsmRawJson());
        copy.setOsmCacheBounds(original.getOsmCacheBounds());
        copy.setOsmFetchTimestamp(original.getOsmFetchTimestamp());
        copy.setOsmCacheExpansionLevel(original.getOsmCacheExpansionLevel());
        saveRoute(copy);
        return copy;
    }

    private void write(List<DeveloperRoute> routes) {
        File tempFile = new File(storageFile.getParentFile(), storageFile.getName() + ".tmp");
        try {
            if (!storageFile.getParentFile().exists()) {
                storageFile.getParentFile().mkdirs();
            }
            for (DeveloperRoute route : routes) {
                if (route != null) {
                    route.syncEndpointsFromOriginalPoints();
                }
            }
            try (FileWriter writer = new FileWriter(tempFile)) {
                gson.toJson(routes, writer);
            }
            try {
                Files.move(tempFile.toPath(), storageFile.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tempFile.toPath(), storageFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception ignored) {
            if (tempFile.exists()) {
                tempFile.delete();
            }
        }
    }

    public static RouteBoundingBox buildBoundingBox(List<GeoPoint> points) {
        if (points == null || points.isEmpty()) {
            return null;
        }
        double north = -90;
        double south = 90;
        double east = -180;
        double west = 180;
        for (GeoPoint point : points) {
            if (point == null) {
                continue;
            }
            north = Math.max(north, point.getLatitude());
            south = Math.min(south, point.getLatitude());
            east = Math.max(east, point.getLongitude());
            west = Math.min(west, point.getLongitude());
        }
        return new RouteBoundingBox(north, east, south, west);
    }

    public static List<GeoPoint> padAndCopy(List<GeoPoint> points) {
        return points == null ? Collections.emptyList() : new ArrayList<>(points);
    }

    public static double routeDistanceMeters(List<GeoPoint> points) {
        if (points == null || points.size() < 2) {
            return 0;
        }
        double distance = 0;
        for (int i = 1; i < points.size(); i++) {
            GeoPoint previous = points.get(i - 1);
            GeoPoint current = points.get(i);
            if (previous == null || current == null) {
                continue;
            }
            distance += GeoPathUtils.distanceBetween(previous, current);
        }
        return distance;
    }
}
