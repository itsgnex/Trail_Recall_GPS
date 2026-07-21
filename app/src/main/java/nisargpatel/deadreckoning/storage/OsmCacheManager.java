package nisargpatel.deadreckoning.storage;

import android.content.Context;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import org.osmdroid.util.GeoPoint;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;

import nisargpatel.deadreckoning.model.DecisionPoint;
import nisargpatel.deadreckoning.model.RouteBoundingBox;
import nisargpatel.deadreckoning.model.Trip;

public class OsmCacheManager {

    public static final int CACHE_VERSION = 1;
    private static final String OVERPASS_URL = "https://overpass-api.de/api/interpreter";
    private static final int CONNECT_TIMEOUT_MS = 10_000;
    private static final int READ_TIMEOUT_MS = 25_000;
    private static final double DEFAULT_EXPANSION_METERS = 750.0;
    private static final double CONTEXT_PADDING_METERS = 50.0;

    private final Context context;
    private final Gson gson = new GsonBuilder().create();
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private Future<?> runningTask;

    public OsmCacheManager(Context context) {
        this.context = context.getApplicationContext();
    }

    public synchronized void cancel() {
        if (runningTask != null) {
            runningTask.cancel(true);
            runningTask = null;
        }
    }

    public synchronized Future<?> refreshAsync(String cacheKey,
                                               List<GeoPoint> route,
                                               Trip trip,
                                               Consumer<String> statusCallback,
                                               Consumer<OsmSnapshot> resultCallback) {
        cancel();
        runningTask = executor.submit(() -> {
            try {
                OsmSnapshot snapshot = loadSnapshot(cacheKey, route, statusCallback);
                if (trip != null && snapshot != null) {
                    trip.setOsmCacheVersion(snapshot.cacheVersion);
                    trip.setOsmRawJson(snapshot.rawJson);
                    trip.setDecisionPoints(snapshot.decisionPoints);
                }
                if (resultCallback != null) {
                    resultCallback.accept(snapshot);
                }
            } catch (Exception e) {
                if (statusCallback != null) {
                    statusCallback.accept("OSM cache failed: " + e.getMessage());
                }
            }
        });
        return runningTask;
    }

    public OsmSnapshot loadSnapshot(String cacheKey, List<GeoPoint> route, Consumer<String> statusCallback) {
        OsmSnapshot cached = readCache(cacheKey);
        if (cached != null && cached.cacheVersion == CACHE_VERSION) {
            if (statusCallback != null) {
                statusCallback.accept("OSM cache hit");
            }
            return cached;
        }

        if (cached != null && cached.rawJson != null && !cached.rawJson.isEmpty()) {
            OsmSnapshot rebuilt = rebuildFromRaw(cacheKey, route, cached.rawJson, statusCallback);
            if (rebuilt != null) {
                writeCache(cacheKey, rebuilt);
                return rebuilt;
            }
        }

        String rawJson = fetchOverpass(route, statusCallback);
        if (rawJson == null || rawJson.isEmpty()) {
            return cached != null ? cached : new OsmSnapshot(CACHE_VERSION, null, new ArrayList<>());
        }

        RouteBoundingBox bounds = routeBoundingBox(route, 0.001, 0.001);
        OsmSnapshot snapshot = rebuildFromRaw(cacheKey, route, rawJson, statusCallback);
        if (snapshot == null) {
            snapshot = new OsmSnapshot(CACHE_VERSION, rawJson, new ArrayList<>());
        }
        snapshot.bounds = bounds;
        snapshot.fetchTimestamp = System.currentTimeMillis();
        snapshot.expansionLevel = 0;
        writeCache(cacheKey, snapshot);
        return snapshot;
    }

    public OsmSnapshot loadExpandedSnapshot(String cacheKey,
                                            List<GeoPoint> route,
                                            GeoPoint focusPoint,
                                            int expansionLevel,
                                            Consumer<String> statusCallback) {
        if (route == null || route.size() < 2 || expansionLevel < 1) {
            return null;
        }
        RouteBoundingBox bounds = expandedBoundingBox(route, focusPoint, expansionLevel);
        String rawJson = fetchOverpass(bounds, statusCallback);
        if (rawJson == null || rawJson.isEmpty()) {
            return null;
        }
        OsmSnapshot snapshot = rebuildFromRaw(cacheKey, route, rawJson, statusCallback);
        if (snapshot == null) {
            snapshot = new OsmSnapshot(CACHE_VERSION, rawJson, new ArrayList<>());
        }
        snapshot.bounds = bounds;
        snapshot.fetchTimestamp = System.currentTimeMillis();
        snapshot.expansionLevel = expansionLevel;
        writeCache(cacheKey, snapshot);
        return snapshot;
    }

    public SemanticSnapshot loadSemanticContextSnapshot(String cacheKey,
                                                        List<GeoPoint> route,
                                                        Consumer<String> statusCallback) {
        SemanticSnapshot cached = readSemanticCache(cacheKey);
        if (cached != null && cached.cacheVersion == CACHE_VERSION && cached.rawJson != null && !cached.rawJson.isEmpty()) {
            return cached;
        }
        RouteBoundingBox bounds = contextBoundingBox(route);
        String rawJson = fetchSemanticOverpass(bounds, statusCallback);
        if (rawJson == null || rawJson.isEmpty()) {
            return cached;
        }
        SemanticSnapshot snapshot = new SemanticSnapshot();
        snapshot.cacheVersion = CACHE_VERSION;
        snapshot.rawJson = rawJson;
        snapshot.bounds = bounds;
        snapshot.fetchTimestamp = System.currentTimeMillis();
        writeSemanticCache(cacheKey, snapshot);
        return snapshot;
    }

    public OsmSnapshot rebuildFromRaw(String cacheKey, List<GeoPoint> route, String rawJson, Consumer<String> statusCallback) {
        if (route == null || route.size() < 2 || rawJson == null || rawJson.isEmpty()) {
            return null;
        }
        if (statusCallback != null) {
            statusCallback.accept("Detecting junctions");
        }
        List<DecisionPoint> decisionPoints = OsmJunctionDetector.detectDecisionPoints(route, rawJson);
        return new OsmSnapshot(CACHE_VERSION, rawJson, decisionPoints);
    }

    private String fetchOverpass(List<GeoPoint> route, Consumer<String> statusCallback) {
        if (route == null || route.isEmpty()) {
            return null;
        }
        RouteBoundingBox routeBounds = routeBoundingBox(route, 0.001, 0.001);
        return fetchOverpass(routeBounds, statusCallback);
    }

    private String fetchOverpass(RouteBoundingBox box, Consumer<String> statusCallback) {
        if (box == null) {
            return null;
        }
        String query = String.format(Locale.US,
                "[out:json][timeout:25];(way[\"highway\"~\"^(footway|path|pedestrian|steps|track|living_street|residential|service)$\"][\"area\"!=\"yes\"][\"access\"!=\"private\"][\"access\"!=\"no\"][\"foot\"!=\"no\"][\"foot\"!=\"private\"](%.6f,%.6f,%.6f,%.6f););out body;>;out skel qt;",
                box.getSouth(), box.getWest(), box.getNorth(), box.getEast());

        return postOverpass(query, statusCallback, "Downloading OSM", "OSM unavailable");
    }

    private String postOverpass(String query,
                                Consumer<String> statusCallback,
                                String firstStatus,
                                String unavailableStatus) {
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                if (statusCallback != null) {
                    statusCallback.accept(attempt == 0 ? firstStatus : "Retrying OSM");
                }
                HttpURLConnection connection = (HttpURLConnection) new URL(OVERPASS_URL).openConnection();
                connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
                connection.setReadTimeout(READ_TIMEOUT_MS);
                connection.setRequestMethod("POST");
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
                byte[] body = ("data=" + java.net.URLEncoder.encode(query, StandardCharsets.UTF_8.name())).getBytes(StandardCharsets.UTF_8);
                connection.getOutputStream().write(body);
                int code = connection.getResponseCode();
                if (code >= 200 && code < 300) {
                    try (InputStream inputStream = connection.getInputStream();
                         InputStreamReader inputStreamReader = new InputStreamReader(inputStream, StandardCharsets.UTF_8);
                         BufferedReader reader = new BufferedReader(inputStreamReader)) {
                        StringBuilder builder = new StringBuilder();
                        String line;
                        while ((line = reader.readLine()) != null) {
                            builder.append(line);
                        }
                        return builder.toString();
                    }
                }
            } catch (Exception e) {
                if (attempt == 2 && statusCallback != null) {
                    statusCallback.accept(unavailableStatus);
                }
                try {
                    Thread.sleep(300L * (attempt + 1));
                } catch (InterruptedException interruptedException) {
                    Thread.currentThread().interrupt();
                    return null;
                }
            }
        }
        return null;
    }

    private String fetchSemanticOverpass(RouteBoundingBox box, Consumer<String> statusCallback) {
        if (box == null) {
            return null;
        }
        String query = String.format(Locale.US,
                "[out:json][timeout:25];(" +
                        "nwr[\"highway\"~\"^(footway|path|pedestrian|steps|track|service|residential|tertiary|secondary|primary)$\"](%.6f,%.6f,%.6f,%.6f);" +
                        "nwr[\"amenity\"=\"parking\"](%.6f,%.6f,%.6f,%.6f);" +
                        "nwr[\"parking\"](%.6f,%.6f,%.6f,%.6f);" +
                        "nwr[\"leisure\"](%.6f,%.6f,%.6f,%.6f);" +
                        "nwr[\"building\"](%.6f,%.6f,%.6f,%.6f);" +
                        "nwr[\"waterway\"](%.6f,%.6f,%.6f,%.6f);" +
                        "nwr[\"bridge\"](%.6f,%.6f,%.6f,%.6f);" +
                        "nwr[\"man_made\"=\"bridge\"](%.6f,%.6f,%.6f,%.6f);" +
                        "nwr[\"landuse\"~\"^(recreation_ground|grass)$\"](%.6f,%.6f,%.6f,%.6f);" +
                        "nwr[\"entrance\"](%.6f,%.6f,%.6f,%.6f);" +
                        "nwr[\"barrier\"=\"gate\"](%.6f,%.6f,%.6f,%.6f);" +
                        ");out body;>;out skel qt;",
                box.getSouth(), box.getWest(), box.getNorth(), box.getEast(),
                box.getSouth(), box.getWest(), box.getNorth(), box.getEast(),
                box.getSouth(), box.getWest(), box.getNorth(), box.getEast(),
                box.getSouth(), box.getWest(), box.getNorth(), box.getEast(),
                box.getSouth(), box.getWest(), box.getNorth(), box.getEast(),
                box.getSouth(), box.getWest(), box.getNorth(), box.getEast(),
                box.getSouth(), box.getWest(), box.getNorth(), box.getEast(),
                box.getSouth(), box.getWest(), box.getNorth(), box.getEast(),
                box.getSouth(), box.getWest(), box.getNorth(), box.getEast(),
                box.getSouth(), box.getWest(), box.getNorth(), box.getEast(),
                box.getSouth(), box.getWest(), box.getNorth(), box.getEast());
        return postOverpass(query, statusCallback, "Downloading route context", "Route context unavailable");
    }

    public static RouteBoundingBox buildCacheBounds(List<GeoPoint> route) {
        return routeBoundingBox(route, 0.001, 0.001);
    }

    private static RouteBoundingBox expandedBoundingBox(List<GeoPoint> route, GeoPoint focusPoint, int expansionLevel) {
        RouteBoundingBox base = routeBoundingBox(route, 0, 0);
        if (base == null) {
            return null;
        }
        if (focusPoint != null) {
            base.setNorth(Math.max(base.getNorth(), focusPoint.getLatitude()));
            base.setSouth(Math.min(base.getSouth(), focusPoint.getLatitude()));
            base.setEast(Math.max(base.getEast(), focusPoint.getLongitude()));
            base.setWest(Math.min(base.getWest(), focusPoint.getLongitude()));
        }
        double meters = DEFAULT_EXPANSION_METERS * Math.max(1, expansionLevel);
        double midLat = (base.getNorth() + base.getSouth()) / 2.0;
        double latPad = meters / 111_320.0;
        double lonPad = meters / (111_320.0 * Math.max(0.2, Math.cos(Math.toRadians(midLat))));
        return new RouteBoundingBox(base.getNorth() + latPad, base.getEast() + lonPad,
                base.getSouth() - latPad, base.getWest() - lonPad);
    }

    private static RouteBoundingBox contextBoundingBox(List<GeoPoint> route) {
        RouteBoundingBox base = routeBoundingBox(route, 0, 0);
        if (base == null) {
            return null;
        }
        double midLat = (base.getNorth() + base.getSouth()) / 2.0;
        double latPad = CONTEXT_PADDING_METERS / 111_320.0;
        double lonPad = CONTEXT_PADDING_METERS / (111_320.0 * Math.max(0.2, Math.cos(Math.toRadians(midLat))));
        return new RouteBoundingBox(base.getNorth() + latPad, base.getEast() + lonPad,
                base.getSouth() - latPad, base.getWest() - lonPad);
    }

    private static RouteBoundingBox routeBoundingBox(List<GeoPoint> route, double paddingLat, double paddingLon) {
        if (route == null || route.isEmpty()) {
            return null;
        }
        double north = -90.0;
        double south = 90.0;
        double east = -180.0;
        double west = 180.0;
        for (GeoPoint point : route) {
            if (point == null) {
                continue;
            }
            north = Math.max(north, point.getLatitude());
            south = Math.min(south, point.getLatitude());
            east = Math.max(east, point.getLongitude());
            west = Math.min(west, point.getLongitude());
        }
        return new RouteBoundingBox(north + paddingLat, east + paddingLon, south - paddingLat, west - paddingLon);
    }

    private File cacheFile(String cacheKey) {
        File dir = new File(context.getCacheDir(), "osm-cache");
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return new File(dir, sanitize(cacheKey) + ".json");
    }

    private File semanticCacheFile(String cacheKey) {
        File dir = new File(context.getCacheDir(), "osm-context-cache");
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return new File(dir, sanitize(cacheKey) + ".json");
    }

    private OsmSnapshot readCache(String cacheKey) {
        File file = cacheFile(cacheKey);
        if (!file.exists()) {
            return null;
        }
        try (FileReader reader = new FileReader(file)) {
            return gson.fromJson(reader, OsmSnapshot.class);
        } catch (Exception e) {
            return null;
        }
    }

    private SemanticSnapshot readSemanticCache(String cacheKey) {
        File file = semanticCacheFile(cacheKey);
        if (!file.exists()) {
            return null;
        }
        try (FileReader reader = new FileReader(file)) {
            return gson.fromJson(reader, SemanticSnapshot.class);
        } catch (Exception e) {
            return null;
        }
    }

    private void writeCache(String cacheKey, OsmSnapshot snapshot) {
        if (snapshot == null) {
            return;
        }
        File file = cacheFile(cacheKey);
        try (FileWriter writer = new FileWriter(file)) {
            gson.toJson(snapshot, writer);
        } catch (Exception ignored) {
        }
    }

    private void writeSemanticCache(String cacheKey, SemanticSnapshot snapshot) {
        if (snapshot == null) {
            return;
        }
        File file = semanticCacheFile(cacheKey);
        try (FileWriter writer = new FileWriter(file)) {
            gson.toJson(snapshot, writer);
        } catch (Exception ignored) {
        }
    }

    private String sanitize(String value) {
        return value == null ? "default" : value.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    public static final class OsmSnapshot {
        public int cacheVersion;
        public String rawJson;
        public List<DecisionPoint> decisionPoints;
        public RouteBoundingBox bounds;
        public long fetchTimestamp;
        public int expansionLevel;

        public OsmSnapshot() {
        }

        public OsmSnapshot(int cacheVersion, String rawJson, List<DecisionPoint> decisionPoints) {
            this.cacheVersion = cacheVersion;
            this.rawJson = rawJson;
            this.decisionPoints = decisionPoints != null ? decisionPoints : new ArrayList<>();
        }
    }

    public static final class SemanticSnapshot {
        public int cacheVersion;
        public String rawJson;
        public RouteBoundingBox bounds;
        public long fetchTimestamp;
    }
}
