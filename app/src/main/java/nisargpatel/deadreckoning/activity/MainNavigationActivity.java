package nisargpatel.deadreckoning.activity;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Paint;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.floatingactionbutton.FloatingActionButton;

import org.osmdroid.api.IMapController;
import org.osmdroid.tileprovider.tilesource.TileSourceFactory;
import org.osmdroid.util.BoundingBox;
import org.osmdroid.util.GeoPoint;
import org.osmdroid.views.MapView;
import org.osmdroid.views.overlay.Overlay;
import org.osmdroid.views.overlay.Marker;
import org.osmdroid.views.overlay.Polyline;
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider;
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import nisargpatel.deadreckoning.R;
import nisargpatel.deadreckoning.ReturnGuidancePhrases;
import nisargpatel.deadreckoning.ReturnGuidancePhrases.Direction;
import nisargpatel.deadreckoning.model.Branch;
import nisargpatel.deadreckoning.model.DecisionPoint;
import nisargpatel.deadreckoning.model.RouteStatus;
import nisargpatel.deadreckoning.model.Trip;
import nisargpatel.deadreckoning.navigation.GuidanceResult;
import nisargpatel.deadreckoning.navigation.LocationProvider;
import nisargpatel.deadreckoning.navigation.NavigationEngine;
import nisargpatel.deadreckoning.navigation.NavigationLocation;
import nisargpatel.deadreckoning.navigation.NavigationState;
import nisargpatel.deadreckoning.navigation.RealGpsLocationProvider;
import nisargpatel.deadreckoning.navigation.SimulationLocationProvider;
import nisargpatel.deadreckoning.sensor.DeadReckoningEngine;
import nisargpatel.deadreckoning.sensor.PreciseHeadingEstimator;
import nisargpatel.deadreckoning.storage.DeveloperRouteStorage;
import nisargpatel.deadreckoning.storage.OsmCacheManager;
import nisargpatel.deadreckoning.storage.OsmCacheManager.OsmSnapshot;
import nisargpatel.deadreckoning.storage.OsmJunctionDetector;
import nisargpatel.deadreckoning.storage.SimulationRouteLoader;
import nisargpatel.deadreckoning.storage.TripStorage;
import nisargpatel.deadreckoning.util.GeoPathUtils;
import nisargpatel.deadreckoning.trail.TrailSpeakBus;

public class MainNavigationActivity extends AppCompatActivity implements SensorEventListener {

    private static final int LOCATION_PERMISSION_REQUEST = 1001;

    private MapView mapView;
    private MyLocationNewOverlay locationOverlay;
    private Polyline pathOverlay;
    private Marker simulationMarker;
    
    private FusedLocationProviderClient fusedLocationClient;
    private LocationCallback locationCallback;

    private SensorManager sensorManager;
    private Sensor sensorGravity;
    private Sensor sensorMagnetic;
    private Sensor sensorGyroscope;
    private Sensor sensorLinearAcceleration;

    private NavigationEngine navigationEngine;
    private NavigationState navigationState;
    private LocationProvider locationProvider;
    private RealGpsLocationProvider realGpsLocationProvider;
    private SimulationLocationProvider simulationLocationProvider;
    private OsmCacheManager osmCacheManager;

    private DeadReckoningEngine deadReckoningEngine;
    private PreciseHeadingEstimator headingEstimator;

    private TextView textSteps;
    private TextView textDistance;
    private TextView textHeading;
    private TextView textGPSAccuracy;
    private TextView textCalibrationStatus;
    private TextView textCoordinates;
    private TextView textRouteGuide;
    private TextView textResearchBanner;
    private Button buttonStartStop;
    private Button buttonPause;
    private Button buttonReset;
    private Button buttonReturn;
    private FloatingActionButton buttonCenterMap;
    private ImageView imageDirectionArrow;
    private MaterialCardView cardDirection;

    private List<GeoPoint> pathPoints = new ArrayList<>();
    private List<GeoPoint> activeReturnRoute = new ArrayList<>();
    private List<DecisionPoint> activeDecisionPoints = new ArrayList<>();
    private final List<Overlay> decisionOverlays = new ArrayList<>();
    private GeoPoint currentPosition = null;
    private GeoPoint startPosition = null;
    private GeoPoint lastGPSPoint = null;
    private boolean isTracking = false;
    private boolean isPaused = false;
    private boolean isReturnMode = false;
    private boolean useGPSForTrace = false;
    private int returnRouteIndex = -1;
    private boolean isViewMode = false;
    private boolean autoReturnMode = false;
    private boolean isSimulationMode = false;
    private boolean simulationPlaying = false;
    private String simulationRouteAssetName = "straight_route.json";
    private String simulationRouteId = null;
    private Trip viewingTrip = null;
    private Trip latestSavedTrip = null;
    private TripStorage tripStorage;

    private Direction lastGuidanceDirection = null;
    private String lastGuidancePhrase = null;
    private String lastSpokenGuidance = null;
    private int initialReturnRouteIndex = -1;
    private boolean hasAnnouncedArrival = false;
    private boolean hasSpokenInitialFacing = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main_navigation);

        tripStorage = new TripStorage(this);
        osmCacheManager = new OsmCacheManager(this);
        TrailSpeakBus.init(this);
        
        isViewMode = getIntent().getBooleanExtra("view_mode", false);
        autoReturnMode = getIntent().getBooleanExtra("auto_return_mode", false);
        isSimulationMode = getIntent().getBooleanExtra("simulation_mode", false);
        String routeName = getIntent().getStringExtra("simulation_route_name");
        if (routeName != null && !routeName.isEmpty()) {
            simulationRouteAssetName = routeName;
        }
        String routeId = getIntent().getStringExtra("simulation_route_id");
        if (routeId != null && !routeId.isEmpty()) {
            simulationRouteId = routeId;
        }
        
        initializeViews();
        initializeSensors();
        initializeMap();
        initializeEngine();
        initializeNavigation();
        
        if (isSimulationMode) {
            loadSimulationRoute();
        } else if (isViewMode) {
            if (loadTripForView()) {
                configureViewModeUi();
                if (autoReturnMode) {
                    startReturnNavigationFromTrip(viewingTrip);
                }
            }
        } else {
            checkPermissions();
        }

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (isReturnMode) {
                    stopReturnNavigation();
                } else if (isSimulationMode && simulationPlaying) {
                    stopSimulation();
                } else if (isTracking) {
                    Toast.makeText(MainNavigationActivity.this,
                            R.string.stop_tracking_before_back, Toast.LENGTH_SHORT).show();
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });
    }
    
    private boolean loadTripForView() {
        try {
            String tripId = getIntent().getStringExtra("trip_id");
            viewingTrip = tripId != null ? tripStorage.getTrip(tripId) : null;
            if (viewingTrip == null) {
                viewingTrip = tripStorage.getLatestTrip();
            }

            if (viewingTrip == null) {
                Toast.makeText(this, R.string.trip_not_found, Toast.LENGTH_LONG).show();
                finish();
                return false;
            }

            List<GeoPoint> route = viewingTrip.getRoutePoints();
            if (route.size() < 2) {
                Toast.makeText(this, R.string.no_saved_route, Toast.LENGTH_LONG).show();
                finish();
                return false;
            }

            pathPoints.clear();
            pathPoints.addAll(route);

            startPosition = pathPoints.get(0);
            currentPosition = pathPoints.get(pathPoints.size() - 1);

            updatePathOnMap();
            mapView.post(() -> {
                updatePathOnMap();
                fitRouteOnMap(pathPoints);
            });

            if (textSteps != null) {
                textSteps.setText(String.format(Locale.getDefault(), "Steps: %d", viewingTrip.getTotalSteps()));
            }
            if (textDistance != null) {
                textDistance.setText(String.format(Locale.getDefault(), "Distance: %.2f m", viewingTrip.getTotalDistance()));
            }
            if (textCalibrationStatus != null) {
                textCalibrationStatus.setText(String.format(Locale.getDefault(), "Viewing: %s",
                        viewingTrip.getName() != null ? viewingTrip.getName() : "Trip"));
            }
            if (textRouteGuide != null && !autoReturnMode) {
                textRouteGuide.setText(getString(R.string.viewing_trip_on_map));
            }
            return true;
        } catch (Exception e) {
            e.printStackTrace();
            Toast.makeText(this, getString(R.string.error, e.getMessage()), Toast.LENGTH_LONG).show();
            finish();
            return false;
        }
    }

    private void configureViewModeUi() {
        if (buttonReset != null) {
            buttonReset.setVisibility(View.GONE);
        }

        if (!autoReturnMode) {
            if (buttonStartStop != null) {
                buttonStartStop.setVisibility(View.GONE);
            }
            if (buttonPause != null) {
                buttonPause.setVisibility(View.GONE);
            }
            if (buttonReturn != null) {
                buttonReturn.setVisibility(View.VISIBLE);
                buttonReturn.setOnClickListener(v -> startReturnNavigation());
            }
        } else if (buttonReturn != null) {
            buttonReturn.setVisibility(View.GONE);
        }
    }

    private void initializeViews() {
        textSteps = findViewById(R.id.textSteps);
        textDistance = findViewById(R.id.textDistance);
        textHeading = findViewById(R.id.textHeading);
        textGPSAccuracy = findViewById(R.id.textGPSAccuracy);
        textCalibrationStatus = findViewById(R.id.textCalibrationStatus);
        textCoordinates = findViewById(R.id.textCoordinates);
        textRouteGuide = findViewById(R.id.textRouteGuide);
        textResearchBanner = findViewById(R.id.textResearchBanner);

        buttonStartStop = findViewById(R.id.buttonStartStop);
        buttonPause = findViewById(R.id.buttonPause);
        buttonReset = findViewById(R.id.buttonReset);
        buttonReturn = findViewById(R.id.buttonReturn);
        buttonCenterMap = findViewById(R.id.buttonCenterMap);
        imageDirectionArrow = findViewById(R.id.imageDirectionArrow);
        cardDirection = findViewById(R.id.cardDirection);

        buttonStartStop.setOnClickListener(v -> toggleTracking());
        buttonReset.setOnClickListener(v -> {
            if (isSimulationMode) {
                restartSimulation();
            } else {
                resetTracking();
            }
        });
        buttonReturn.setOnClickListener(v -> {
            if (isSimulationMode) {
                jumpToNextJunction();
            } else {
                startReturnNavigation();
            }
        });
        buttonCenterMap.setOnClickListener(v -> centerOnCurrentPosition());
        
        if (buttonPause != null) {
            buttonPause.setOnClickListener(v -> {
                if (isSimulationMode) {
                    cycleSimulationSpeed();
                } else {
                    togglePause();
                }
            });
        }

        if (isSimulationMode && textResearchBanner != null) {
            textResearchBanner.setText("SIMULATION MODE");
        }
    }
    
    private void togglePause() {
        if (!isTracking) return;
        
        isPaused = !isPaused;
        
        if (isPaused) {
            buttonPause.setText(R.string.resume);
            Toast.makeText(this, "Tracking paused", Toast.LENGTH_SHORT).show();
        } else {
            buttonPause.setText(R.string.pause);
            Toast.makeText(this, "Tracking resumed", Toast.LENGTH_SHORT).show();
        }
    }

    private void initializeSensors() {
        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);

        sensorGravity = sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY);
        sensorMagnetic = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD);
        sensorGyroscope = sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
        sensorLinearAcceleration = sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION);

        if (isSimulationMode) {
            return;
        }

        if (!isViewMode || isReturnMode) {
            registerSensors();
        }
    }

    private void registerSensors() {
        if (sensorGravity != null) {
            sensorManager.registerListener(this, sensorGravity, SensorManager.SENSOR_DELAY_FASTEST);
        }
        if (sensorMagnetic != null) {
            sensorManager.registerListener(this, sensorMagnetic, SensorManager.SENSOR_DELAY_FASTEST);
        }
        if (sensorGyroscope != null) {
            sensorManager.registerListener(this, sensorGyroscope, SensorManager.SENSOR_DELAY_FASTEST);
        }
        if (sensorLinearAcceleration != null) {
            sensorManager.registerListener(this, sensorLinearAcceleration, SensorManager.SENSOR_DELAY_FASTEST);
        }
    }

    private void initializeMap() {
        mapView = findViewById(R.id.mapView);
        mapView.setTileSource(TileSourceFactory.MAPNIK);
        mapView.setMultiTouchControls(true);

        IMapController mapController = mapView.getController();
        mapController.setZoom(18.0);
        
        pathOverlay = new Polyline();
        pathOverlay.getOutlinePaint().setColor(Color.BLUE);
        pathOverlay.getOutlinePaint().setStrokeWidth(10.0f);
        pathOverlay.getOutlinePaint().setStrokeCap(Paint.Cap.ROUND);
        mapView.getOverlays().add(pathOverlay);

        enableLocationOverlayIfNeeded();
    }

    private void enableLocationOverlayIfNeeded() {
        if (locationOverlay != null) {
            return;
        }
        if (isSimulationMode) {
            return;
        }
        if (isViewMode && !isReturnMode) {
            return;
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }

        locationOverlay = new MyLocationNewOverlay(new GpsMyLocationProvider(this), mapView);
        locationOverlay.enableMyLocation();
        mapView.getOverlays().add(locationOverlay);
    }

    private void updatePathOnMap() {
        if (isReturnMode && activeReturnRoute != null && !activeReturnRoute.isEmpty()) {
            pathOverlay.setPoints(activeReturnRoute);
        } else if (!pathPoints.isEmpty()) {
            pathOverlay.setPoints(pathPoints);
        }
        mapView.invalidate();
    }

    private void initializeEngine() {
        deadReckoningEngine = new DeadReckoningEngine();
        headingEstimator = new PreciseHeadingEstimator();
        navigationEngine = new NavigationEngine();
        navigationState = new NavigationState();
        realGpsLocationProvider = new RealGpsLocationProvider(this);
        simulationLocationProvider = new SimulationLocationProvider(this);
        osmCacheManager = osmCacheManager != null ? osmCacheManager : new OsmCacheManager(this);
    }

    private void initializeNavigation() {
        locationProvider = isSimulationMode ? simulationLocationProvider : realGpsLocationProvider;
    }

    private void checkPermissions() {
        if (isSimulationMode) {
            startLocationUpdates();
            return;
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, LOCATION_PERMISSION_REQUEST);
        } else {
            enableLocationOverlayIfNeeded();
            startLocationUpdates();
        }
    }

    private void startLocationUpdates() {
        if (locationProvider == null) {
            return;
        }
        if (isSimulationMode) {
            simulationPlaying = true;
        }
        locationProvider.start(this::handleNavigationLocation);
    }

    private void stopLocationUpdates() {
        if (locationProvider != null) {
            locationProvider.stop();
        }
    }

    private void handleNavigationLocation(NavigationLocation location) {
        if (isPaused) return;
        if (location == null) {
            return;
        }

        GeoPoint gpsPoint = location.toGeoPoint();
        currentPosition = gpsPoint;

        double accuracy = location.getAccuracyMeters();
        if (textGPSAccuracy != null) {
            textGPSAccuracy.setText(String.format(Locale.getDefault(), "%.1f m", accuracy));
        }
        if (textCoordinates != null) {
            textCoordinates.setText(String.format(Locale.getDefault(), "%.6f, %.6f",
                    location.getLatitude(), location.getLongitude()));
        }
        if (location.getHeadingDegrees() != null && textHeading != null) {
            textHeading.setText(String.format(Locale.getDefault(), "Heading: %.1f°", location.getHeadingDegrees()));
        }

        if (isSimulationMode) {
            updateSimulationMarker(gpsPoint);
            if (simulationLocationProvider != null && location.getHeadingDegrees() != null && imageDirectionArrow != null) {
                imageDirectionArrow.setRotation(location.getHeadingDegrees().floatValue());
            }
            applyGuidanceResult(navigationEngine.evaluate(
                    getActiveTravelRoute(),
                    location,
                    activeDecisionPoints,
                    navigationState
            ), location);
            return;
        }

        if (accuracy < 15) {
            useGPSForTrace = true;
        } else if (accuracy < 25) {
            useGPSForTrace = accuracy < 20;
        } else {
            useGPSForTrace = false;
        }

        if (isTracking) {
            deadReckoningEngine.calibrateWithGPS(toAndroidLocation(location));

            if (isReturnMode) {
                updateReturnGuidance(gpsPoint, location);
            } else if (useGPSForTrace && accuracy < 15) {
                if (lastGPSPoint == null) {
                    pathPoints.add(gpsPoint);
                } else {
                    double distance = GeoPathUtils.distanceBetween(lastGPSPoint, gpsPoint);
                    if (distance > 1.0) {
                        pathPoints.add(gpsPoint);
                    }
                }
                lastGPSPoint = gpsPoint;
                currentPosition = gpsPoint;
                updatePathOnMap();
            }

            if (!isReturnMode && startPosition == null && accuracy < 10) {
                startPosition = gpsPoint;
                mapView.getController().animateTo(startPosition);
            }
        }

        if (!isTracking && accuracy < 10) {
            currentPosition = gpsPoint;
        }
    }

    private void toggleTracking() {
        if (isSimulationMode) {
            toggleSimulationPlayback();
            return;
        }
        if (isTracking) {
            stopTracking();
        } else {
            startTracking();
        }
    }

    private void startTracking() {
        isTracking = true;
        isPaused = false;
        isReturnMode = false;
        activeReturnRoute.clear();
        deadReckoningEngine.start();
        pathPoints.clear();
        startPosition = null;
        lastGPSPoint = null;
        if (textRouteGuide != null) {
            textRouteGuide.setText("Route guide: recording route...");
        }
        
        buttonStartStop.setText(R.string.stop);
        if (buttonPause != null) {
            buttonPause.setVisibility(View.VISIBLE);
            buttonPause.setText(R.string.pause);
        }
        
        Toast.makeText(this, "Tracking started", Toast.LENGTH_SHORT).show();
    }

    private void toggleSimulationPlayback() {
        if (!isSimulationMode || simulationLocationProvider == null) {
            return;
        }
        if (simulationPlaying) {
            simulationLocationProvider.pause();
            simulationPlaying = false;
            if (buttonStartStop != null) {
                buttonStartStop.setText(R.string.start);
            }
            if (textRouteGuide != null) {
                textRouteGuide.setText("Simulation paused");
            }
        } else {
            simulationLocationProvider.play();
            simulationPlaying = true;
            if (buttonStartStop != null) {
                buttonStartStop.setText(R.string.pause);
            }
            if (textRouteGuide != null) {
                textRouteGuide.setText("Simulation running");
            }
        }
    }

    private void cycleSimulationSpeed() {
        if (!isSimulationMode || simulationLocationProvider == null) {
            return;
        }
        int speed = simulationLocationProvider.getSpeedMultiplier();
        int next = speed == 1 ? 5 : speed == 5 ? 20 : 1;
        simulationLocationProvider.setSpeedMultiplier(next);
        if (buttonPause != null) {
            buttonPause.setText(String.format(Locale.US, "%dx", next));
        }
        Toast.makeText(this, "Simulation speed " + next + "x", Toast.LENGTH_SHORT).show();
    }

    private void restartSimulation() {
        if (!isSimulationMode || simulationLocationProvider == null) {
            return;
        }
        resetNavigationState();
        simulationLocationProvider.restart();
        simulationPlaying = true;
        if (buttonStartStop != null) {
            buttonStartStop.setText(R.string.pause);
        }
        if (textRouteGuide != null) {
            textRouteGuide.setText("Simulation restarted");
        }
    }

    private void jumpToNextJunction() {
        if (!isSimulationMode || simulationLocationProvider == null) {
            return;
        }
        simulationLocationProvider.jumpToNextJunction();
    }

    private void stopTracking() {
        if (isSimulationMode) {
            stopSimulation();
            return;
        }
        if (isReturnMode) {
            stopReturnNavigation();
            return;
        }

        isTracking = false;
        deadReckoningEngine.stop();

        buttonStartStop.setText(R.string.start);
        if (buttonPause != null) {
            buttonPause.setVisibility(View.GONE);
        }

        saveTrip();
        Toast.makeText(this, "Tracking stopped", Toast.LENGTH_SHORT).show();
    }

    private void stopSimulation() {
        simulationPlaying = false;
        if (simulationLocationProvider != null) {
            simulationLocationProvider.pause();
        }
        stopLocationUpdates();
        if (buttonStartStop != null) {
            buttonStartStop.setText(R.string.start);
        }
        if (buttonPause != null) {
            buttonPause.setText("1x");
        }
    }

    private void loadSimulationRoute() {
        if (simulationRouteId != null && !simulationRouteId.isEmpty() && loadSavedSimulationRoute()) {
            return;
        }

        SimulationRouteLoader.SimulationRoute route = SimulationRouteLoader.load(this, simulationRouteAssetName);
        if (route == null || route.toGeoPoints().size() < 2) {
            Toast.makeText(this, "Simulation route missing", Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        pathPoints.clear();
        pathPoints.addAll(route.toGeoPoints());
        currentPosition = pathPoints.get(0);
        startPosition = pathPoints.get(0);
        updatePathOnMap();
        fitRouteOnMap(pathPoints);

        if (textCalibrationStatus != null) {
            textCalibrationStatus.setText(String.format(Locale.getDefault(), "Simulation: %s", route.getName() != null ? route.getName() : simulationRouteAssetName));
        }
        if (textRouteGuide != null) {
            textRouteGuide.setText("Simulation loading...");
        }
        if (buttonStartStop != null) {
            buttonStartStop.setText(R.string.pause);
        }
        if (buttonPause != null) {
            buttonPause.setVisibility(View.VISIBLE);
            buttonPause.setText("1x");
        }
        if (buttonReturn != null) {
            buttonReturn.setText("Next Junction");
        }
        if (buttonReset != null) {
            buttonReset.setText("Restart");
        }

        simulationLocationProvider.setRoute(pathPoints);
        simulationLocationProvider.setSpeedMultiplier(1);
        simulationLocationProvider.play();
        resetNavigationState();
        simulationPlaying = true;
        startLocationUpdates();
        fetchOsmForRoute(route.getName() != null ? route.getName() : simulationRouteAssetName, pathPoints, null);
    }

    private boolean loadSavedSimulationRoute() {
        DeveloperRouteStorage routeStorage = new DeveloperRouteStorage(this);
        nisargpatel.deadreckoning.model.DeveloperRoute route = routeStorage.getRoute(simulationRouteId);
        if (route == null) {
            Toast.makeText(this, "Saved simulation route missing", Toast.LENGTH_LONG).show();
            finish();
            return true;
        }

        List<GeoPoint> savedPoints = route.getSimulationPoints() != null && !route.getSimulationPoints().isEmpty()
                ? route.getSimulationPoints()
                : route.getOriginalPoints();
        if (savedPoints == null || savedPoints.size() < 2) {
            Toast.makeText(this, "Saved route has no points", Toast.LENGTH_LONG).show();
            finish();
            return true;
        }

        pathPoints.clear();
        pathPoints.addAll(savedPoints);
        currentPosition = pathPoints.get(0);
        startPosition = pathPoints.get(0);
        updatePathOnMap();
        fitRouteOnMap(pathPoints);

        if (textCalibrationStatus != null) {
            textCalibrationStatus.setText(String.format(Locale.getDefault(), "Simulation: %s",
                    route.getName() != null ? route.getName() : "Saved route"));
        }
        if (textRouteGuide != null) {
            textRouteGuide.setText("Simulation loading...");
        }
        if (buttonStartStop != null) {
            buttonStartStop.setText(R.string.pause);
        }
        if (buttonPause != null) {
            buttonPause.setVisibility(View.VISIBLE);
            buttonPause.setText("1x");
        }
        if (buttonReturn != null) {
            buttonReturn.setText("Next Junction");
        }
        if (buttonReset != null) {
            buttonReset.setText("Restart");
        }

        activeDecisionPoints = route.getDecisionPoints() != null ? new ArrayList<>(route.getDecisionPoints()) : new ArrayList<>();
        if (activeDecisionPoints.isEmpty() && route.getOsmRawJson() != null && !route.getOsmRawJson().isEmpty()) {
            activeDecisionPoints = new ArrayList<>(OsmJunctionDetector.detectDecisionPoints(pathPoints, route.getOsmRawJson()));
        }
        if (simulationLocationProvider != null) {
            simulationLocationProvider.setRoute(pathPoints);
            simulationLocationProvider.setDecisionPoints(activeDecisionPoints);
            simulationLocationProvider.setSpeedMultiplier(1);
            simulationLocationProvider.play();
        }
        resetNavigationState();
        simulationPlaying = true;
        startLocationUpdates();

        if (activeDecisionPoints.isEmpty() && (route.getOsmRawJson() == null || route.getOsmRawJson().isEmpty())) {
            fetchOsmForRoute(route.getId(), pathPoints, null);
        } else if (textCalibrationStatus != null) {
            textCalibrationStatus.setText(activeDecisionPoints.isEmpty() ? "Simulation: no junction cache" : "Simulation: junction cache ready");
        }
        return true;
    }

    private void stopReturnNavigation() {
        isReturnMode = false;
        isTracking = false;
        isPaused = false;
        returnRouteIndex = -1;
        activeReturnRoute.clear();
        resetGuidancePhrases();
        deadReckoningEngine.stop();
        stopLocationUpdates();

        if (buttonStartStop != null) {
            if (isViewMode) {
                buttonStartStop.setVisibility(View.GONE);
            } else {
                buttonStartStop.setText(R.string.start);
                buttonStartStop.setVisibility(View.VISIBLE);
            }
        }
        if (buttonReturn != null && isViewMode) {
            buttonReturn.setVisibility(View.VISIBLE);
            buttonReturn.setText(R.string.return_home);
        }
        if (textRouteGuide != null) {
            textRouteGuide.setText(R.string.return_stopped);
        }
        if (cardDirection != null) {
            cardDirection.setVisibility(View.GONE);
        }
        if (viewingTrip != null) {
            pathPoints.clear();
            pathPoints.addAll(viewingTrip.getRoutePoints());
            updatePathOnMap();
        }
        Toast.makeText(this, R.string.return_stopped, Toast.LENGTH_SHORT).show();
    }
    
    private void saveTrip() {
        Trip trip = buildSavedTrip();
        if (trip == null) {
            Toast.makeText(this, "No route recorded", Toast.LENGTH_SHORT).show();
            return;
        }

        tripStorage.saveTrip(trip);
        latestSavedTrip = trip;
        if (textRouteGuide != null) {
            textRouteGuide.setText("Route guide: route saved — tap Navigate Back to retrace the trail");
        }
        fetchOsmForRoute(trip.getId(), trip.getRoutePoints(), trip);
    }

    private Trip buildSavedTrip() {
        List<GeoPoint> recordedPath = new ArrayList<>();
        GeoPathUtils.appendUniquePoints(recordedPath, pathPoints);

        if (recordedPath.size() < 2) {
            return null;
        }

        Trip trip = new Trip("Trip " + System.currentTimeMillis());
        trip.setPathPoints(new ArrayList<>(recordedPath));
        trip.setTotalDistance(0);
        trip.setTotalSteps(deadReckoningEngine.getStepCount());
        trip.finish();
        return trip;
    }

    private void startReturnNavigation() {
        Trip routeTrip = viewingTrip;
        if (routeTrip == null) {
            routeTrip = latestSavedTrip != null ? latestSavedTrip : tripStorage.getLatestTrip();
        }
        startReturnNavigationFromTrip(routeTrip);
    }

    private void startReturnNavigationFromTrip(Trip routeTrip) {
        if (isReturnMode) {
            Toast.makeText(this, R.string.return_already_active, Toast.LENGTH_SHORT).show();
            return;
        }
        if (isTracking) {
            Toast.makeText(this, "Stop recording first, then start return mode", Toast.LENGTH_SHORT).show();
            return;
        }

        List<GeoPoint> route = routeTrip != null ? routeTrip.getRoutePoints() : new ArrayList<>();
        if (route.size() < 2) {
            Toast.makeText(this, R.string.no_saved_route, Toast.LENGTH_LONG).show();
            return;
        }

        viewingTrip = routeTrip;
        activeReturnRoute = new ArrayList<>(route);
        activeDecisionPoints = new ArrayList<>();
        resetGuidancePhrases();
        isReturnMode = true;
        isTracking = true;
        isPaused = false;
        returnRouteIndex = -1;
        initialReturnRouteIndex = -1;
        hasAnnouncedArrival = false;
        deadReckoningEngine.start();
        if (simulationLocationProvider != null) {
            simulationLocationProvider.pause();
        }

        if (buttonStartStop != null) {
            buttonStartStop.setVisibility(View.VISIBLE);
            buttonStartStop.setText("Stop Return");
        }
        if (buttonPause != null) {
            buttonPause.setVisibility(View.GONE);
        }
        if (buttonReturn != null) {
            buttonReturn.setVisibility(View.GONE);
            buttonReturn.setText("Return Active");
        }
        if (textRouteGuide != null) {
            textRouteGuide.setText("Route guide: route loaded — follow the arrow back");
        }

        updatePathOnMap();
        fitRouteOnMap(activeReturnRoute);
        enableLocationOverlayIfNeeded();
        loadDecisionPointsForRoute(routeTrip, getActiveTravelRoute(), routeTrip != null ? routeTrip.getId() : "return-route");
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED) {
            startLocationUpdates();
            registerSensors();
        } else {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, LOCATION_PERMISSION_REQUEST);
        }
        Toast.makeText(this, R.string.return_navigation_started, Toast.LENGTH_SHORT).show();
        speakGuidanceOnce(getString(R.string.nav_speech_started));
    }

    private void updateReturnGuidance(GeoPoint position, NavigationLocation location) {
        if (!isReturnMode || position == null || activeReturnRoute.size() < 2) {
            return;
        }

        NavigationLocation effectiveLocation = location != null ? location : new NavigationLocation(
                position.getLatitude(),
                position.getLongitude(),
                5f,
                null,
                System.currentTimeMillis(),
                false
        );
        GuidanceResult result = navigationEngine.evaluate(
                getActiveTravelRoute(),
                effectiveLocation,
                activeDecisionPoints,
                navigationState
        );
        applyGuidanceResult(result, effectiveLocation);

        RouteSnapResult snap = snapToRoute(position, activeReturnRoute);
        if (snap != null) {
            int snappedIndex = Math.max(0, Math.min(snap.segmentIndex, activeReturnRoute.size() - 1));
            boolean firstGpsFix = initialReturnRouteIndex < 0;
            if (firstGpsFix) {
                initialReturnRouteIndex = snappedIndex;
                returnRouteIndex = snappedIndex;
            } else if (snappedIndex < returnRouteIndex) {
                returnRouteIndex = snappedIndex;
            }
        }
    }

    private void loadDecisionPointsForRoute(Trip trip, List<GeoPoint> route, String cacheKey) {
        if (route == null || route.size() < 2) {
            return;
        }

        if (trip != null && trip.getOsmRawJson() != null && !trip.getOsmRawJson().isEmpty()) {
            activeDecisionPoints = new ArrayList<>(OsmJunctionDetector.detectDecisionPoints(route, trip.getOsmRawJson()));
            if (simulationLocationProvider != null) {
                simulationLocationProvider.setDecisionPoints(activeDecisionPoints);
            }
            renderDecisionPointsOnMap();
            return;
        }

        if (trip != null && trip.getOsmCacheVersion() == OsmCacheManager.CACHE_VERSION
                && trip.getDecisionPoints() != null) {
            activeDecisionPoints = isReturnMode
                    ? reverseDecisionPoints(trip.getDecisionPoints(), route)
                    : new ArrayList<>(trip.getDecisionPoints());
            if (simulationLocationProvider != null) {
                simulationLocationProvider.setDecisionPoints(activeDecisionPoints);
            }
            renderDecisionPointsOnMap();
            return;
        }

        fetchOsmForRoute(cacheKey, route, trip);
    }

    private void fetchOsmForRoute(String cacheKey, List<GeoPoint> route, Trip trip) {
        if (osmCacheManager == null || route == null || route.size() < 2) {
            return;
        }

        osmCacheManager.refreshAsync(cacheKey, route, trip, status -> {
            if (textCalibrationStatus != null && status != null) {
                runOnUiThread(() -> textCalibrationStatus.setText(status));
            }
        }, snapshot -> {
            if (snapshot == null) {
                return;
            }
            runOnUiThread(() -> {
                activeDecisionPoints = snapshot.decisionPoints != null ? new ArrayList<>(snapshot.decisionPoints) : new ArrayList<>();
                if (simulationLocationProvider != null) {
                    simulationLocationProvider.setDecisionPoints(activeDecisionPoints);
                }
                if (trip != null) {
                    trip.setOsmCacheVersion(snapshot.cacheVersion);
                    trip.setOsmRawJson(snapshot.rawJson);
                    trip.setDecisionPoints(activeDecisionPoints);
                    tripStorage.saveTrip(trip);
                }
                renderDecisionPointsOnMap();
                if (textCalibrationStatus != null && isSimulationMode) {
                    textCalibrationStatus.setText(activeDecisionPoints.isEmpty() ? "Simulation: no junction cache" : "Simulation: junction cache ready");
                }
            });
        });
    }

    private void applyGuidanceResult(GuidanceResult result, NavigationLocation location) {
        if (result == null) {
            return;
        }

        navigationState.setRouteIndex(result.getRouteIndex());
        navigationState.setLastInstruction(result.getInstruction());
        navigationState.setNextDecisionPointIndex(result.getNextDecisionPoint() != null ? result.getNextDecisionPoint().getRouteSegmentIndex() : -1);
        navigationState.setLastDecisionPointId(result.getNextDecisionPoint() != null ? result.getNextDecisionPoint().getId() : null);
        navigationState.setArrived(result.getRouteStatus() == RouteStatus.ARRIVED);

        if (result.getRouteStatus() == RouteStatus.ARRIVED) {
            if (isSimulationMode) {
                simulationPlaying = false;
                if (simulationLocationProvider != null) {
                    simulationLocationProvider.pause();
                }
            } else {
                announceReturnArrival(getString(R.string.nav_speech_arrived));
            }
        }

        if (location != null && location.getHeadingDegrees() != null && imageDirectionArrow != null
                && result.getTurnDeltaDegrees() == null) {
            imageDirectionArrow.setRotation(location.getHeadingDegrees().floatValue());
        } else if (imageDirectionArrow != null && result.getTurnDeltaDegrees() != null) {
            imageDirectionArrow.setRotation(result.getTurnDeltaDegrees().floatValue());
        }

        if (textRouteGuide != null) {
            String guide = result.getInstruction();
            if (guide == null) {
                guide = result.getRouteStatus() == RouteStatus.ON_ROUTE ? "On route" : result.getRouteStatus().name();
            }
            if (result.getDistanceToNextDecisionPointMeters() != null) {
                guide = String.format(Locale.getDefault(), "%s  ·  %.0f m", guide, result.getDistanceToNextDecisionPointMeters());
            }
            textRouteGuide.setText(guide);
        }
        if (textCalibrationStatus != null) {
            if (isSimulationMode && result.getDebugSummary() != null) {
                textCalibrationStatus.setText(result.getDebugSummary());
            } else if (result.getRouteStatus() == RouteStatus.OFF_ROUTE) {
                textCalibrationStatus.setText(String.format(Locale.getDefault(), "%.0f m off route", result.getDistanceToRouteMeters()));
            } else if (result.getRouteStatus() == RouteStatus.ARRIVED) {
                textCalibrationStatus.setText(R.string.return_complete);
            } else if (result.getNextDecisionPoint() != null && result.getDistanceToNextDecisionPointMeters() != null) {
                textCalibrationStatus.setText(String.format(Locale.getDefault(), "Junction in %.0f m", result.getDistanceToNextDecisionPointMeters()));
            }
        }

        if (result.shouldSpeak() && result.getInstruction() != null && result.getRouteStatus() != RouteStatus.ARRIVED) {
            speakGuidanceOnce(result.getInstruction());
        }

        renderNextJunctionHighlight(result.getNextDecisionPoint());
    }

    private void renderNextJunctionHighlight(DecisionPoint decisionPoint) {
        if (decisionPoint == null || mapView == null) {
            return;
        }
        renderDecisionPointsOnMap();
        Marker marker = new Marker(mapView);
        marker.setPosition(new GeoPoint(decisionPoint.getLatitude(), decisionPoint.getLongitude()));
        marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
        marker.setTitle(decisionPoint.getJunctionType().name());
        marker.setSnippet(decisionPoint.isUncertain() ? "uncertain" : "decision point");
        mapView.getOverlays().add(marker);
        decisionOverlays.add(marker);
        mapView.invalidate();
    }

    private void renderDecisionPointsOnMap() {
        if (mapView == null) {
            return;
        }
        mapView.getOverlays().removeAll(decisionOverlays);
        decisionOverlays.clear();

        for (DecisionPoint decisionPoint : activeDecisionPoints) {
            Marker marker = new Marker(mapView);
            marker.setPosition(new GeoPoint(decisionPoint.getLatitude(), decisionPoint.getLongitude()));
            marker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM);
            marker.setTitle(decisionPoint.getJunctionType().name());
            marker.setSnippet(decisionPoint.isUncertain() ? "uncertain" : "saved route junction");
            mapView.getOverlays().add(marker);
            decisionOverlays.add(marker);

            for (Branch branch : decisionPoint.getBranches()) {
                GeoPoint start = new GeoPoint(decisionPoint.getLatitude(), decisionPoint.getLongitude());
                GeoPoint end = projectFromBearing(start, branch.getBearing(), 14.0);
                Polyline branchLine = new Polyline();
                branchLine.setPoints(List.of(start, end));
                branchLine.getOutlinePaint().setColor(branch.isSavedRouteBranch() ? Color.GREEN : Color.MAGENTA);
                branchLine.getOutlinePaint().setStrokeWidth(6.0f);
                mapView.getOverlays().add(branchLine);
                decisionOverlays.add(branchLine);
            }
        }
        mapView.invalidate();
    }

    private void updateSimulationMarker(GeoPoint point) {
        if (mapView == null || point == null) {
            return;
        }
        if (simulationMarker == null) {
            simulationMarker = new Marker(mapView);
            simulationMarker.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER);
            simulationMarker.setTitle("Simulated GPS");
            mapView.getOverlays().add(simulationMarker);
        }
        simulationMarker.setPosition(point);
        mapView.invalidate();
    }

    private List<GeoPoint> getActiveTravelRoute() {
        if (isReturnMode && activeReturnRoute.size() > 1) {
            List<GeoPoint> reversed = new ArrayList<>(activeReturnRoute);
            Collections.reverse(reversed);
            return reversed;
        }
        return new ArrayList<>(pathPoints);
    }

    private List<DecisionPoint> reverseDecisionPoints(List<DecisionPoint> source, List<GeoPoint> travelRoute) {
        if (source == null || source.isEmpty()) {
            return new ArrayList<>();
        }

        List<DecisionPoint> reversed = new ArrayList<>();
        double totalDistance = 0;
        if (travelRoute != null) {
            for (int i = 1; i < travelRoute.size(); i++) {
                totalDistance += travelRoute.get(i - 1).distanceToAsDouble(travelRoute.get(i));
            }
        }

        int reversedIndex = Math.max(0, (travelRoute != null ? travelRoute.size() - 2 : source.size() - 1));
        for (DecisionPoint original : source) {
            if (original == null) {
                continue;
            }
            DecisionPoint copy = new DecisionPoint();
            copy.setId(original.getId());
            copy.setOsmNodeId(original.getOsmNodeId());
            copy.setLatitude(original.getLatitude());
            copy.setLongitude(original.getLongitude());
            copy.setRouteFraction(original.getRouteFraction());
            copy.setRouteSegmentIndex(reversedIndex);
            copy.setDistanceAlongRouteMeters(Math.max(0, totalDistance - original.getDistanceAlongRouteMeters()));
            copy.setDistanceToRouteMeters(original.getDistanceToRouteMeters());
            copy.setPassId(original.getPassId());
            copy.setJunctionType(original.getJunctionType());
            copy.setUncertain(original.isUncertain());
            copy.setBranches(original.getBranches() != null ? new ArrayList<>(original.getBranches()) : new ArrayList<>());
            reversed.add(copy);
            reversedIndex = Math.max(0, reversedIndex - 1);
        }

        reversed.sort((a, b) -> Double.compare(a.getDistanceAlongRouteMeters(), b.getDistanceAlongRouteMeters()));
        return reversed;
    }

    private Location toAndroidLocation(NavigationLocation location) {
        Location androidLocation = new Location(location.isSimulated() ? "simulation" : "gps");
        androidLocation.setLatitude(location.getLatitude());
        androidLocation.setLongitude(location.getLongitude());
        androidLocation.setAccuracy(location.getAccuracyMeters());
        androidLocation.setTime(location.getTimestampMillis());
        if (location.getHeadingDegrees() != null) {
            androidLocation.setBearing(location.getHeadingDegrees().floatValue());
        }
        return androidLocation;
    }

    private GeoPoint projectFromBearing(GeoPoint start, double bearingDegrees, double meters) {
        double earthRadius = 6371000.0;
        double angularDistance = meters / earthRadius;
        double bearingRad = Math.toRadians(bearingDegrees);
        double lat1 = Math.toRadians(start.getLatitude());
        double lon1 = Math.toRadians(start.getLongitude());

        double lat2 = Math.asin(Math.sin(lat1) * Math.cos(angularDistance)
                + Math.cos(lat1) * Math.sin(angularDistance) * Math.cos(bearingRad));
        double lon2 = lon1 + Math.atan2(
                Math.sin(bearingRad) * Math.sin(angularDistance) * Math.cos(lat1),
                Math.cos(angularDistance) - Math.sin(lat1) * Math.sin(lat2));
        return new GeoPoint(Math.toDegrees(lat2), Math.toDegrees(lon2));
    }

    private void resetGuidancePhrases() {
        navigationState = new NavigationState();
        lastGuidanceDirection = null;
        lastGuidancePhrase = null;
        lastSpokenGuidance = null;
        initialReturnRouteIndex = -1;
        hasAnnouncedArrival = false;
        hasSpokenInitialFacing = false;
    }

    private void resetNavigationState() {
        navigationState = new NavigationState();
    }

    private void announceReturnArrival(String message) {
        if (hasAnnouncedArrival) {
            return;
        }
        hasAnnouncedArrival = true;
        returnRouteIndex = 0;
        textRouteGuide.setText(R.string.return_complete);
        textCalibrationStatus.setText(getString(R.string.return_complete));
        if (cardDirection != null) {
            cardDirection.setVisibility(View.VISIBLE);
        }
        if (imageDirectionArrow != null) {
            imageDirectionArrow.setRotation(0f);
        }
        speakGuidanceOnce(message);
    }

    private void speakGuidanceOnce(String text) {
        if (text == null || text.equals(lastSpokenGuidance)) {
            return;
        }
        lastSpokenGuidance = text;
        TrailSpeakBus.speak(text);
    }

    /** Keeps the same phrase until the direction type changes, so text does not flicker every GPS tick. */
    private String phraseForDirection(Direction direction) {
        if (direction != lastGuidanceDirection) {
            lastGuidanceDirection = direction;
            lastGuidancePhrase = ReturnGuidancePhrases.pick(direction);
        }
        return lastGuidancePhrase;
    }

    private double remainingDistanceToStart(int routeIndex) {
        if (activeReturnRoute.size() < 2) {
            return 0;
        }

        int idx = Math.min(Math.max(routeIndex, 0), activeReturnRoute.size() - 1);
        double distance = 0;
        for (int i = idx; i > 0; i--) {
            distance += activeReturnRoute.get(i).distanceToAsDouble(activeReturnRoute.get(i - 1));
        }
        return distance;
    }

    private RouteSnapResult snapToRoute(GeoPoint point, List<GeoPoint> route) {
        if (route == null || route.isEmpty()) {
            return null;
        }
        if (route.size() == 1) {
            return new RouteSnapResult(0, route.get(0), point.distanceToAsDouble(route.get(0)));
        }

        RouteSnapResult best = null;
        for (int i = 0; i < route.size() - 1; i++) {
            GeoPoint a = route.get(i);
            GeoPoint b = route.get(i + 1);
            GeoPoint snapped = projectPointToSegment(point, a, b);
            double dist = point.distanceToAsDouble(snapped);
            if (best == null || dist < best.distanceMeters) {
                best = new RouteSnapResult(i + 1, snapped, dist);
            }
        }
        return best;
    }

    private GeoPoint projectPointToSegment(GeoPoint p, GeoPoint a, GeoPoint b) {
        double earthRadius = 6371000.0;
        double refLat = Math.toRadians(p.getLatitude());
        double cosLat = Math.cos(refLat);

        double ax = Math.toRadians(a.getLongitude()) * earthRadius * cosLat;
        double ay = Math.toRadians(a.getLatitude()) * earthRadius;
        double bx = Math.toRadians(b.getLongitude()) * earthRadius * cosLat;
        double by = Math.toRadians(b.getLatitude()) * earthRadius;
        double px = Math.toRadians(p.getLongitude()) * earthRadius * cosLat;
        double py = Math.toRadians(p.getLatitude()) * earthRadius;

        double abx = bx - ax;
        double aby = by - ay;
        double apx = px - ax;
        double apy = py - ay;
        double abLenSq = abx * abx + aby * aby;
        double t = abLenSq == 0 ? 0 : (apx * abx + apy * aby) / abLenSq;
        t = Math.max(0, Math.min(1, t));

        double sx = ax + t * abx;
        double sy = ay + t * aby;
        double lat = Math.toDegrees(sy / earthRadius);
        double lon = Math.toDegrees(sx / (earthRadius * cosLat));
        return new GeoPoint(lat, lon);
    }

    private double bearingBetween(GeoPoint from, GeoPoint to) {
        double lat1 = Math.toRadians(from.getLatitude());
        double lat2 = Math.toRadians(to.getLatitude());
        double dLon = Math.toRadians(to.getLongitude() - from.getLongitude());
        double y = Math.sin(dLon) * Math.cos(lat2);
        double x = Math.cos(lat1) * Math.sin(lat2) - Math.sin(lat1) * Math.cos(lat2) * Math.cos(dLon);
        return (Math.toDegrees(Math.atan2(y, x)) + 360.0) % 360.0;
    }

    private double normalizeBearingDelta(double delta) {
        delta = (delta + 540.0) % 360.0 - 180.0;
        return delta;
    }

    private static class RouteSnapResult {
        final int segmentIndex;
        final GeoPoint snappedPoint;
        final double distanceMeters;

        RouteSnapResult(int segmentIndex, GeoPoint snappedPoint, double distanceMeters) {
            this.segmentIndex = segmentIndex;
            this.snappedPoint = snappedPoint;
            this.distanceMeters = distanceMeters;
        }
    }

    private void resetTracking() {
        if (isSimulationMode) {
            restartSimulation();
            return;
        }
        deadReckoningEngine.reset();
        pathPoints.clear();
        activeReturnRoute.clear();
        isReturnMode = false;
        activeDecisionPoints.clear();
        updatePathOnMap();
        if (textRouteGuide != null) {
            textRouteGuide.setText("Route guide: --");
        }
        Toast.makeText(this, "Tracking reset", Toast.LENGTH_SHORT).show();
    }

    private void centerOnCurrentPosition() {
        if (currentPosition != null) {
            mapView.getController().animateTo(currentPosition);
        } else if (locationOverlay != null && locationOverlay.getMyLocation() != null) {
            mapView.getController().animateTo(locationOverlay.getMyLocation());
        }
    }

    private void fitRouteOnMap(List<GeoPoint> route) {
        if (mapView == null || route == null || route.isEmpty()) {
            return;
        }

        if (route.size() == 1) {
            GeoPoint point = route.get(0);
            mapView.post(() -> {
                mapView.getController().setZoom(18.0);
                mapView.getController().animateTo(point);
            });
            return;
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

        if (north < south || east < west) {
            return;
        }

        BoundingBox box = new BoundingBox(north, east, south, west);
        mapView.post(() -> {
            try {
                mapView.zoomToBoundingBox(box, true, 120);
            } catch (Exception e) {
                if (!route.isEmpty()) {
                    mapView.getController().animateTo(route.get(route.size() - 1));
                }
            }
        });
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (isPaused) return;

        float[] values = event.values.clone();
        long timestamp = event.timestamp;

        float[] gravity = null;
        float[] magnetic = null;
        float[] gyro = null;
        float[] linearAccel = null;

        switch (event.sensor.getType()) {
            case Sensor.TYPE_GRAVITY:
                gravity = values;
                headingEstimator.updateGravity(values);
                break;
            case Sensor.TYPE_MAGNETIC_FIELD:
                magnetic = values;
                headingEstimator.updateMagneticField(values);
                break;
            case Sensor.TYPE_GYROSCOPE:
                gyro = values;
                headingEstimator.updateGyroscope(values, timestamp);
                break;
            case Sensor.TYPE_LINEAR_ACCELERATION:
                linearAccel = values;
                break;
        }

        deadReckoningEngine.updateSensors(gravity, magnetic, gyro, linearAccel, timestamp);

        float heading = (float) deadReckoningEngine.getHeading();
        textHeading.setText(String.format(Locale.getDefault(), "Heading: %.1f°", heading));
        if (!isReturnMode && imageDirectionArrow != null) {
            imageDirectionArrow.setRotation(heading);
        }

        if (isTracking) {
            textSteps.setText(String.format(Locale.getDefault(), "Steps: %d", deadReckoningEngine.getStepCount()));
            textDistance.setText(String.format(Locale.getDefault(), "Distance: %.2f m", deadReckoningEngine.getDistance()));

            if (!isReturnMode) {
                if (deadReckoningEngine.isCalibrated()) {
                    textCalibrationStatus.setText(String.format(Locale.getDefault(), "Calibrated (%d pts)", deadReckoningEngine.getCalibrationPoints()));
                } else {
                    textCalibrationStatus.setText("Calibrating...");
                }
            }
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    @Override
    protected void onResume() {
        super.onResume();
        mapView.onResume();
        if (!isSimulationMode && (!isViewMode || isReturnMode)) {
            registerSensors();
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                    == PackageManager.PERMISSION_GRANTED) {
                enableLocationOverlayIfNeeded();
                startLocationUpdates();
            }
        } else if (isSimulationMode && simulationPlaying) {
            startLocationUpdates();
        }
        if (isViewMode && !pathPoints.isEmpty()) {
            mapView.post(() -> {
                updatePathOnMap();
                fitRouteOnMap(pathPoints);
            });
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        mapView.onPause();
        sensorManager.unregisterListener(this);
        stopLocationUpdates();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == LOCATION_PERMISSION_REQUEST) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                enableLocationOverlayIfNeeded();
                startLocationUpdates();
                if (isReturnMode && !isSimulationMode) {
                    registerSensors();
                }
            } else if (isReturnMode || autoReturnMode) {
                Toast.makeText(this, R.string.location_required_for_return, Toast.LENGTH_LONG).show();
            }
        }
    }
}
