package nisargpatel.deadreckoning.activity;

import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.button.MaterialButton;

import org.osmdroid.api.IMapController;
import org.osmdroid.api.IGeoPoint;
import org.osmdroid.events.MapEventsReceiver;
import org.osmdroid.tileprovider.tilesource.TileSourceFactory;
import org.osmdroid.util.BoundingBox;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.MapEventsOverlay;
import org.osmdroid.views.overlay.Overlay;
import org.osmdroid.views.overlay.Polyline;
import org.osmdroid.views.overlay.Marker;
import org.osmdroid.views.overlay.gestures.RotationGestureOverlay;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import nisargpatel.deadreckoning.R;
import nisargpatel.deadreckoning.model.DeveloperRoute;
import nisargpatel.deadreckoning.model.RouteBoundingBox;
import nisargpatel.deadreckoning.storage.DeveloperRouteGpxParser;
import nisargpatel.deadreckoning.storage.DeveloperRouteStorage;
import nisargpatel.deadreckoning.storage.OsmCacheManager;
import nisargpatel.deadreckoning.util.GeoPathUtils;

public class DeveloperRouteBuilderActivity extends AppCompatActivity {

    private static final String PREFS_NAME = "developer_route_builder";
    private static final String PREF_CENTER_LAT = "center_lat";
    private static final String PREF_CENTER_LON = "center_lon";
    private static final String PREF_ZOOM = "zoom";

    private final ActivityResultLauncher<String[]> gpxPickerLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(),
            uri -> {
                if (uri != null) {
                    importGpx(uri);
                }
            }
    );

    private final List<GeoPoint> originalPoints = new ArrayList<>();
    private final List<GeoPoint> simulationPoints = new ArrayList<>();
    private final List<Overlay> routeOverlays = new ArrayList<>();

    private DeveloperRouteStorage routeStorage;
    private OsmCacheManager osmCacheManager;
    private DeveloperRoute loadedRoute;

    private MapView mapView;
    private Polyline routePolyline;
    private EditText editRouteName;
    private TextView textPointCount;
    private TextView textStatus;
    private TextView textRouteInfo;
    private MaterialButton buttonDrawRoute;
    private MaterialButton buttonUndo;
    private MaterialButton buttonClear;
    private MaterialButton buttonFinish;
    private MaterialButton buttonImportGpx;
    private MaterialButton buttonSave;
    private MaterialButton buttonSavedRoutes;
    private MaterialButton buttonSimulate;
    private MaterialButton buttonRebuildOsm;

    private boolean drawingMode = false;
    private boolean geometryDirty = false;
    private boolean importedFromGpx = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_developer_route_builder);

        routeStorage = new DeveloperRouteStorage(this);
        osmCacheManager = new OsmCacheManager(this);

        initViews();
        initMap();
        loadRouteFromIntent();
        updateUi();
    }

    private void initViews() {
        editRouteName = findViewById(R.id.editRouteName);
        textPointCount = findViewById(R.id.textPointCount);
        textStatus = findViewById(R.id.textStatus);
        textRouteInfo = findViewById(R.id.textRouteInfo);
        buttonDrawRoute = findViewById(R.id.buttonDrawRoute);
        buttonUndo = findViewById(R.id.buttonUndo);
        buttonClear = findViewById(R.id.buttonClear);
        buttonFinish = findViewById(R.id.buttonFinish);
        buttonImportGpx = findViewById(R.id.buttonImportGpx);
        buttonSave = findViewById(R.id.buttonSave);
        buttonSavedRoutes = findViewById(R.id.buttonSavedRoutes);
        buttonSimulate = findViewById(R.id.buttonSimulate);
        buttonRebuildOsm = findViewById(R.id.buttonRebuildOsm);

        buttonDrawRoute.setOnClickListener(v -> {
            drawingMode = !drawingMode;
            updateUi();
        });
        buttonUndo.setOnClickListener(v -> {
            if (!originalPoints.isEmpty()) {
                originalPoints.remove(originalPoints.size() - 1);
                markGeometryDirty();
                rebuildSimulationPoints();
                renderRoute();
                updateUi();
            }
        });
        buttonClear.setOnClickListener(v -> {
            originalPoints.clear();
            simulationPoints.clear();
            drawingMode = false;
            markGeometryDirty();
            renderRoute();
            updateUi();
        });
        buttonFinish.setOnClickListener(v -> {
            drawingMode = false;
            rebuildSimulationPoints();
            renderRoute();
            updateUi();
        });
        buttonImportGpx.setOnClickListener(v -> gpxPickerLauncher.launch(new String[]{"application/gpx+xml", "application/xml", "text/xml", "*/*"}));
        buttonSave.setOnClickListener(v -> saveRoute());
        buttonSavedRoutes.setOnClickListener(v -> startActivity(new Intent(this, DeveloperRouteLibraryActivity.class)));
        buttonSimulate.setOnClickListener(v -> simulateCurrentRoute());
        buttonRebuildOsm.setOnClickListener(v -> rebuildOsmForCurrentRoute());
    }

    private void initMap() {
        mapView = findViewById(R.id.mapView);
        mapView.setTileSource(TileSourceFactory.MAPNIK);
        mapView.setMultiTouchControls(true);
        RotationGestureOverlay rotationGestureOverlay = new RotationGestureOverlay(this, mapView);
        rotationGestureOverlay.setEnabled(true);
        mapView.getOverlays().add(rotationGestureOverlay);

        routePolyline = new Polyline();
        routePolyline.getOutlinePaint().setColor(0xFF1565C0);
        routePolyline.getOutlinePaint().setStrokeWidth(10f);
        routePolyline.getOutlinePaint().setStrokeCap(android.graphics.Paint.Cap.ROUND);

        MapEventsReceiver receiver = new MapEventsReceiver() {
            @Override
            public boolean singleTapConfirmedHelper(GeoPoint p) {
                if (!drawingMode) {
                    return false;
                }
                addPoint(p);
                return true;
            }

            @Override
            public boolean longPressHelper(GeoPoint p) {
                return false;
            }
        };
        mapView.getOverlays().add(new MapEventsOverlay(receiver));

        IMapController controller = mapView.getController();
        controller.setZoom(loadSavedZoom());

        SharedPreferences prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE);
        double centerLat = prefs.getFloat(PREF_CENTER_LAT, Float.NaN);
        double centerLon = prefs.getFloat(PREF_CENTER_LON, Float.NaN);
        if (!Double.isNaN(centerLat) && !Double.isNaN(centerLon)) {
            controller.setCenter(new GeoPoint(centerLat, centerLon));
        }
    }

    private void loadRouteFromIntent() {
        String routeId = getIntent().getStringExtra("route_id");
        if (routeId == null || routeId.isEmpty()) {
            renderRoute();
            return;
        }

        DeveloperRoute route = routeStorage.getRoute(routeId);
        if (route == null) {
            Toast.makeText(this, "Saved route not found", Toast.LENGTH_LONG).show();
            renderRoute();
            return;
        }

        loadedRoute = route;
        editRouteName.setText(route.getName() != null ? route.getName() : "");
        originalPoints.clear();
        originalPoints.addAll(DeveloperRouteStorage.padAndCopy(route.getOriginalPoints()));
        simulationPoints.clear();
        if (route.getSimulationPoints() != null && !route.getSimulationPoints().isEmpty()) {
            simulationPoints.addAll(DeveloperRouteStorage.padAndCopy(route.getSimulationPoints()));
        } else {
            rebuildSimulationPoints();
        }
        drawingMode = false;
        geometryDirty = false;
        importedFromGpx = route.getSource() == DeveloperRoute.Source.GPX;
        renderRoute();
        fitRouteOnMap();
        updateUi();
        textStatus.setText(route.getOsmCacheStatus() != null ? route.getOsmCacheStatus() : "Route loaded");
    }

    private void addPoint(@NonNull GeoPoint point) {
        originalPoints.add(point);
        importedFromGpx = false;
        markGeometryDirty();
        rebuildSimulationPoints();
        renderRoute();
        updateUi();
    }

    private void markGeometryDirty() {
        geometryDirty = true;
        if (textStatus != null) {
            textStatus.setText("Edited route - save to persist changes");
        }
    }

    private void rebuildSimulationPoints() {
        simulationPoints.clear();
        simulationPoints.addAll(GeoPathUtils.interpolateRoute(originalPoints, 4.0));
    }

    private void renderRoute() {
        if (mapView == null) {
            return;
        }
        mapView.getOverlays().removeAll(routeOverlays);
        routeOverlays.clear();

        routePolyline.setPoints(new ArrayList<>(originalPoints));
        routeOverlays.add(routePolyline);

        if (!originalPoints.isEmpty()) {
            routeOverlays.add(addEndpointMarker(originalPoints.get(0), "START", 0xFF2E7D32));
            if (originalPoints.size() > 1) {
                routeOverlays.add(addEndpointMarker(originalPoints.get(originalPoints.size() - 1), "DESTINATION", 0xFFC62828));
            }
        }

        mapView.getOverlays().addAll(routeOverlays);
        mapView.invalidate();
    }

    private Marker addEndpointMarker(GeoPoint point, String title, int color) {
        Marker marker = new Marker(mapView);
        marker.setPosition(point);
        marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
        marker.setTitle(title);
        marker.setTextLabelBackgroundColor(color);
        marker.setTextLabelForegroundColor(Color.WHITE);
        marker.setTextLabelFontSize(34);
        marker.setTextIcon(title);
        return marker;
    }

    private void fitRouteOnMap() {
        if (originalPoints.isEmpty() || mapView == null) {
            return;
        }
        if (originalPoints.size() == 1) {
            mapView.getController().animateTo(originalPoints.get(0));
            return;
        }
        BoundingBox box = buildBoundingBoxWithPadding(originalPoints);
        mapView.zoomToBoundingBox(box, true, 100);
    }

    private void updateUi() {
        textPointCount.setText(String.format(Locale.US, "%d points", originalPoints.size()));
        buttonDrawRoute.setText(drawingMode ? "Finish Draw Mode" : "Draw Route");
        buttonFinish.setEnabled(!originalPoints.isEmpty());
        buttonUndo.setEnabled(!originalPoints.isEmpty());
        buttonClear.setEnabled(!originalPoints.isEmpty());
        buttonSimulate.setEnabled(loadedRoute != null && loadedRoute.getId() != null);
        buttonRebuildOsm.setEnabled(loadedRoute != null && loadedRoute.getId() != null);
        if (textRouteInfo != null) {
            textRouteInfo.setText(routeInfoText());
        }
    }

    private String routeInfoText() {
        GeoPoint start = !originalPoints.isEmpty() ? originalPoints.get(0) : null;
        GeoPoint destination = originalPoints.size() > 1 ? originalPoints.get(originalPoints.size() - 1) : null;
        return String.format(Locale.US,
                "Start: %s\nDestination: %s\nDistance: %.0f m\nOutbound: START → DESTINATION\nReturn: DESTINATION → START",
                start != null ? formatPoint(start) : "missing",
                destination != null ? formatPoint(destination) : "missing",
                DeveloperRouteStorage.routeDistanceMeters(originalPoints));
    }

    private String formatPoint(GeoPoint point) {
        return String.format(Locale.US, "%.5f, %.5f", point.getLatitude(), point.getLongitude());
    }

    private void saveRoute() {
        if (originalPoints.size() < 2 || originalPoints.get(0) == null || originalPoints.get(originalPoints.size() - 1) == null) {
            Toast.makeText(this, "Add a valid START and DESTINATION first", Toast.LENGTH_LONG).show();
            return;
        }

        String name = editRouteName.getText() != null ? editRouteName.getText().toString().trim() : "";
        if (name.isEmpty()) {
            name = "Developer Route";
        }

        DeveloperRoute route = loadedRoute != null ? loadedRoute : new DeveloperRoute();
        route.setName(name);
        route.setSource(importedFromGpx ? DeveloperRoute.Source.GPX : DeveloperRoute.Source.DRAWN);
        route.setOriginalPoints(DeveloperRouteStorage.padAndCopy(originalPoints));
        route.syncEndpointsFromOriginalPoints();
        if (simulationPoints.isEmpty()) {
            rebuildSimulationPoints();
        }
        route.setSimulationPoints(DeveloperRouteStorage.padAndCopy(simulationPoints));
        route.setBoundingBox(padBoundingBox(DeveloperRouteStorage.buildBoundingBox(originalPoints)));

        boolean refreshOsm = geometryDirty || route.getOsmRawJson() == null || route.getOsmRawJson().isEmpty();
        if (refreshOsm) {
            route.setDecisionPoints(new ArrayList<>());
            route.setOsmRawJson(null);
            route.setOsmCacheStatus("Downloading OSM");
        }

        routeStorage.saveRoute(route);
        loadedRoute = route;
        geometryDirty = false;
        updateUi();
        textStatus.setText("Route saved");
        Toast.makeText(this, "Route saved", Toast.LENGTH_SHORT).show();

        if (refreshOsm) {
            rebuildOsmForRoute(route);
        }
    }

    private void rebuildOsmForCurrentRoute() {
        if (loadedRoute == null || loadedRoute.getId() == null) {
            Toast.makeText(this, "Save the route first", Toast.LENGTH_SHORT).show();
            return;
        }
        rebuildOsmForRoute(loadedRoute);
    }

    private void rebuildOsmForRoute(DeveloperRoute route) {
        if (route == null || route.getSimulationPoints() == null || route.getSimulationPoints().size() < 2) {
            return;
        }

        textStatus.setText("Downloading OSM");
        osmCacheManager.refreshAsync(route.getId(), route.getSimulationPoints(), null, status -> runOnUiThread(() -> {
            if (status != null) {
                textStatus.setText(status);
            }
        }), snapshot -> runOnUiThread(() -> {
            if (routeStorage.getRoute(route.getId()) == null) {
                textStatus.setText("OSM finished, but route was deleted");
                return;
            }
            if (snapshot == null) {
                route.setOsmCacheStatus("OSM unavailable, route still saved");
            } else {
                route.setOsmCacheStatus("Ready for simulation");
                route.setOsmRawJson(snapshot.rawJson);
                route.setDecisionPoints(snapshot.decisionPoints);
                route.setOsmCacheBounds(snapshot.bounds);
                route.setOsmFetchTimestamp(snapshot.fetchTimestamp);
                route.setOsmCacheExpansionLevel(snapshot.expansionLevel);
            }
            routeStorage.saveRoute(route);
            if (loadedRoute != null && route.getId().equals(loadedRoute.getId())) {
                loadedRoute = route;
            }
            textStatus.setText(route.getOsmCacheStatus());
        }));
    }

    private void simulateCurrentRoute() {
        if (loadedRoute == null || loadedRoute.getId() == null) {
            Toast.makeText(this, "Save the route first", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!loadedRoute.hasValidEndpoints()) {
            Toast.makeText(this, "Saved route is missing START or DESTINATION", Toast.LENGTH_LONG).show();
            return;
        }
        Intent intent = new Intent(this, MainNavigationActivity.class);
        intent.putExtra("simulation_mode", true);
        intent.putExtra("simulation_route_id", loadedRoute.getId());
        startActivity(intent);
    }

    private void importGpx(Uri uri) {
        try (InputStream inputStream = getContentResolver().openInputStream(uri)) {
            if (inputStream == null) {
                Toast.makeText(this, "Could not open GPX file", Toast.LENGTH_LONG).show();
                return;
            }
            List<GeoPoint> imported = DeveloperRouteGpxParser.parseLongestRoute(inputStream);
            if (imported.size() < 2) {
                Toast.makeText(this, "No valid GPX route points found", Toast.LENGTH_LONG).show();
                return;
            }
            originalPoints.clear();
            originalPoints.addAll(imported);
            simulationPoints.clear();
            rebuildSimulationPoints();
            drawingMode = false;
            importedFromGpx = true;
            markGeometryDirty();
            renderRoute();
            fitRouteOnMap();
            updateUi();
            textStatus.setText("Imported GPX route");
        } catch (Exception e) {
            Toast.makeText(this, "GPX import failed", Toast.LENGTH_LONG).show();
        }
    }

    private RouteBoundingBox padBoundingBox(RouteBoundingBox box) {
        if (box == null) {
            return null;
        }
        double midLat = (box.getNorth() + box.getSouth()) / 2.0;
        double latPad = metersToLatitudeDegrees(100.0);
        double lonPad = metersToLongitudeDegrees(100.0, midLat);
        return new RouteBoundingBox(
                box.getNorth() + latPad,
                box.getEast() + lonPad,
                box.getSouth() - latPad,
                box.getWest() - lonPad
        );
    }

    private BoundingBox buildBoundingBoxWithPadding(List<GeoPoint> points) {
        RouteBoundingBox box = DeveloperRouteStorage.buildBoundingBox(points);
        if (box == null) {
            return new BoundingBox(0, 0, 0, 0);
        }
        RouteBoundingBox padded = padBoundingBox(box);
        return new BoundingBox(padded.getNorth(), padded.getEast(), padded.getSouth(), padded.getWest());
    }

    private double metersToLatitudeDegrees(double meters) {
        return meters / 111_111.0;
    }

    private double metersToLongitudeDegrees(double meters, double latitude) {
        double denominator = 111_111.0 * Math.max(0.2, Math.cos(Math.toRadians(latitude)));
        return meters / denominator;
    }

    private float loadSavedZoom() {
        return getSharedPreferences(PREFS_NAME, MODE_PRIVATE).getFloat(PREF_ZOOM, 18.0f);
    }

    @Override
    protected void onResume() {
        super.onResume();
        mapView.onResume();
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveMapPosition();
        mapView.onPause();
    }

    private void saveMapPosition() {
        if (mapView == null) {
            return;
        }
        IGeoPoint center = mapView.getMapCenter();
        getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
                .edit()
                .putFloat(PREF_CENTER_LAT, (float) center.getLatitude())
                .putFloat(PREF_CENTER_LON, (float) center.getLongitude())
                .putFloat(PREF_ZOOM, (float) mapView.getZoomLevelDouble())
                .apply();
    }
}
