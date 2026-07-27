package nisargpatel.deadreckoning.activity;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Paint;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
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
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import nisargpatel.deadreckoning.R;
import nisargpatel.deadreckoning.ReturnGuidancePhrases;
import nisargpatel.deadreckoning.ReturnGuidancePhrases.Direction;
import nisargpatel.deadreckoning.model.Branch;
import nisargpatel.deadreckoning.model.DecisionPoint;
import nisargpatel.deadreckoning.model.DeveloperRoute;
import nisargpatel.deadreckoning.model.RouteBoundingBox;
import nisargpatel.deadreckoning.model.RouteContextDescription;
import nisargpatel.deadreckoning.model.RouteContextFeature;
import nisargpatel.deadreckoning.model.RouteStatus;
import nisargpatel.deadreckoning.model.Trip;
import nisargpatel.deadreckoning.navigation.AlternativePathEvaluator;
import nisargpatel.deadreckoning.navigation.AlternativePathResult;
import nisargpatel.deadreckoning.navigation.DecisionPanelState;
import nisargpatel.deadreckoning.navigation.DecisionVoiceChoice;
import nisargpatel.deadreckoning.navigation.DecisionVoiceSession;
import nisargpatel.deadreckoning.navigation.GuidanceResult;
import nisargpatel.deadreckoning.navigation.LocationProvider;
import nisargpatel.deadreckoning.navigation.NavigationEngine;
import nisargpatel.deadreckoning.navigation.NavigationLocation;
import nisargpatel.deadreckoning.navigation.NavigationMode;
import nisargpatel.deadreckoning.navigation.NavigationState;
import nisargpatel.deadreckoning.navigation.RealGpsLocationProvider;
import nisargpatel.deadreckoning.navigation.ReturnDecisionTracker;
import nisargpatel.deadreckoning.navigation.ReturnDecisionOptions;
import nisargpatel.deadreckoning.navigation.RouteContextExtractor;
import nisargpatel.deadreckoning.navigation.SimulationLocationProvider;
import nisargpatel.deadreckoning.navigation.StraightGuidanceTracker;
import nisargpatel.deadreckoning.navigation.TripState;
import nisargpatel.deadreckoning.sensor.DeadReckoningEngine;
import nisargpatel.deadreckoning.sensor.PreciseHeadingEstimator;
import nisargpatel.deadreckoning.storage.DeveloperRouteStorage;
import nisargpatel.deadreckoning.storage.OsmCacheManager;
import nisargpatel.deadreckoning.storage.OsmCacheManager.OsmSnapshot;
import nisargpatel.deadreckoning.storage.OsmCacheManager.SemanticSnapshot;
import nisargpatel.deadreckoning.storage.OsmJunctionDetector;
import nisargpatel.deadreckoning.storage.SimulationRouteLoader;
import nisargpatel.deadreckoning.storage.TripStorage;
import nisargpatel.deadreckoning.util.GeoPathUtils;
import nisargpatel.deadreckoning.trail.TrailSpeakBus;
import nisargpatel.deadreckoning.trail.MacInteractionBridge;
import nisargpatel.deadreckoning.trail.TrailCommandServer;

public class MainNavigationActivity extends AppCompatActivity implements SensorEventListener {

    private static final int LOCATION_PERMISSION_REQUEST = 1001;
    private static final int DECISION_VOICE_PERMISSION_REQUEST = 1002;
    private static final String VOICE_TAG = "JunctionVoiceDebug";
    private static final String DECISION_VOICE_TAG = "DECISION_VOICE";
    private static final long SIMULATION_SPEECH_PAUSE_MS = 1200L;
    private static final double STRAIGHT_GUIDANCE_INTERVAL_METRES = 5.0;
    private static final String STATE_DECISION_PASS_ID = "decision_pass_id";
    private static final String STATE_DECISION_MINIMIZED = "decision_minimized";
    private static final String STATE_DECISION_SELECTED_BRANCH = "decision_selected_branch";

    private enum AlternativeOfferState {
        NOT_OFFERED,
        OFFERED,
        CALCULATING,
        ANSWERED,
        DECLINED,
        PASSED
    }

    private MapView mapView;
    private MyLocationNewOverlay locationOverlay;
    private Polyline pathOverlay;
    private Marker simulationMarker;
    private final List<Overlay> endpointOverlays = new ArrayList<>();
    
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
    private TextView textRouteDirection;
    private TextView textAlternatePrompt;
    private TextView textAlternateResult;
    private TextView textAlternateCompactDetails;
    private TextView textResearchBanner;
    private Button buttonStartStop;
    private Button buttonPause;
    private Button buttonReset;
    private Button buttonReturn;
    private Button buttonDiagnostics;
    private Button buttonAlternatePrimary;
    private Button buttonAlternateSecondary;
    private Button buttonAlternateRepeat;
    private Button buttonAlternateNotNow;
    private Button buttonAlternateMinimize;
    private Button buttonAlternateExpand;
    private CheckBox checkPauseForSpeech;
    private View layoutAlternatePath;
    private View layoutAlternateButtons;
    private View layoutAlternateCompact;
    private View layoutAlternateExpanded;
    private FloatingActionButton buttonCenterMap;
    private ImageView imageDirectionArrow;
    private MaterialCardView cardDirection;

    private List<GeoPoint> pathPoints = new ArrayList<>();
    private final List<Long> pathTimestamps = new ArrayList<>();
    private final List<Float> pathAccuracies = new ArrayList<>();
    private final List<Double> pathHeadings = new ArrayList<>();
    private final List<String> pathSources = new ArrayList<>();
    private List<GeoPoint> activeReturnRoute = new ArrayList<>();
    private List<GeoPoint> simulationTravelRoute = new ArrayList<>();
    private List<DecisionPoint> activeDecisionPoints = new ArrayList<>();
    private List<DecisionPoint> outboundDecisionPoints = new ArrayList<>();
    private final List<Overlay> decisionOverlays = new ArrayList<>();
    private GeoPoint currentPosition = null;
    private GeoPoint startPosition = null;
    private GeoPoint lastGPSPoint = null;
    private boolean isTracking = false;
    private boolean isPaused = false;
    private TripState tripState = TripState.OUTBOUND_TRAVELLING;
    private boolean useGPSForTrace = false;
    private int returnRouteIndex = -1;
    private boolean isViewMode = false;
    private boolean autoReturnMode = false;
    private boolean isSimulationMode = false;
    private boolean simulationPlaying = false;
    private String simulationRouteAssetName = "straight_route.json";
    private String simulationRouteId = null;
    private String activeRouteId = "active-route";
    private String activeOsmRawJson = null;
    private RouteBoundingBox activeOsmCacheBounds = null;
    private int activeOsmExpansionLevel = 0;
    private int alternateExpansionAttemptCount = 0;
    private int alternateGraphNodesBeforeExpansion = 0;
    private int alternateGraphNodesAfterExpansion = 0;
    private String latestExpandedFetchResult = "--";
    private Trip viewingTrip = null;
    private Trip latestSavedTrip = null;
    private TripStorage tripStorage;

    private Direction lastGuidanceDirection = null;
    private String lastGuidancePhrase = null;
    private String lastSpokenGuidance = null;
    private int initialReturnRouteIndex = -1;
    private boolean hasAnnouncedArrival = false;
    private boolean hasSpokenInitialFacing = false;
    private boolean wasOffRoute = false;
    private final StraightGuidanceTracker straightGuidanceTracker = new StraightGuidanceTracker(STRAIGHT_GUIDANCE_INTERVAL_METRES);
    private long lastTtsDelayMillis = -1L;
    private String latestDiagnosticsText = "Diagnostics will appear after the next navigation update.";
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private final AlternativePathEvaluator alternativePathEvaluator = new AlternativePathEvaluator();
    private final RouteContextExtractor routeContextExtractor = new RouteContextExtractor();
    private final ExecutorService alternatePathExecutor = Executors.newSingleThreadExecutor();
    private final Map<String, AlternativeOfferState> alternateOfferStates = new HashMap<>();
    private final Map<String, AlternativePathResult> alternatePathCache = new HashMap<>();
    private final Map<String, RouteContextDescription> alternateContextCache = new HashMap<>();
    private final DecisionPanelState decisionPanelState = new DecisionPanelState();
    private final ReturnDecisionTracker returnDecisionTracker = new ReturnDecisionTracker();
    private boolean returnDecisionApproaching;
    private Double lastReturnDecisionDistanceMeters;
    private String currentAlternatePassId = null;
    private String lastDecisionQuestionPassId = null;
    private String lastDecisionOptionsPassId = null;
    private String lastDecisionSelectionPassId = null;
    private long lastProcessedNavigationLocationTimestamp = -1L;
    private DecisionPoint currentAlternateJunction;
    private Branch currentAlternateBranch;
    private String currentJunctionQuestion;
    private String latestAlternateDiagnostics = "Alternate path: not offered";
    private RouteContextDescription currentAlternateContextDescription = null;
    private String currentAlternateSpokenDescription = null;
    private String latestSemanticContextCacheStatus = "--";
    private int alternateSearchGeneration = 0;
    private int simulationCycleId = 0;
    private final DecisionVoiceSession decisionVoiceSession = new DecisionVoiceSession();
    private SpeechRecognizer decisionSpeechRecognizer;
    private boolean decisionVoiceAlternativePending;
    private Runnable decisionVoiceTimeout;
    private final BroadcastReceiver glassesDecisionChoiceReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null || !returnDecisionTracker.hasPendingDecision()) {
                return;
            }
            if (TrailCommandServer.ACTION_CHOOSE_SAVED_ROUTE.equals(intent.getAction())) {
                Log.i(DECISION_VOICE_TAG, "DECISION_GLASSES selected=SAVED_PATH");
                chooseSavedPath();
            } else if (TrailCommandServer.ACTION_CHOOSE_ALTERNATE_ROUTE.equals(intent.getAction())) {
                Log.i(DECISION_VOICE_TAG, "DECISION_GLASSES selected=ALTERNATIVE_PATH");
                chooseDecisionVoiceAlternative();
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main_navigation);

        tripStorage = new TripStorage(this);
        osmCacheManager = new OsmCacheManager(this);
        TrailSpeakBus.init(this);
        IntentFilter decisionChoiceFilter = new IntentFilter();
        decisionChoiceFilter.addAction(TrailCommandServer.ACTION_CHOOSE_SAVED_ROUTE);
        decisionChoiceFilter.addAction(TrailCommandServer.ACTION_CHOOSE_ALTERNATE_ROUTE);
        ContextCompat.registerReceiver(this, glassesDecisionChoiceReceiver, decisionChoiceFilter,
                ContextCompat.RECEIVER_NOT_EXPORTED);
        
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
        restoreDecisionPanelState(savedInstanceState);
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
                if (isReturnMode()) {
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
            if (textRouteDirection != null) {
                textRouteDirection.setText("Outbound: START → DESTINATION");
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
        textRouteDirection = findViewById(R.id.textRouteDirection);
        textAlternatePrompt = findViewById(R.id.textAlternatePrompt);
        textAlternateResult = findViewById(R.id.textAlternateResult);
        textAlternateCompactDetails = findViewById(R.id.textAlternateCompactDetails);
        textResearchBanner = findViewById(R.id.textResearchBanner);

        buttonStartStop = findViewById(R.id.buttonStartStop);
        buttonPause = findViewById(R.id.buttonPause);
        buttonReset = findViewById(R.id.buttonReset);
        buttonReturn = findViewById(R.id.buttonReturn);
        buttonDiagnostics = findViewById(R.id.buttonDiagnostics);
        buttonAlternatePrimary = findViewById(R.id.buttonAlternatePrimary);
        buttonAlternateSecondary = findViewById(R.id.buttonAlternateSecondary);
        buttonAlternateRepeat = findViewById(R.id.buttonAlternateRepeat);
        buttonAlternateNotNow = findViewById(R.id.buttonAlternateNotNow);
        buttonAlternateMinimize = findViewById(R.id.buttonAlternateMinimize);
        buttonAlternateExpand = findViewById(R.id.buttonAlternateExpand);
        checkPauseForSpeech = findViewById(R.id.checkPauseForSpeech);
        layoutAlternatePath = findViewById(R.id.layoutAlternatePath);
        layoutAlternateButtons = findViewById(R.id.layoutAlternateButtons);
        layoutAlternateCompact = findViewById(R.id.layoutAlternateCompact);
        layoutAlternateExpanded = findViewById(R.id.layoutAlternateExpanded);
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
        if (buttonDiagnostics != null) {
            buttonDiagnostics.setOnClickListener(v -> showDiagnosticsDialog());
            boolean debuggable = (getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0;
            buttonDiagnostics.setVisibility((debuggable || isSimulationMode) ? View.VISIBLE : View.GONE);
        }
        if (buttonAlternateNotNow != null) {
            buttonAlternateNotNow.setOnClickListener(v -> declineAlternateOffer());
        }
        if (buttonAlternateRepeat != null) {
            buttonAlternateRepeat.setOnClickListener(v -> {
                if (tripState == TripState.WAITING_FOR_JUNCTION_CHOICE && currentJunctionQuestion != null) {
                    TrailSpeakBus.speakUrgentlyLatest(currentJunctionQuestion, null);
                }
            });
        }
        if (buttonAlternateMinimize != null) {
            buttonAlternateMinimize.setOnClickListener(v -> {
                decisionPanelState.minimize();
                renderDecisionPanelMode(null, null);
            });
        }
        if (buttonAlternateExpand != null) {
            buttonAlternateExpand.setOnClickListener(v -> {
                decisionPanelState.expand();
                renderDecisionPanelMode(null, null);
            });
        }
        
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
        if (isSimulationMode && checkPauseForSpeech != null) {
            checkPauseForSpeech.setVisibility(View.VISIBLE);
            checkPauseForSpeech.setChecked(true);
        }
    }

    private void restoreDecisionPanelState(Bundle savedInstanceState) {
        if (savedInstanceState == null) {
            return;
        }
        String passId = savedInstanceState.getString(STATE_DECISION_PASS_ID);
        currentAlternatePassId = passId;
        decisionPanelState.restore(
                passId,
                savedInstanceState.getBoolean(STATE_DECISION_MINIMIZED, false),
                savedInstanceState.getString(STATE_DECISION_SELECTED_BRANCH));
        if (passId != null) {
            returnDecisionTracker.restorePending(passId);
            alternateOfferStates.put(passId, AlternativeOfferState.OFFERED);
            lastDecisionQuestionPassId = passId;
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

        if (!isViewMode || isReturnMode()) {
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
        mapView.setPadding(0, 0, 0, 180);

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
        if (isViewMode && !isReturnMode()) {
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
        List<GeoPoint> displayRoute = null;
        if (isReturnMode() && activeReturnRoute != null && !activeReturnRoute.isEmpty()) {
            displayRoute = activeReturnRoute;
            pathOverlay.setPoints(activeReturnRoute);
        } else if (!pathPoints.isEmpty()) {
            displayRoute = pathPoints;
            pathOverlay.setPoints(pathPoints);
        }
        renderEndpointMarkers(displayRoute);
        mapView.invalidate();
    }

    private void renderEndpointMarkers(List<GeoPoint> route) {
        if (mapView == null) {
            return;
        }
        mapView.getOverlays().removeAll(endpointOverlays);
        endpointOverlays.clear();
        if (route == null || route.isEmpty()) {
            return;
        }
        endpointOverlays.add(endpointMarker(route.get(0), "START", 0xFF2E7D32));
        if (route.size() > 1) {
            endpointOverlays.add(endpointMarker(route.get(route.size() - 1), "DESTINATION", 0xFFC62828));
        }
        mapView.getOverlays().addAll(endpointOverlays);
    }

    private Marker endpointMarker(GeoPoint point, String title, int color) {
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
        if (location.getTimestampMillis() == lastProcessedNavigationLocationTimestamp) {
            Log.d(VOICE_TAG, "GPS_FIX_IGNORED reason=DUPLICATE timestamp=" + location.getTimestampMillis());
            return;
        }
        lastProcessedNavigationLocationTimestamp = location.getTimestampMillis();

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
            updateNavigationEngine(location);
            return;
        }

        useGPSForTrace = shouldRecordGpsFix(location);

        if (isTracking) {
            deadReckoningEngine.calibrateWithGPS(toAndroidLocation(location));

            if (isReturnMode()) {
                updateReturnGuidance(gpsPoint, location);
            } else if (useGPSForTrace) {
                recordGpsPoint(location);
            }

            if (!isReturnMode() && startPosition == null && accuracy < 10) {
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
        tripState = TripState.OUTBOUND_TRAVELLING;
        simulationCycleId++;
        activeReturnRoute.clear();
        simulationTravelRoute = new ArrayList<>(pathPoints);
        deadReckoningEngine.start();
        pathPoints.clear();
        pathTimestamps.clear();
        pathAccuracies.clear();
        pathHeadings.clear();
        pathSources.clear();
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
        tripState = TripState.OUTBOUND_TRAVELLING;
        activeReturnRoute.clear();
        simulationLocationProvider.setRoute(pathPoints);
        activeDecisionPoints = new ArrayList<>(outboundDecisionPoints);
        simulationLocationProvider.setDecisionPoints(activeDecisionPoints);
        resetNavigationState();
        resetAlternatePathOffers();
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
        if (isReturnMode()) {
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
        hideAlternatePathCard();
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

    private void startSimulationReturn() {
        if (!isSimulationMode || simulationLocationProvider == null || pathPoints.size() < 2) {
            return;
        }
        tripState = TripState.OUTBOUND_ARRIVED;
        resetAlternatePathOffers();
        TrailSpeakBus.speakUrgentlyLatest("You reached the destination. Now returning to the start.", null);

        activeReturnRoute = new ArrayList<>(pathPoints);
        List<GeoPoint> returnRoute = new ArrayList<>(activeReturnRoute);
        Collections.reverse(returnRoute);
        tripState = TripState.RETURN_TRAVELLING;
        simulationTravelRoute = new ArrayList<>(returnRoute);
        activeDecisionPoints = reverseDecisionPoints(outboundDecisionPoints, returnRoute);
        resetNavigationState();
        simulationLocationProvider.setRoute(returnRoute);
        simulationLocationProvider.setDecisionPoints(activeDecisionPoints);
        simulationLocationProvider.play();
        simulationPlaying = true;
        if (textRouteDirection != null) {
            textRouteDirection.setText("RETURNING TO START");
        }
        if (textRouteGuide != null) {
            textRouteGuide.setText("RETURNING TO START");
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
        simulationCycleId++;
        simulationTravelRoute = new ArrayList<>(pathPoints);
        tripState = TripState.OUTBOUND_TRAVELLING;
        activeRouteId = route.getName() != null ? route.getName() : simulationRouteAssetName;
        activeOsmRawJson = null;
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
        if (textRouteDirection != null) {
            textRouteDirection.setText("TRAVELLING TO DESTINATION");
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
        fetchOsmForRoute(activeRouteId, pathPoints, null);
    }

    private boolean loadSavedSimulationRoute() {
        DeveloperRouteStorage routeStorage = new DeveloperRouteStorage(this);
        nisargpatel.deadreckoning.model.DeveloperRoute route = routeStorage.getRoute(simulationRouteId);
        if (route == null) {
            Toast.makeText(this, "Saved simulation route missing", Toast.LENGTH_LONG).show();
            finish();
            return true;
        }
        route.syncEndpointsFromOriginalPoints();

        List<GeoPoint> savedPoints = route.getSimulationPoints() != null && !route.getSimulationPoints().isEmpty()
                ? route.getSimulationPoints()
                : route.getOriginalPoints();
        if (savedPoints == null || savedPoints.size() < 2 || !route.hasValidEndpoints()) {
            Toast.makeText(this, "Saved route needs a valid START and DESTINATION", Toast.LENGTH_LONG).show();
            finish();
            return true;
        }

        pathPoints.clear();
        pathPoints.addAll(savedPoints);
        simulationCycleId++;
        simulationTravelRoute = new ArrayList<>(pathPoints);
        tripState = TripState.OUTBOUND_TRAVELLING;
        activeRouteId = route.getId();
        activeOsmRawJson = route.getOsmRawJson();
        activeOsmCacheBounds = route.getOsmCacheBounds() != null
                ? route.getOsmCacheBounds()
                : OsmCacheManager.buildCacheBounds(pathPoints);
        activeOsmExpansionLevel = route.getOsmCacheExpansionLevel();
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
        if (textRouteDirection != null) {
            textRouteDirection.setText("TRAVELLING TO DESTINATION");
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
        outboundDecisionPoints = new ArrayList<>(activeDecisionPoints);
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
        tripState = TripState.OUTBOUND_TRAVELLING;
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
        for (int i = 0; i < recordedPath.size(); i++) {
            GeoPoint point = recordedPath.get(i);
            trip.addPoint(
                    point,
                    i < pathTimestamps.size() ? pathTimestamps.get(i) : System.currentTimeMillis(),
                    i < pathAccuracies.size() ? pathAccuracies.get(i) : null,
                    i < pathHeadings.size() ? pathHeadings.get(i) : null,
                    i < pathSources.size() ? pathSources.get(i) : "REAL_GPS"
            );
        }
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
        if (isReturnMode()) {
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
        activeRouteId = routeTrip != null && routeTrip.getId() != null ? routeTrip.getId() : "return-route";
        activeOsmRawJson = routeTrip != null ? routeTrip.getOsmRawJson() : null;
        activeReturnRoute = new ArrayList<>(route);
        activeDecisionPoints = new ArrayList<>();
        resetGuidancePhrases();
        tripState = TripState.RETURN_TRAVELLING;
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
        if (textRouteDirection != null) {
            textRouteDirection.setText("RETURNING TO START");
        }

        updatePathOnMap();
        fitRouteOnMap(activeReturnRoute);
        enableLocationOverlayIfNeeded();
        loadDecisionPointsForRoute(routeTrip, getActiveTravelRoute(), activeRouteId);
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED) {
            startLocationUpdates();
            registerSensors();
        } else {
            ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, LOCATION_PERMISSION_REQUEST);
        }
        Toast.makeText(this, R.string.return_navigation_started, Toast.LENGTH_SHORT).show();
        speakGuidanceOnce(StraightGuidanceTracker.RETURN_START_TEXT);
    }

    private void updateReturnGuidance(GeoPoint position, NavigationLocation location) {
        if (!isReturnMode() || position == null || activeReturnRoute.size() < 2) {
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
        updateNavigationEngine(effectiveLocation);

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

    private boolean shouldRecordGpsFix(NavigationLocation location) {
        if (location == null || !isValidCoordinate(location.getLatitude(), location.getLongitude())) {
            return false;
        }
        float accuracy = location.getAccuracyMeters();
        return !Float.isNaN(accuracy) && accuracy <= 35f;
    }

    private void recordGpsPoint(NavigationLocation location) {
        GeoPoint gpsPoint = location.toGeoPoint();
        float accuracy = location.getAccuracyMeters();
        double minDistance = accuracy <= 15f ? 1.0 : accuracy <= 25f ? 3.0 : 6.0;
        if (lastGPSPoint != null && GeoPathUtils.distanceBetween(lastGPSPoint, gpsPoint) < minDistance) {
            return;
        }

        pathPoints.add(gpsPoint);
        pathTimestamps.add(location.getTimestampMillis());
        pathAccuracies.add(accuracy);
        pathHeadings.add(location.getHeadingDegrees() != null ? location.getHeadingDegrees() : deadReckoningEngine.getHeading());
        pathSources.add("REAL_GPS");
        lastGPSPoint = gpsPoint;
        currentPosition = gpsPoint;
        if (startPosition == null) {
            startPosition = gpsPoint;
            mapView.getController().animateTo(startPosition);
        }
        updatePathOnMap();
    }

    private static boolean isValidCoordinate(double latitude, double longitude) {
        return latitude >= -90 && latitude <= 90
                && longitude >= -180 && longitude <= 180
                && !(latitude == 0 && longitude == 0);
    }

    private void updateNavigationEngine(NavigationLocation location) {
        navigationState.setRequireExplicitDecisionChoice(isReturnMode());
        applyGuidanceResult(navigationEngine.evaluate(
                getActiveTravelRoute(),
                location,
                activeDecisionPoints,
                navigationState
        ), location);
    }

    private void loadDecisionPointsForRoute(Trip trip, List<GeoPoint> route, String cacheKey) {
        if (route == null || route.size() < 2) {
            return;
        }

        if (trip != null && trip.getOsmRawJson() != null && !trip.getOsmRawJson().isEmpty()) {
            activeOsmRawJson = trip.getOsmRawJson();
            activeDecisionPoints = new ArrayList<>(OsmJunctionDetector.detectDecisionPoints(route, trip.getOsmRawJson()));
            if (simulationLocationProvider != null) {
                simulationLocationProvider.setDecisionPoints(activeDecisionPoints);
            }
            renderDecisionPointsOnMap();
            return;
        }

        if (trip != null && trip.getOsmCacheVersion() == OsmCacheManager.CACHE_VERSION
                && trip.getDecisionPoints() != null) {
            activeDecisionPoints = isReturnMode()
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
                activeOsmRawJson = snapshot.rawJson;
                activeOsmCacheBounds = snapshot.bounds != null ? snapshot.bounds : OsmCacheManager.buildCacheBounds(route);
                activeOsmExpansionLevel = snapshot.expansionLevel;
                activeDecisionPoints = snapshot.decisionPoints != null ? new ArrayList<>(snapshot.decisionPoints) : new ArrayList<>();
                if (isSimulationMode && navigationMode() == NavigationMode.OUTBOUND) {
                    outboundDecisionPoints = new ArrayList<>(activeDecisionPoints);
                }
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
                if (tripState == TripState.OUTBOUND_TRAVELLING) {
                    startSimulationReturn();
                    return;
                }
                tripState = TripState.RETURN_ARRIVED;
                simulationPlaying = false;
                if (simulationLocationProvider != null) {
                    simulationLocationProvider.pause();
                }
            }
            announceNavigationArrival();
        }

        if (location != null && location.getHeadingDegrees() != null && imageDirectionArrow != null
                && result.getTurnDeltaDegrees() == null) {
            imageDirectionArrow.setRotation(location.getHeadingDegrees().floatValue());
        } else if (imageDirectionArrow != null && result.getTurnDeltaDegrees() != null) {
            imageDirectionArrow.setRotation(result.getTurnDeltaDegrees().floatValue());
        }

        if (textRouteGuide != null) {
            textRouteGuide.setText(mainInstructionText(result));
        }
        updateRouteDirectionPanel(result);
        updateReturnDecisionFlow(result);
        latestDiagnosticsText = navigationDiagnosticsText(result, location);
        if (textCalibrationStatus != null) {
            if (result.getRouteStatus() == RouteStatus.OFF_ROUTE) {
                textCalibrationStatus.setText("Off route");
            } else if (result.getRouteStatus() == RouteStatus.ARRIVED) {
                textCalibrationStatus.setText(arrivalMessage());
            } else {
                textCalibrationStatus.setText("On route");
            }
        }

        updateStraightGuidanceReset(result);
        if (result.shouldSpeak() && result.getSpeechText() != null && result.getRouteStatus() != RouteStatus.ARRIVED
                && !returnDecisionTracker.hasPendingDecision()) {
            speakNavigationInstruction(result);
        } else {
            maybeSpeakPeriodicStraightGuidance(result, location);
        }

        renderNextJunctionHighlight(result.getNextDecisionPoint());
    }

    private void updateRouteDirectionPanel(GuidanceResult result) {
        if (textRouteDirection == null) {
            return;
        }
        String nextType = result != null && result.getNextDecisionPoint() != null
                ? "Decision point"
                : "Next";
        String distance = lastReturnDecisionDistanceMeters != null
                ? String.format(Locale.US, "%.0f m", lastReturnDecisionDistanceMeters)
                : result != null && result.getDistanceToNextDecisionPointMeters() != null
                ? String.format(Locale.US, "%.0f m", result.getDistanceToNextDecisionPointMeters())
                : "--";
        textRouteDirection.setText(String.format(Locale.US,
                "%s\n%s in %s",
                travelDirectionLabel(),
                nextType,
                distance));
    }

    private void updateReturnDecisionFlow(GuidanceResult result) {
        if (!isReturnMode() || result == null) {
            return;
        }
        if (result.getRouteStatus() == RouteStatus.ARRIVED) {
            returnDecisionTracker.reset();
            returnDecisionApproaching = false;
            lastReturnDecisionDistanceMeters = null;
            hideAlternatePathCard();
            return;
        }
        ReturnDecisionTracker.Update update = returnDecisionTracker.update(
                activeDecisionPoints,
                result.getRouteProgressMeters(),
                result.getRouteStatus() == RouteStatus.ON_ROUTE);
        if (update.state == ReturnDecisionTracker.State.RESOLVED && update.transitioned) {
            returnDecisionApproaching = false;
            lastReturnDecisionDistanceMeters = null;
            straightGuidanceTracker.seed(result.getRouteProgressMeters());
            Log.d(VOICE_TAG, "DECISION_TRANSITION from=EXITING to=RESOLVED progress=" + result.getRouteProgressMeters());
            return;
        }
        ReturnDecisionOptions options = update.point != null ? returnDecisionOptions(update.point) : null;
        if (update.point == null || options == null) {
            returnDecisionApproaching = false;
            lastReturnDecisionDistanceMeters = null;
            return;
        }
        returnDecisionApproaching = update.state == ReturnDecisionTracker.State.APPROACHING;
        lastReturnDecisionDistanceMeters = update.distanceMetres;
        String passId = passId(update.point);
        Log.d(VOICE_TAG, String.format(Locale.US,
                "DECISION_UI id=%s distance=%.1fm state=%s crossed=%s provider=%s",
                passId, update.distanceMetres, update.state, update.crossed,
                result.getRouteStatus() == RouteStatus.ON_ROUTE ? (isSimulationMode ? "SIMULATION" : "REAL_GPS") : "OFF_ROUTE"));
        if (update.transitioned) {
            Log.d(VOICE_TAG, String.format(Locale.US,
                    "DECISION_TRANSITION id=%s to=%s distance=%.1fm progress=%.1fm",
                    passId, update.state, update.distanceMetres, result.getRouteProgressMeters()));
        }
        if (update.announceApproach) {
            Log.d(VOICE_TAG, "SPEECH_EVENT eventId=" + passId + "_approach alreadySpoken=false text=Decision point ahead.");
            TrailSpeakBus.speakUrgentlyLatest("Decision point ahead.", null);
            currentAlternateJunction = update.point;
            currentAlternatePassId = passId;
            Branch alternate = branchById(update.point, options.getAlternateBranchId());
            if (alternate != null) {
                checkAlternatePath(update.point, alternate);
            }
        }
        if (update.state != ReturnDecisionTracker.State.PENDING) {
            return;
        }
        currentAlternateJunction = update.point;
        currentAlternatePassId = passId;
        decisionPanelState.show(passId);
        AlternativeOfferState offerState = alternateOfferStates.getOrDefault(passId, AlternativeOfferState.NOT_OFFERED);
        Branch alternateBranch = branchById(update.point, options.getAlternateBranchId());
        if (!passId.equals(lastDecisionQuestionPassId)) {
            if (offerState == AlternativeOfferState.NOT_OFFERED) {
                alternateOfferStates.put(passId, AlternativeOfferState.OFFERED);
            }
            tripState = TripState.WAITING_FOR_JUNCTION_CHOICE;
            if (isSimulationMode && simulationLocationProvider != null && simulationPlaying) {
                simulationLocationProvider.pause();
                simulationPlaying = false;
            }
            currentJunctionQuestion = "Decision point ahead. Which way do you want to go?";
            Log.d(VOICE_TAG, "SPEECH_EVENT eventId=" + passId + "_question alreadySpoken=false text=Which way do you want to go?");
            startDecisionVoiceChoice();
            lastDecisionQuestionPassId = passId;
        }
        showAlternateOffer(result, update.point, options, alternateBranch);
    }

    private void updateAlternatePathCard(GuidanceResult result) {
        DecisionPoint junction = result != null ? result.getNextDecisionPoint() : null;
        if (!canOfferAlternatePath(result, junction)) {
            markCurrentAlternatePassed(result);
            hideAlternatePathCard();
            return;
        }

        String passId = passId(junction);
        currentAlternateJunction = junction;
        currentAlternatePassId = passId;
        decisionPanelState.show(passId);
        AlternativeOfferState state = alternateOfferStates.getOrDefault(passId, AlternativeOfferState.NOT_OFFERED);
        if (state == AlternativeOfferState.DECLINED || state == AlternativeOfferState.PASSED) {
            hideAlternatePathCard();
            return;
        }

        List<GeoPoint> route = getActiveTravelRoute();
        ReturnDecisionOptions options = returnDecisionOptions(junction);
        Branch alternateBranch = options != null ? branchById(junction, options.getAlternateBranchId()) : null;
        if (options == null || alternateBranch == null) {
            hideAlternatePathCard();
            latestAlternateDiagnostics = "Alternate path: no clear alternate branch";
            return;
        }

        if (state == AlternativeOfferState.NOT_OFFERED) {
            alternateOfferStates.put(passId, AlternativeOfferState.OFFERED);
            if (isSimulationMode && simulationLocationProvider != null && simulationPlaying) {
                simulationLocationProvider.pause();
                simulationPlaying = false;
            }
            tripState = TripState.WAITING_FOR_JUNCTION_CHOICE;
            if (!result.shouldSpeak()) {
                currentJunctionQuestion = String.format(Locale.US,
                        "Decision point ahead. The %s path is the way you came. Would you like me to check how long the %s path takes?",
                        options.getSavedDirection(),
                        options.getAlternateDirection());
                TrailSpeakBus.speakUrgentlyLatest(currentJunctionQuestion, null);
            }
        }

        showAlternateOffer(result, junction, options, alternateBranch);
    }

    private boolean canOfferAlternatePath(GuidanceResult result, DecisionPoint junction) {
        if (tripState != TripState.RETURN_TRAVELLING || result == null || junction == null || result.getRouteStatus() != RouteStatus.ON_ROUTE
                || result.isJunctionPassed() || result.getDistanceToNextDecisionPointMeters() == null
                || returnDecisionOptions(junction) == null) {
            return false;
        }
        AlternativeOfferState state = alternateOfferStates.getOrDefault(passId(junction), AlternativeOfferState.NOT_OFFERED);
        double physicalDistance = currentPosition == null ? Double.MAX_VALUE
                : currentPosition.distanceToAsDouble(new GeoPoint(junction.getLatitude(), junction.getLongitude()));
        if (state == AlternativeOfferState.OFFERED || state == AlternativeOfferState.CALCULATING
                || state == AlternativeOfferState.ANSWERED) {
            return physicalDistance <= 8.0;
        }
        return result.getDistanceToNextDecisionPointMeters() <= 5.0 && physicalDistance <= 5.0;
    }

    private void showAlternateOffer(GuidanceResult result, DecisionPoint junction, ReturnDecisionOptions options, Branch alternateBranch) {
        if (layoutAlternatePath == null || textAlternatePrompt == null || buttonAlternatePrimary == null
                || buttonAlternateNotNow == null) {
            return;
        }
        textAlternatePrompt.setText(String.format(Locale.US,
                "RETURN DECISION\n\nRecommended:\n%s - THE WAY YOU CAME\n\nAlternative:\nCHECKING PATH\n\nWhich way would you like to go?",
                options.getSavedDirection().toUpperCase(Locale.US)));
        layoutAlternatePath.setVisibility(View.VISIBLE);
        renderDecisionPanelMode(result, options);

        AlternativeOfferState state = alternateOfferStates.getOrDefault(passId(junction), AlternativeOfferState.OFFERED);
        if (state == AlternativeOfferState.ANSWERED && currentAlternateBranch != null) {
            AlternativePathResult cached = alternatePathCache.get(alternateCacheKey(junction, currentAlternateBranch));
            if (cached != null) {
                showAlternateResult(passId(junction), cached);
                return;
            }
        }
        if (layoutAlternateButtons != null) {
            layoutAlternateButtons.setVisibility(View.VISIBLE);
        }
        if (textAlternateResult != null) {
            textAlternateResult.setVisibility(state == AlternativeOfferState.CALCULATING ? View.VISIBLE : View.GONE);
            if (state == AlternativeOfferState.CALCULATING) {
                textAlternateResult.setText("Checking path...");
            }
        }

        buttonAlternatePrimary.setText(String.format(Locale.US, "TAKE %s", options.getSavedDirection().toUpperCase(Locale.US)));
        buttonAlternatePrimary.setEnabled(true);
        buttonAlternatePrimary.setOnClickListener(v -> chooseSavedPath());
        if (buttonAlternateSecondary != null) {
            buttonAlternateSecondary.setVisibility(View.VISIBLE);
            configureAlternateButton(buttonAlternateSecondary, junction, alternateBranch, options);
        }
        buttonAlternateNotNow.setText("REPEAT QUESTION");
        buttonAlternateNotNow.setEnabled(true);
        buttonAlternateNotNow.setOnClickListener(v -> TrailSpeakBus.speakUrgentlyLatest(
                currentJunctionQuestion != null ? currentJunctionQuestion : "Which way do you want to go?", null));
        if (buttonAlternateRepeat != null) {
            buttonAlternateRepeat.setText("REPEAT");
            buttonAlternateRepeat.setOnClickListener(v -> {
                if (currentJunctionQuestion != null) {
                    TrailSpeakBus.speakUrgentlyLatest(currentJunctionQuestion, null);
                }
            });
        }
    }

    private void startDecisionVoiceChoice() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post(this::startDecisionVoiceChoice);
            return;
        }
        if (decisionVoiceSession.isActive() || currentAlternatePassId == null) {
            return;
        }
        int generation = decisionVoiceSession.begin();
        Log.i(DECISION_VOICE_TAG, "DECISION_VOICE pause_requested");
        MacInteractionBridge.pause(this);
        boolean permissionGranted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
        Log.i(DECISION_VOICE_TAG, "DECISION_VOICE permission_granted=" + permissionGranted);
        if (!permissionGranted) {
            finishDecisionVoiceChoice();
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.RECORD_AUDIO}, DECISION_VOICE_PERMISSION_REQUEST);
            return;
        }
        speakDecisionVoicePrompt(currentJunctionQuestion != null
                ? currentJunctionQuestion : "Which way do you want to go?", generation);
    }

    private void speakDecisionVoicePrompt(String prompt, int generation) {
        TrailSpeakBus.speakUrgentlyLatest(prompt,
                (text, requestedAtMillis, startedAtMillis) ->
                        Log.i(DECISION_VOICE_TAG, "DECISION_VOICE question_started"),
                () -> mainHandler.post(() -> {
                    if (!decisionVoiceSession.markQuestionCompleted(generation)) {
                        return;
                    }
                    Log.i(DECISION_VOICE_TAG, "DECISION_VOICE question_completed");
                    startDecisionVoiceRecognition(generation);
                }));
    }

    private void startDecisionVoiceRecognition(int generation) {
        if (!decisionVoiceSession.isCurrent(generation, decisionVoiceSession.getAttempt())
                || !returnDecisionTracker.hasPendingDecision()) {
            finishDecisionVoiceChoice();
            return;
        }
        boolean recognitionAvailable = SpeechRecognizer.isRecognitionAvailable(this);
        Log.i(DECISION_VOICE_TAG, "DECISION_VOICE recognition_available=" + recognitionAvailable);
        if (!recognitionAvailable) {
            finishDecisionVoiceChoice();
            return;
        }
        int attempt = decisionVoiceSession.getAttempt();
        try {
            destroyDecisionSpeechRecognizer();
            decisionSpeechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
            Log.i(DECISION_VOICE_TAG, "DECISION_VOICE recognizer_created");
            decisionSpeechRecognizer.setRecognitionListener(
                    createDecisionRecognitionListener(generation, attempt));
            if (!decisionVoiceSession.markListenerAttached(generation, attempt)) {
                finishDecisionVoiceChoice();
                return;
            }
            Log.i(DECISION_VOICE_TAG, "DECISION_VOICE listener_attached");

            android.content.Intent intent = new android.content.Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US");
            intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5);
            intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
            intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,
                    900L);
            intent.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,
                    900L);
            Log.i(DECISION_VOICE_TAG,
                    "DECISION_VOICE recognizer_starting attempt=" + attempt);
            decisionSpeechRecognizer.startListening(intent);
            if (!decisionVoiceSession.markRecognizerStarted(generation, attempt)) {
                finishDecisionVoiceChoice();
                return;
            }
            scheduleDecisionVoiceTimeout(generation, attempt);
        } catch (Exception error) {
            Log.w(DECISION_VOICE_TAG,
                    "DECISION_VOICE error code=EXCEPTION message=" + error.getMessage());
            finishDecisionVoiceChoice();
        }
    }

    private RecognitionListener createDecisionRecognitionListener(int generation, int attempt) {
        return new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle params) {
                if (decisionVoiceSession.isCurrent(generation, attempt)) {
                    Log.i(DECISION_VOICE_TAG, "DECISION_VOICE recognizer_ready");
                }
            }

            @Override public void onBeginningOfSpeech() {
                if (decisionVoiceSession.isCurrent(generation, attempt)) {
                    Log.i(DECISION_VOICE_TAG, "DECISION_VOICE speech_begin");
                }
            }

            @Override public void onRmsChanged(float rmsdB) { }
            @Override public void onBufferReceived(byte[] buffer) { }
            @Override public void onEndOfSpeech() { }

            @Override public void onError(int error) {
                if (!decisionVoiceSession.isCurrent(generation, attempt)) {
                    return;
                }
                Log.w(DECISION_VOICE_TAG, "DECISION_VOICE error code=" + error
                        + " name=" + decisionVoiceErrorName(error));
                handleDecisionVoiceFailure(generation, attempt,
                        error == SpeechRecognizer.ERROR_NO_MATCH
                                || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT);
            }

            @Override public void onResults(Bundle results) {
                if (!decisionVoiceSession.isCurrent(generation, attempt)) {
                    return;
                }
                ArrayList<String> matches = decisionVoiceResults(results);
                Log.i(DECISION_VOICE_TAG, "DECISION_VOICE final_results=" + matches);
                if (!handleDecisionVoiceCandidates(matches)) {
                    handleDecisionVoiceFailure(generation, attempt, true);
                }
            }

            @Override public void onPartialResults(Bundle partialResults) {
                if (!decisionVoiceSession.isCurrent(generation, attempt)) {
                    return;
                }
                ArrayList<String> matches = decisionVoiceResults(partialResults);
                Log.i(DECISION_VOICE_TAG, "DECISION_VOICE partial_results=" + matches);
                handleDecisionVoiceCandidates(matches);
            }

            @Override public void onEvent(int eventType, Bundle params) { }
        };
    }

    private ArrayList<String> decisionVoiceResults(Bundle results) {
        ArrayList<String> matches = results == null ? null
                : results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return matches == null ? new ArrayList<>() : matches;
    }

    private boolean handleDecisionVoiceCandidates(List<String> transcripts) {
        ReturnDecisionOptions options = returnDecisionOptions(currentAlternateJunction);
        for (String transcript : transcripts) {
            DecisionVoiceChoice.Choice choice = DecisionVoiceChoice.classify(transcript, options);
            if (choice == DecisionVoiceChoice.Choice.SAVED) {
                cancelDecisionVoiceTimeout();
                Log.i(DECISION_VOICE_TAG, "DECISION_VOICE selected=SAVED_PATH");
                chooseSavedPath();
                return true;
            }
            if (choice == DecisionVoiceChoice.Choice.ALTERNATIVE) {
                cancelDecisionVoiceTimeout();
                Log.i(DECISION_VOICE_TAG, "DECISION_VOICE selected=ALTERNATIVE_PATH");
                chooseDecisionVoiceAlternative();
                return true;
            }
        }
        return false;
    }

    private void scheduleDecisionVoiceTimeout(int generation, int attempt) {
        if (decisionVoiceTimeout != null) {
            mainHandler.removeCallbacks(decisionVoiceTimeout);
        }
        decisionVoiceTimeout = () -> {
            if (!decisionVoiceSession.isCurrent(generation, attempt)
                    || !decisionVoiceSession.isTimeoutArmed()) {
                return;
            }
            Log.w(DECISION_VOICE_TAG, "DECISION_VOICE timeout attempt=" + attempt);
            handleDecisionVoiceFailure(generation, attempt, true);
        };
        mainHandler.postDelayed(decisionVoiceTimeout, DecisionVoiceChoice.CAPTURE_DURATION_MS);
    }

    private void handleDecisionVoiceFailure(int generation, int attempt, boolean retryable) {
        cancelDecisionVoiceTimeout();
        if (retryable && decisionVoiceSession.retry(generation, attempt)) {
            destroyDecisionSpeechRecognizer();
            Log.i(DECISION_VOICE_TAG, "DECISION_VOICE retry_started");
            speakDecisionVoicePrompt(
                    "Please say straight, left, right, saved path, or alternative path.",
                    generation);
            return;
        }
        finishDecisionVoiceChoice();
    }

    private void chooseDecisionVoiceAlternative() {
        ReturnDecisionOptions options = returnDecisionOptions(currentAlternateJunction);
        Branch alternate = currentAlternateJunction == null || options == null ? null
                : branchById(currentAlternateJunction, options.getAlternateBranchId());
        if (alternate == null) {
            finishDecisionVoiceChoice();
            return;
        }
        AlternativePathResult cached = alternatePathCache.get(alternateCacheKey(currentAlternateJunction, alternate));
        if (cached != null && !cached.getPathPoints().isEmpty()) {
            chooseAlternatePath(cached);
            return;
        }
        finishDecisionVoiceChoice();
        decisionVoiceAlternativePending = true;
        checkAlternatePath(currentAlternateJunction, alternate);
    }

    private void finishDecisionVoiceChoice() {
        boolean resumeMac = decisionVoiceSession.finish();
        if (!resumeMac && !decisionVoiceAlternativePending) {
            return;
        }
        decisionVoiceAlternativePending = false;
        cancelDecisionVoiceTimeout();
        destroyDecisionSpeechRecognizer();
        if (resumeMac) {
            Log.i(DECISION_VOICE_TAG, "DECISION_VOICE resume_requested");
            MacInteractionBridge.resume(this);
        }
        Log.i(DECISION_VOICE_TAG, "DECISION_VOICE cleanup_complete");
    }

    private void cancelDecisionVoiceTimeout() {
        decisionVoiceSession.cancelTimeout();
        if (decisionVoiceTimeout != null) {
            mainHandler.removeCallbacks(decisionVoiceTimeout);
            decisionVoiceTimeout = null;
        }
    }

    private void destroyDecisionSpeechRecognizer() {
        if (decisionSpeechRecognizer == null) {
            return;
        }
        try {
            decisionSpeechRecognizer.cancel();
        } catch (Exception ignored) {
        }
        try {
            decisionSpeechRecognizer.destroy();
        } catch (Exception ignored) {
        }
        decisionSpeechRecognizer = null;
    }

    private String decisionVoiceErrorName(int error) {
        switch (error) {
            case SpeechRecognizer.ERROR_AUDIO: return "ERROR_AUDIO";
            case SpeechRecognizer.ERROR_CLIENT: return "ERROR_CLIENT";
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS: return "ERROR_INSUFFICIENT_PERMISSIONS";
            case SpeechRecognizer.ERROR_NETWORK: return "ERROR_NETWORK";
            case SpeechRecognizer.ERROR_NETWORK_TIMEOUT: return "ERROR_NETWORK_TIMEOUT";
            case SpeechRecognizer.ERROR_NO_MATCH: return "ERROR_NO_MATCH";
            case SpeechRecognizer.ERROR_RECOGNIZER_BUSY: return "ERROR_RECOGNIZER_BUSY";
            case SpeechRecognizer.ERROR_SERVER: return "ERROR_SERVER";
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT: return "ERROR_SPEECH_TIMEOUT";
            default: return "UNKNOWN";
        }
    }

    private void configureAlternateButton(Button button, DecisionPoint junction, Branch branch, ReturnDecisionOptions options) {
        if (button == null || branch == null) {
            return;
        }
        button.setText("CHECK ALTERNATE");
        button.setEnabled(alternateOfferStates.getOrDefault(passId(junction), AlternativeOfferState.OFFERED)
                != AlternativeOfferState.CALCULATING);
        button.setOnClickListener(v -> checkAlternatePath(junction, branch));
    }

    private void checkAlternatePath(DecisionPoint junction, Branch branch) {
        if (junction == null || branch == null) {
            return;
        }
        currentAlternateJunction = junction;
        currentAlternateBranch = branch;
        currentAlternateContextDescription = null;
        currentAlternateSpokenDescription = null;
        latestSemanticContextCacheStatus = "--";
        String passId = passId(junction);
        String cacheKey = alternateCacheKey(junction, branch);
        AlternativePathResult cached = alternatePathCache.get(cacheKey);
        if (cached != null) {
            showAlternateResult(passId, cached);
            return;
        }

        alternateOfferStates.put(passId, AlternativeOfferState.CALCULATING);
        if (textAlternateResult != null) {
            textAlternateResult.setText("Checking path...");
            textAlternateResult.setVisibility(View.VISIBLE);
        }
        if (layoutAlternateButtons != null) {
            layoutAlternateButtons.setVisibility(View.GONE);
        }

        int generation = ++alternateSearchGeneration;
        List<GeoPoint> route = getActiveTravelRoute();
        // The evaluator independently pins RETURN searches to this route's final START point.
        GeoPoint target = arrivalEndpoint(route);
        String rawJson = activeOsmRawJson != null ? activeOsmRawJson : "";
        double progress = junction.getDistanceAlongRouteMeters();
        NavigationMode mode = navigationMode();
        ReturnDecisionOptions options = returnDecisionOptions(junction);
        latestAlternateDiagnostics = String.format(Locale.US,
                "Alternate path: search started\nJunction pass ID: %s\nSaved branch: %s\nAlternate branch: %s",
                passId,
                options != null ? options.getSavedDirection() : "--",
                options != null ? options.getAlternateDirection() : alternativePathEvaluator.branchLabel(branch));
        alternateExpansionAttemptCount = 0;
        latestExpandedFetchResult = "--";

        alternatePathExecutor.execute(() -> {
            AlternativePathResult result = alternativePathEvaluator.evaluate(junction, branch, target, route, rawJson, progress, mode, activeOsmCacheBounds);
            mainHandler.post(() -> {
                if (generation != alternateSearchGeneration || !passId.equals(currentAlternatePassId)
                        || alternateOfferStates.get(passId) == AlternativeOfferState.PASSED) {
                    latestAlternateDiagnostics = diagnosticsForAlternate(passId, branch, result, "stale result ignored");
                    return;
                }
                if (result.getStatus() == AlternativePathResult.Status.INSUFFICIENT_MAP_COVERAGE) {
                    startExpandedAlternateSearch(generation, passId, junction, branch, target, route, progress, mode, cacheKey, result);
                    return;
                }
                alternatePathCache.put(cacheKey, result);
                showAlternateResult(passId, result);
            });
        });
    }

    private void startExpandedAlternateSearch(int generation,
                                              String passId,
                                              DecisionPoint junction,
                                              Branch branch,
                                              GeoPoint target,
                                              List<GeoPoint> route,
                                              double progress,
                                              NavigationMode mode,
                                              String cacheKey,
                                              AlternativePathResult initialResult) {
        alternateGraphNodesBeforeExpansion = initialResult.getGraphNodeCount();
        if (textAlternateResult != null) {
            textAlternateResult.setText("Checking a larger map area...");
            textAlternateResult.setVisibility(View.VISIBLE);
        }
        latestExpandedFetchResult = "started";
        latestAlternateDiagnostics = diagnosticsForAlternate(passId, branch, initialResult,
                "More map data is needed to check the alternate path.");

        alternatePathExecutor.execute(() -> {
            AlternativePathResult result = initialResult;
            OsmSnapshot expanded = null;
            for (int attempt = 1; attempt <= 2 && result.getStatus() == AlternativePathResult.Status.INSUFFICIENT_MAP_COVERAGE; attempt++) {
                alternateExpansionAttemptCount = attempt;
                expanded = osmCacheManager != null
                        ? osmCacheManager.loadExpandedSnapshot(activeRouteId + "-expanded-" + attempt,
                        route,
                        junction != null ? new GeoPoint(junction.getLatitude(), junction.getLongitude()) : null,
                        Math.max(activeOsmExpansionLevel + 1, attempt),
                        null)
                        : null;
                if (expanded == null || expanded.rawJson == null || expanded.rawJson.isEmpty()) {
                    latestExpandedFetchResult = "offline or unavailable";
                    break;
                }
                result = alternativePathEvaluator.evaluate(junction, branch, target, route, expanded.rawJson,
                        progress, mode, expanded.bounds);
                alternateGraphNodesAfterExpansion = result.getGraphNodeCount();
                latestExpandedFetchResult = result.getStatus().name();
                if (result.getStatus() != AlternativePathResult.Status.INSUFFICIENT_MAP_COVERAGE) {
                    persistExpandedRouteCache(expanded);
                }
            }
            AlternativePathResult finalResult = result;
            mainHandler.post(() -> {
                if (generation != alternateSearchGeneration || !passId.equals(currentAlternatePassId)
                        || alternateOfferStates.get(passId) == AlternativeOfferState.PASSED) {
                    latestAlternateDiagnostics = diagnosticsForAlternate(passId, branch, finalResult, "stale expanded result ignored");
                    return;
                }
                if (finalResult.getStatus() != AlternativePathResult.Status.INSUFFICIENT_MAP_COVERAGE) {
                    alternatePathCache.put(cacheKey, finalResult);
                }
                showAlternateResult(passId, finalResult);
            });
        });
    }

    private void persistExpandedRouteCache(OsmSnapshot snapshot) {
        if (snapshot == null || activeRouteId == null || activeRouteId.isEmpty()) {
            return;
        }
        DeveloperRouteStorage storage = new DeveloperRouteStorage(this);
        DeveloperRoute route = storage.getRoute(activeRouteId);
        if (route == null) {
            return;
        }
        route.setOsmRawJson(snapshot.rawJson);
        route.setOsmCacheBounds(snapshot.bounds);
        route.setOsmFetchTimestamp(snapshot.fetchTimestamp);
        route.setOsmCacheExpansionLevel(snapshot.expansionLevel);
        route.setOsmCacheStatus("Ready for simulation");
        storage.saveRoute(route);
        activeOsmRawJson = snapshot.rawJson;
        activeOsmCacheBounds = snapshot.bounds;
        activeOsmExpansionLevel = snapshot.expansionLevel;
    }

    private void showAlternateResult(String passId, AlternativePathResult result) {
        String contextKey = alternateContextCacheKey(passId, currentAlternateBranch, result);
        currentAlternateContextDescription = alternateContextCache.get(contextKey);
        alternateOfferStates.put(passId, AlternativeOfferState.ANSWERED);
        if (!returnDecisionTracker.hasPendingDecision()) {
            latestAlternateDiagnostics = diagnosticsForAlternate(passId, null, result, result.getReason());
            return;
        }
        if (decisionVoiceAlternativePending) {
            decisionVoiceAlternativePending = false;
            if (!result.getPathPoints().isEmpty()) {
                chooseAlternatePath(result);
                return;
            }
            finishDecisionVoiceChoice();
        }
        decisionPanelState.show(passId);
        if (layoutAlternatePath != null) {
            layoutAlternatePath.setVisibility(View.VISIBLE);
        }
        if (layoutAlternateButtons != null) {
            layoutAlternateButtons.setVisibility(View.VISIBLE);
        }
        if (textAlternateResult != null) {
            textAlternateResult.setVisibility(View.VISIBLE);
            textAlternateResult.setText(alternateResultText(result, currentAlternateContextDescription));
        }
        latestAlternateDiagnostics = diagnosticsForAlternate(passId, null, result, result.getReason());
        if (!passId.equals(lastDecisionOptionsPassId)) {
            lastDecisionOptionsPassId = passId;
            String optionsText = alternateResultText(result, null);
            Log.d(VOICE_TAG, "SPEECH_EVENT eventId=" + passId + "_options alreadySpoken=false text=" + optionsText);
            TrailSpeakBus.speakUrgentlyLatest(optionsText, null);
        } else {
            Log.d(VOICE_TAG, "SPEECH_SUPPRESSED eventId=" + passId + "_options reason=ALREADY_SPOKEN");
        }
        renderDecisionPanelMode(null, returnDecisionOptions(currentAlternateJunction));
        if (buttonAlternatePrimary != null) {
            ReturnDecisionOptions options = returnDecisionOptions(currentAlternateJunction);
            buttonAlternatePrimary.setText("TAKE SAVED PATH");
            buttonAlternatePrimary.setEnabled(true);
            buttonAlternatePrimary.setOnClickListener(v -> chooseSavedPath());
        }
        if (buttonAlternateSecondary != null) {
            boolean usable = !result.getPathPoints().isEmpty();
            ReturnDecisionOptions options = returnDecisionOptions(currentAlternateJunction);
            String alternate = result.getBranchDirection() != null ? result.getBranchDirection()
                    : options != null ? options.getAlternateDirection() : "alternate";
            buttonAlternateSecondary.setVisibility(View.VISIBLE);
            buttonAlternateSecondary.setText(usable
                    ? String.format(Locale.US, "TAKE %s", alternate.toUpperCase(Locale.US))
                    : "ALTERNATE UNAVAILABLE");
            buttonAlternateSecondary.setEnabled(usable);
            buttonAlternateSecondary.setOnClickListener(v -> chooseAlternatePath(result));
        }
        if (buttonAlternateRepeat != null) {
            buttonAlternateRepeat.setText("HEAR DESCRIPTION");
            buttonAlternateRepeat.setOnClickListener(v -> speakAlternateContextDescription(result));
        }
        if (buttonAlternateNotNow != null) {
            buttonAlternateNotNow.setText("REPEAT");
            buttonAlternateNotNow.setOnClickListener(v -> TrailSpeakBus.speakUrgentlyLatest(alternateResultText(result, currentAlternateContextDescription), null));
        }
        logBranchGeometry(result);
        if (!result.getPathPoints().isEmpty() && (result.isReachesDestination() || result.isReconnectsToSavedRoute())
                && currentAlternateContextDescription == null) {
            startRouteContextSearch(passId, currentAlternateBranch, result, contextKey, alternateSearchGeneration);
        }
    }

    private void logBranchGeometry(AlternativePathResult result) {
        AlternativePathEvaluator.BranchGeometry saved = alternativePathEvaluator.savedBranchGeometry(
                currentAlternateJunction, getActiveTravelRoute());
        AlternativePathEvaluator.BranchGeometry alternate = alternativePathEvaluator.alternateBranchGeometry(
                currentAlternateJunction, getActiveTravelRoute(), result.getPathPoints());
        if (saved == null || alternate == null) return;
        double separation = alternativePathEvaluator.branchSeparationDegrees(saved, alternate);
        Log.d(VOICE_TAG, String.format(Locale.US,
                "BRANCH_GEOMETRY decision=%s incoming=%s savedOutgoing=%s savedAngle=%.1f savedDirection=%s alternateOutgoing=%s alternateAngle=%.1f alternateDirection=%s separation=%.1f",
                passId(currentAlternateJunction), pointText(saved.incomingPoint), pointText(saved.outgoingPoint),
                saved.signedAngleDegrees, saved.direction, pointText(alternate.outgoingPoint),
                alternate.signedAngleDegrees, alternate.direction, separation));
        if (separation < AlternativePathEvaluator.MIN_BRANCH_SEPARATION_DEGREES) {
            Log.e(VOICE_TAG, "BRANCH_GEOMETRY_ERROR reason=SAME_OUTGOING_GEOMETRY");
        }
        if ((getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0 && textAlternateResult != null) {
            textAlternateResult.append(String.format(Locale.US,
                    "\n\nSaved: %s, angle=%.0f\nAlternate: %s, angle=%.0f",
                    saved.direction.toUpperCase(Locale.US), saved.signedAngleDegrees,
                    alternate.direction.toUpperCase(Locale.US), alternate.signedAngleDegrees));
        }
    }

    private String pointText(GeoPoint point) {
        return String.format(Locale.US, "(%.7f,%.7f)", point.getLatitude(), point.getLongitude());
    }

    private void startRouteContextSearch(String passId,
                                         Branch branch,
                                         AlternativePathResult result,
                                         String contextKey,
                                         int generation) {
        if (textAlternateResult != null) {
            textAlternateResult.setText(alternateResultText(result, null) + "\n\nRoute context:\n- Loading route context...");
        }
        alternatePathExecutor.execute(() -> {
            SemanticSnapshot snapshot = osmCacheManager != null
                    ? osmCacheManager.loadSemanticContextSnapshot(contextKey, result.getPathPoints(), null)
                    : null;
            RouteContextDescription context = snapshot != null
                    ? routeContextExtractor.extract(result.getPathPoints(), snapshot.rawJson, getActiveTravelRoute(),
                    startPosition, result.isReconnectsToSavedRoute() && !result.getPathPoints().isEmpty()
                            ? result.getPathPoints().get(result.getPathPoints().size() - 1) : null)
                    : routeContextExtractor.extract(result.getPathPoints(), null, getActiveTravelRoute(), startPosition, null);
            if (snapshot != null) {
                context.setContextBounds(snapshot.bounds);
            }
            latestSemanticContextCacheStatus = snapshot != null ? "present" : "missing";
            mainHandler.post(() -> {
                if (generation != alternateSearchGeneration || !passId.equals(currentAlternatePassId)
                        || alternateOfferStates.get(passId) == AlternativeOfferState.PASSED) {
                    latestAlternateDiagnostics = diagnosticsForAlternate(passId, branch, result, "stale context result ignored");
                    return;
                }
                alternateContextCache.put(contextKey, context);
                currentAlternateContextDescription = context;
                currentAlternateSpokenDescription = spokenContextText(result, context);
                if (textAlternateResult != null) {
                    textAlternateResult.setText(alternateResultText(result, context));
                }
                latestAlternateDiagnostics = diagnosticsForAlternate(passId, branch, result, result.getReason());
            });
        });
    }

    private void speakAlternateContextDescription(AlternativePathResult result) {
        String text = currentAlternateSpokenDescription != null
                ? currentAlternateSpokenDescription
                : spokenContextText(result, currentAlternateContextDescription);
        TrailSpeakBus.speak(text);
    }

    private void chooseAlternatePath(AlternativePathResult result) {
        if (currentAlternatePassId == null || currentAlternateJunction == null
                || result == null || result.getPathPoints().isEmpty()) {
            return;
        }
        decisionPanelState.selectBranch(result.getStartNodeId());
        returnDecisionTracker.select(currentAlternatePassId, navigationState.getLastRouteDistanceMeters());
        returnDecisionApproaching = false;
        lastReturnDecisionDistanceMeters = null;
        List<GeoPoint> selectedRoute = new ArrayList<>();
        selectedRoute.add(new GeoPoint(currentAlternateJunction.getLatitude(), currentAlternateJunction.getLongitude()));
        GeoPathUtils.appendUniquePoints(selectedRoute, result.getPathPoints());
        if (result.isReconnectsToSavedRoute()) {
            appendSavedRouteAfterProgress(selectedRoute, result.getReconnectProgressMeters());
        }
        if (!isSimulationMode || simulationLocationProvider == null) {
            alternateOfferStates.put(currentAlternatePassId, AlternativeOfferState.ANSWERED);
            activeReturnRoute = new ArrayList<>(selectedRoute);
            Collections.reverse(activeReturnRoute);
            returnDecisionTracker.restartProgressTracking();
            loadDecisionPointsForRoute(viewingTrip, selectedRoute, activeRouteId);
            updatePathOnMap();
            tripState = TripState.RETURN_TRAVELLING;
            speakSelectedBranchOnce(currentAlternatePassId, "Take the alternate path.");
            hideAlternatePathCard();
            return;
        }
        simulationTravelRoute = new ArrayList<>(selectedRoute);
        simulationLocationProvider.setRoute(simulationTravelRoute);
        simulationLocationProvider.play();
        simulationPlaying = true;
        tripState = TripState.RETURN_TRAVELLING;
        alternateOfferStates.put(currentAlternatePassId, AlternativeOfferState.ANSWERED);
        speakSelectedBranchOnce(currentAlternatePassId, "Take the alternate path.");
        hideAlternatePathCard();
    }

    private void appendSavedRouteAfterProgress(List<GeoPoint> target, double progressMeters) {
        List<GeoPoint> savedRoute = getActiveTravelRoute();
        double traveled = 0;
        for (int i = 1; i < savedRoute.size(); i++) {
            double segment = savedRoute.get(i - 1).distanceToAsDouble(savedRoute.get(i));
            traveled += segment;
            if (traveled >= progressMeters) {
                target.add(savedRoute.get(i));
            }
        }
    }

    private String alternateResultText(AlternativePathResult result) {
        return alternateResultText(result, null);
    }

    private String alternateResultText(AlternativePathResult result, RouteContextDescription context) {
        ReturnDecisionOptions options = returnDecisionOptions(currentAlternateJunction);
        String branch = result.getBranchDirection() != null ? result.getBranchDirection()
                : options != null ? options.getAlternateDirection() : "other";
        if (navigationMode() == NavigationMode.RETURN
                && (result.isReachesDestination() || result.isReconnectsToSavedRoute())) {
            String recommended = options != null ? options.getSavedDirection()
                    : alternativePathEvaluator.recommendedLabel(currentAlternateJunction, getActiveTravelRoute());
            String text = String.format(Locale.US,
                    "Alternative:\n%s\n\nTime to START:\nAbout %.0f minutes\nExtra time:\nAbout %.0f minutes\n\nSaved path:\n%s, about %.0f minutes\n\nRecommendation:\n%s",
                    branch.toUpperCase(Locale.US),
                    Math.max(1, result.getEstimatedMinutes()),
                    Math.max(0, result.getExtraMinutes()),
                    recommended.toUpperCase(Locale.US),
                    Math.max(1, result.getSavedRemainingDistanceMeters()
                            / AlternativePathEvaluator.DEFAULT_WALKING_SPEED_METERS_PER_SECOND / 60.0),
                    result.getExtraMinutes() <= 2.0 ? "Either path is reasonable." : "Stay on the saved path.");
            return text + "\n\nRoute context:\n" + contextBullets(context);
        }
        if (result.getStatus() == AlternativePathResult.Status.REACHES_DESTINATION) {
            return String.format(Locale.US,
                    "The %s path also reaches the destination. It takes about %.0f minutes and adds about %.0f minutes.",
                    branch, Math.max(1, result.getEstimatedMinutes()), Math.max(0, result.getExtraMinutes()));
        }
        if (result.getStatus() == AlternativePathResult.Status.RECONNECTS_TO_SAVED_ROUTE) {
            return String.format(Locale.US,
                    "The %s path reconnects to your saved route. It adds about %.0f minutes.",
                    branch, Math.max(0, result.getExtraMinutes()));
        }
        if (result.getStatus() == AlternativePathResult.Status.SAME_TIME) {
            return String.format(Locale.US,
                    "The %s path reconnects to your route and takes about the same amount of time.",
                    branch);
        }
        if (result.getStatus() == AlternativePathResult.Status.CONFIRMED_DEAD_END
                || result.getStatus() == AlternativePathResult.Status.DOES_NOT_CONNECT) {
            return String.format(Locale.US,
                    "The %s path is mapped as a dead end and does not provide a route to the start.",
                    branch);
        }
        if (result.getStatus() == AlternativePathResult.Status.NO_ROUTE_WITHIN_LIMIT) {
            return String.format(Locale.US,
                    "I could not find a reasonable walking route from the %s path back to the start within 45 minutes.", branch);
        }
        if (result.getStatus() == AlternativePathResult.Status.INSUFFICIENT_MAP_DATA) {
            return String.format(Locale.US,
                    "I cannot confirm where the %s path goes because the available map data is incomplete.", branch);
        }
        if (result.getStatus() == AlternativePathResult.Status.INSUFFICIENT_MAP_COVERAGE) {
            if ("offline or unavailable".equals(latestExpandedFetchResult)) {
                return "A larger map area is needed, but the device is offline.";
            }
            return "I cannot confirm the complete route because the available map data is incomplete.";
        }
        return String.format(Locale.US,
                "I cannot confirm where the %s path goes. Stay on the saved route.",
                branch);
    }

    private String contextBullets(RouteContextDescription context) {
        List<String> lines = routeContextExtractor.bulletLines(context);
        StringBuilder builder = new StringBuilder();
        for (String line : lines) {
            builder.append("- ").append(line).append("\n");
        }
        return builder.toString().trim();
    }

    private String spokenContextText(AlternativePathResult result, RouteContextDescription context) {
        ReturnDecisionOptions options = returnDecisionOptions(currentAlternateJunction);
        String branch = options != null ? options.getAlternateDirection()
                : result != null && result.getBranchDirection() != null ? result.getBranchDirection() : "alternate";
        double minutes = result != null ? Math.max(1, result.getEstimatedMinutes()) : 1;
        String summary = context != null && context.getSummaryText() != null
                ? context.getSummaryText()
                : "Detailed landmark information is unavailable for part of the route.";
        return String.format(Locale.US, "The %s path takes about %.0f minutes. It %s",
                branch, minutes, summary.substring(0, 1).toLowerCase(Locale.US) + summary.substring(1));
    }

    private void declineAlternateOffer() {
        TrailSpeakBus.speakUrgentlyLatest(currentJunctionQuestion != null
                ? currentJunctionQuestion : "Which way do you want to go?", null);
    }

    private void chooseSavedPath() {
        if (currentAlternatePassId == null) {
            return;
        }
        decisionPanelState.selectBranch("saved");
        returnDecisionTracker.select(currentAlternatePassId, navigationState.getLastRouteDistanceMeters());
        returnDecisionApproaching = false;
        lastReturnDecisionDistanceMeters = null;
        if (currentAlternatePassId != null) {
            alternateOfferStates.put(currentAlternatePassId, AlternativeOfferState.ANSWERED);
        }
        tripState = TripState.RETURN_TRAVELLING;
        speakSelectedBranchOnce(currentAlternatePassId, "Take the saved path.");
        if (isSimulationMode && simulationLocationProvider != null) {
            simulationPlaying = true;
            simulationLocationProvider.play();
        }
        hideAlternatePathCard();
    }

    private void markCurrentAlternatePassed(GuidanceResult result) {
        if (currentAlternatePassId == null) {
            return;
        }
        if (result == null || result.getNextDecisionPoint() == null || result.isJunctionPassed()
                || result.getRouteStatus() == RouteStatus.ARRIVED) {
            alternateOfferStates.put(currentAlternatePassId, AlternativeOfferState.PASSED);
            currentAlternatePassId = null;
        }
    }

    private void hideAlternatePathCard() {
        finishDecisionVoiceChoice();
        decisionPanelState.hide();
        if (layoutAlternatePath != null) {
            layoutAlternatePath.setVisibility(View.GONE);
        }
    }

    private void renderDecisionPanelMode(GuidanceResult result, ReturnDecisionOptions options) {
        if (layoutAlternatePath == null || layoutAlternateCompact == null || layoutAlternateExpanded == null) {
            return;
        }
        boolean minimized = decisionPanelState.isMinimized();
        layoutAlternateCompact.setVisibility(minimized ? View.VISIBLE : View.GONE);
        layoutAlternateExpanded.setVisibility(minimized ? View.GONE : View.VISIBLE);
        updateDecisionPanelHeight(minimized);
        if (minimized && textAlternateCompactDetails != null) {
            if (options == null) {
                options = returnDecisionOptions(currentAlternateJunction);
            }
            textAlternateCompactDetails.setText(String.format(Locale.US,
                    "%s · Recommended: %s",
                    compactDecisionDistance(result),
                    options != null ? options.getSavedDirection() : "--"));
        }
    }

    private void updateDecisionPanelHeight(boolean minimized) {
        View target = layoutAlternateExpanded != null ? layoutAlternateExpanded : layoutAlternatePath;
        ViewGroup.LayoutParams params = target.getLayoutParams();
        if (params == null) {
            return;
        }
        params.height = minimized
                ? ViewGroup.LayoutParams.WRAP_CONTENT
                : (int) (getResources().getDisplayMetrics().heightPixels * 0.45f);
        target.setLayoutParams(params);
    }

    private String compactDecisionDistance(GuidanceResult result) {
        if (lastReturnDecisionDistanceMeters != null) {
            return String.format(Locale.US, "%.0f m to junction", lastReturnDecisionDistanceMeters);
        }
        if (result != null && result.getDistanceToNextDecisionPointMeters() != null) {
            return String.format(Locale.US, "%.0f m to junction", result.getDistanceToNextDecisionPointMeters());
        }
        if (currentPosition != null && currentAlternateJunction != null) {
            double distance = currentPosition.distanceToAsDouble(new GeoPoint(
                    currentAlternateJunction.getLatitude(),
                    currentAlternateJunction.getLongitude()));
            return String.format(Locale.US, "%.0f m to junction", distance);
        }
        return "Distance: --";
    }

    private void resetAlternatePathOffers() {
        returnDecisionTracker.reset();
        returnDecisionApproaching = false;
        lastReturnDecisionDistanceMeters = null;
        decisionPanelState.reset();
        alternateOfferStates.clear();
        currentAlternatePassId = null;
        lastDecisionQuestionPassId = null;
        lastDecisionOptionsPassId = null;
        lastDecisionSelectionPassId = null;
        currentAlternateJunction = null;
        currentAlternateBranch = null;
        currentJunctionQuestion = null;
        currentAlternateContextDescription = null;
        currentAlternateSpokenDescription = null;
        latestSemanticContextCacheStatus = "--";
        alternateSearchGeneration++;
        latestAlternateDiagnostics = "Alternate path: not offered";
        hideAlternatePathCard();
    }

    private String alternateCacheKey(DecisionPoint junction, Branch branch) {
        return String.format(Locale.US, "%s:%s:%s:%s",
                activeRouteId,
                passId(junction),
                branch != null ? branch.getNodeId() : "none",
                navigationMode() + ":osm" + activeOsmExpansionLevel);
    }

    private String alternateContextCacheKey(String passId, Branch branch, AlternativePathResult result) {
        return String.format(Locale.US, "%s:%s:%s:ctx:v%d:n%d",
                activeRouteId,
                passId != null ? passId : "none",
                branch != null ? branch.getNodeId() : result != null ? result.getStartNodeId() : "none",
                OsmCacheManager.CACHE_VERSION,
                result != null ? result.getGraphNodeCount() : 0);
    }

    private String diagnosticsForAlternate(String passId, Branch branch, AlternativePathResult result, String reason) {
        ReturnDecisionOptions options = returnDecisionOptions(currentAlternateJunction);
        return String.format(Locale.US,
                "Alternate path\nJunction pass ID: %s\nNavigation mode: %s\nTarget: START\nSaved branch ID: %s\nAlternate branch ID: %s\nIncoming bearing: %s\nSaved outgoing bearing: %s\nSigned angle: %s\nSaved direction: %s\nAlternate direction: %s\nUI recommendation: %s\nVoice recommendation: %s\nSelected alternate branch: %s\nForced first edge: %s -> %s\nPath search started: yes\nOriginal cache bounds: %s\nExpansion level: %d\nExpansion attempt count: %d\nExpanded fetch result: %s\nGraph nodes before expansion: %d\nGraph nodes after expansion: %d\nGraph node count: %d\nExplored node count: %d\nTerminal node IDs: %s\nNearest boundary distance: %s\nCache-boundary detected: %s\nStart node: %s\nTarget node: %s\nReconnect node: %s\nSaved remaining distance: %s\nAlternate route distance: %s\nExtra distance: %s\nAlternate total minutes: %s\nExtra minutes: %s\nSearch limit reached: %s\nFinal result status: %s\nFailure reason: %s\n\nRoute context\nSemantic context cache present: %s\nContext bounding box: %s\nSemantic feature count: %d\nMatched feature count: %d\nIgnored feature count: %d\nSelected features:\n%s\nSummary text: %s\nData coverage status: %s",
                passId,
                navigationMode(),
                options != null ? options.getSavedBranchId() : "--",
                options != null ? options.getAlternateBranchId() : "--",
                options != null ? String.format(Locale.US, "%.0f°", options.getIncomingBearing()) : "--",
                options != null ? String.format(Locale.US, "%.0f°", options.getSavedBearing()) : "--",
                options != null ? String.format(Locale.US, "%.0f°", options.getSignedAngle()) : "--",
                options != null ? options.getSavedDirection() : "--",
                options != null ? options.getAlternateDirection() : "--",
                options != null ? options.getRecommendationText() : "--",
                currentJunctionQuestion != null ? currentJunctionQuestion : "--",
                branch != null ? alternativePathEvaluator.branchLabel(branch) : result.getBranchDirection(),
                result.getStartNodeId(),
                branch != null ? branch.getNodeId() : "--",
                formatBounds(activeOsmCacheBounds),
                activeOsmExpansionLevel,
                alternateExpansionAttemptCount,
                latestExpandedFetchResult,
                alternateGraphNodesBeforeExpansion,
                alternateGraphNodesAfterExpansion,
                result.getGraphNodeCount(),
                result.getExploredNodeCount(),
                result.getTerminalNodeIds().isEmpty() ? "--" : result.getTerminalNodeIds(),
                Double.isNaN(result.getNearestBoundaryDistanceMeters()) ? "--" : String.format(Locale.US, "%.1f m", result.getNearestBoundaryDistanceMeters()),
                result.getStatus() == AlternativePathResult.Status.INSUFFICIENT_MAP_COVERAGE ? "yes" : "no",
                result.getStartNodeId(),
                result.getDestinationNodeId(),
                result.getReconnectNodeId() != null ? result.getReconnectNodeId() : "--",
                formatMeters(result.getSavedRemainingDistanceMeters()),
                formatMeters(result.getTotalDistanceMeters()),
                formatMeters(result.getExtraDistanceMeters()),
                Double.isNaN(result.getEstimatedMinutes()) ? "--" : String.format(Locale.US, "%.1f", result.getEstimatedMinutes()),
                Double.isNaN(result.getExtraMinutes()) ? "--" : String.format(Locale.US, "%.1f", result.getExtraMinutes()),
                result.isSearchLimitReached() ? "yes" : "no",
                result.getStatus(),
                reason != null ? reason : "--",
                "present".equals(latestSemanticContextCacheStatus) ? "yes" : "no",
                currentAlternateContextDescription != null ? formatBounds(currentAlternateContextDescription.getContextBounds()) : "--",
                currentAlternateContextDescription != null ? currentAlternateContextDescription.getSemanticFeatureCount() : 0,
                currentAlternateContextDescription != null ? currentAlternateContextDescription.getMatchedFeatureCount() : 0,
                currentAlternateContextDescription != null ? currentAlternateContextDescription.getIgnoredFeatureCount() : 0,
                routeContextDiagnostics(currentAlternateContextDescription),
                currentAlternateContextDescription != null ? currentAlternateContextDescription.getSummaryText() : "--",
                currentAlternateContextDescription != null ? currentAlternateContextDescription.getDataCoverageStatus() : "--");
    }

    private String routeContextDiagnostics(RouteContextDescription context) {
        if (context == null || context.getFeatures().isEmpty()) {
            return "--";
        }
        StringBuilder builder = new StringBuilder();
        for (RouteContextFeature feature : context.getFeatures()) {
            builder.append(String.format(Locale.US,
                    "- %s type=%s name=%s relation=%s distance=%s progress=%.1f m\n",
                    feature.getFeatureId(),
                    feature.getFeatureType(),
                    feature.getName() != null ? feature.getName() : "--",
                    feature.getRelationToRoute(),
                    formatMeters(feature.getNearestDistanceMeters()),
                    feature.getStartProgressMeters()));
        }
        return builder.toString().trim();
    }

    private String formatBounds(RouteBoundingBox bounds) {
        if (bounds == null) {
            return "--";
        }
        return String.format(Locale.US, "N %.6f S %.6f E %.6f W %.6f",
                bounds.getNorth(), bounds.getSouth(), bounds.getEast(), bounds.getWest());
    }

    private String formatMeters(double meters) {
        return Double.isNaN(meters) ? "--" : String.format(Locale.US, "%.1f m", meters);
    }

    private String mainInstructionText(GuidanceResult result) {
        if (result == null) {
            return "ON ROUTE";
        }
        String instruction = result.getInstruction();
        if (result.getRouteStatus() == RouteStatus.ARRIVED) {
            return arrivalMessage();
        }
        ReturnDecisionOptions options = returnDecisionOptions(result.getNextDecisionPoint());
        if (navigationMode() == NavigationMode.RETURN && options != null
                && result.getRouteStatus() == RouteStatus.ON_ROUTE && !result.isJunctionPassed()
                && result.getDistanceToNextDecisionPointMeters() != null
                && result.getDistanceToNextDecisionPointMeters() <= result.getDirectionThresholdMeters()) {
            return directionInstructionText(options.getSavedDirection());
        }
        if (instruction == null || instruction.isEmpty()) {
            return result.getRouteStatus() == RouteStatus.ON_ROUTE ? "ON ROUTE" : result.getRouteStatus().name();
        }
        String lower = instruction.toLowerCase(Locale.US);
        if (lower.contains("stay left")) {
            return "STAY LEFT";
        }
        if (lower.contains("stay right")) {
            return "STAY RIGHT";
        }
        if (lower.contains("turn left")) {
            return "TURN LEFT";
        }
        if (lower.contains("turn right")) {
            return "TURN RIGHT";
        }
        if (lower.contains("continue straight")) {
            return "CONTINUE STRAIGHT";
        }
        return instruction;
    }

    private String directionInstructionText(String direction) {
        if ("left".equals(direction)) {
            return "STAY LEFT";
        }
        if ("right".equals(direction)) {
            return "STAY RIGHT";
        }
        return "CONTINUE STRAIGHT";
    }

    private ReturnDecisionOptions returnDecisionOptions(DecisionPoint junction) {
        return alternativePathEvaluator.returnDecisionOptions(junction, getActiveTravelRoute());
    }

    private Branch branchById(DecisionPoint junction, String branchId) {
        if (junction == null || branchId == null || junction.getBranches() == null) {
            return null;
        }
        for (Branch branch : junction.getBranches()) {
            if (branch != null && branchId.equals(branch.getNodeId())) {
                return branch;
            }
        }
        return null;
    }

    private void showDiagnosticsDialog() {
        if (buttonDiagnostics != null) {
            buttonDiagnostics.setText("Hide diagnostics");
        }
        TextView diagnosticsView = new TextView(this);
        diagnosticsView.setText(latestDiagnosticsText);
        diagnosticsView.setTextIsSelectable(true);
        diagnosticsView.setPadding(24, 24, 24, 24);
        diagnosticsView.setTextSize(12f);

        android.widget.ScrollView scrollView = new android.widget.ScrollView(this);
        scrollView.addView(diagnosticsView);

        new AlertDialog.Builder(this)
                .setTitle("Diagnostics")
                .setView(scrollView)
                .setPositiveButton("Hide diagnostics", null)
                .setOnDismissListener(dialog -> {
                    if (buttonDiagnostics != null) {
                        buttonDiagnostics.setText("Show diagnostics");
                    }
                })
                .show();
    }

    private String navigationDiagnosticsText(GuidanceResult result, NavigationLocation location) {
        List<GeoPoint> route = getActiveTravelRoute();
        DecisionPoint nextDecisionPoint = result != null ? result.getNextDecisionPoint() : null;
        ReturnDecisionOptions options = returnDecisionOptions(nextDecisionPoint);
        double totalDistance = DeveloperRouteStorage.routeDistanceMeters(route);
        double remaining = result != null && !Double.isNaN(result.getRouteProgressMeters())
                ? Math.max(0, totalDistance - result.getRouteProgressMeters())
                : Double.NaN;
        GeoPoint endpoint = arrivalEndpoint(route);
        double endpointDistance = endpoint != null && location != null
                ? location.toGeoPoint().distanceToAsDouble(endpoint)
                : Double.NaN;
        String arrivalReason = result != null && result.getRouteStatus() == RouteStatus.ARRIVED
                ? String.format(Locale.US, "remaining %.1f m, endpoint %.1f m", remaining, endpointDistance)
                : "not arrived";
        return String.format(Locale.US,
                "Provider: %s\nGPS accuracy: %s\nTrip state: %s\nDistance to route: %s\nRoute progress: %s\nDistance to next decision point: %s\nSelected return branch: %s\n\nSimulation cycle ID: %d\nNavigation mode: %s\nCurrent route direction: %s\nArrival target: %s\nDistance remaining: %s\nCurrent endpoint distance: %s\nArrival reason: %s\n\n%s\n\n%s\nProgress: %.0f m\nDetected junction type: %s\nUnique branch count: %s\nSaved branch ID: %s\nAlternate branch ID: %s\nIncoming bearing: %s\nSaved outgoing bearing: %s\nSigned angle: %s\nSaved direction: %s\nAlternate direction: %s\nUI recommendation: %s\nVoice recommendation: %s\nDirection consistency: %s\nDistance: %s\nRecommended: %s\nWarning spoken: %s\nDirection spoken: %s\nJunction passed: %s\nSimulation paused: %s\nLast TTS delay: %s\nSuppression: %s",
                location != null && location.isSimulated() ? "SIMULATION" : "REAL_GPS",
                location != null && !Float.isNaN(location.getAccuracyMeters())
                        ? String.format(Locale.US, "%.1f m", location.getAccuracyMeters()) : "--",
                tripState,
                result != null && !Double.isNaN(result.getDistanceToRouteMeters())
                        ? String.format(Locale.US, "%.1f m", result.getDistanceToRouteMeters()) : "--",
                result != null && !Double.isNaN(result.getRouteProgressMeters())
                        ? String.format(Locale.US, "%.1f m", result.getRouteProgressMeters()) : "--",
                result != null && result.getDistanceToNextDecisionPointMeters() != null
                        ? String.format(Locale.US, "%.1f m", result.getDistanceToNextDecisionPointMeters()) : "--",
                options != null ? options.getSavedDirection() : "--",
                simulationCycleId,
                navigationMode(),
                currentRouteDirection(),
                arrivalTarget(),
                Double.isNaN(remaining) ? "--" : String.format(Locale.US, "%.1f m", remaining),
                Double.isNaN(endpointDistance) ? "--" : String.format(Locale.US, "%.1f m", endpointDistance),
                arrivalReason,
                result != null && result.getDebugSummary() != null ? result.getDebugSummary() : "Navigation diagnostics",
                latestAlternateDiagnostics,
                result != null ? result.getRouteProgressMeters() : Double.NaN,
                nextDecisionPoint != null ? nextDecisionPoint.getJunctionType() : "--",
                nextDecisionPoint != null && nextDecisionPoint.getBranches() != null
                        ? nextDecisionPoint.getBranches().size() : "--",
                options != null ? options.getSavedBranchId() : "--",
                options != null ? options.getAlternateBranchId() : "--",
                options != null ? String.format(Locale.US, "%.0f°", options.getIncomingBearing()) : "--",
                options != null ? String.format(Locale.US, "%.0f°", options.getSavedBearing()) : "--",
                options != null ? String.format(Locale.US, "%.0f°", options.getSignedAngle()) : "--",
                options != null ? options.getSavedDirection() : "--",
                options != null ? options.getAlternateDirection() : "--",
                options != null ? options.getRecommendationText() : "--",
                currentJunctionQuestion != null ? currentJunctionQuestion : "--",
                directionConsistency(result, options),
                result != null && result.getDistanceToNextDecisionPointMeters() != null ? String.format(Locale.US, "%.0f m", result.getDistanceToNextDecisionPointMeters()) : "--",
                result != null && result.getInstruction() != null ? result.getInstruction() : "--",
                result != null && result.isWarningAlreadySpoken() ? "yes" : "no",
                result != null && result.isDirectionAlreadySpoken() ? "yes" : "no",
                result != null && result.isJunctionPassed() ? "yes" : "no",
                simulationLocationProvider != null && !simulationPlaying ? "yes" : "no",
                lastTtsDelayMillis >= 0 ? lastTtsDelayMillis + " ms" : "--",
                result != null && result.getSuppressionReason() != null ? result.getSuppressionReason() : "--");
    }

    private String directionConsistency(GuidanceResult result, ReturnDecisionOptions options) {
        if (result == null || options == null) {
            return "--";
        }
        String saved = options.getSavedDirection();
        String main = mainInstructionText(result).toLowerCase(Locale.US);
        boolean mainMatches = main.contains(saved);
        boolean voiceMatches = currentJunctionQuestion == null || currentJunctionQuestion.toLowerCase(Locale.US).contains(saved);
        return mainMatches && voiceMatches ? "PASS" : "FAIL";
    }

    private String travelDirectionLabel() {
        if (navigationMode() == NavigationMode.RETURN) {
            return "RETURNING TO START";
        }
        if (isSimulationMode) {
            return "TRAVELLING TO DESTINATION";
        }
        return "Outbound: START → DESTINATION";
    }

    private NavigationMode navigationMode() {
        return tripState.getNavigationMode();
    }

    private boolean isReturnMode() {
        return tripState.isReturn();
    }

    private String currentRouteDirection() {
        return navigationMode() == NavigationMode.RETURN ? "DESTINATION → START" : "START → DESTINATION";
    }

    private String arrivalTarget() {
        return navigationMode() == NavigationMode.RETURN ? "START" : "DESTINATION";
    }

    private String arrivalMessage() {
        return navigationMode() == NavigationMode.RETURN
                ? "You returned to the start."
                : "You reached the destination.";
    }

    private String navigationPausedDiagnosticsText(NavigationLocation location) {
        return String.format(Locale.US,
                "Provider: %s\nGPS accuracy: %s\nTrip state: %s\nDistance to route: paused\nRoute progress: paused\nDistance to next decision point: paused\nSelected return branch: %s\n\nGuidance is paused at a decision point.",
                location != null && location.isSimulated() ? "SIMULATION" : "REAL_GPS",
                location != null && !Float.isNaN(location.getAccuracyMeters())
                        ? String.format(Locale.US, "%.1f m", location.getAccuracyMeters()) : "--",
                tripState,
                currentAlternateJunction != null && returnDecisionOptions(currentAlternateJunction) != null
                        ? returnDecisionOptions(currentAlternateJunction).getSavedDirection() : "--");
    }

    private String passId(DecisionPoint point) {
        if (point == null) {
            return "none";
        }
        if (point.getPassId() != null && !point.getPassId().isEmpty()) {
            return point.getPassId();
        }
        return point.getId() != null ? point.getId() : String.valueOf(point.getDistanceAlongRouteMeters());
    }

    private GeoPoint arrivalEndpoint(List<GeoPoint> travelRoute) {
        if (travelRoute == null || travelRoute.isEmpty()) {
            return null;
        }
        return travelRoute.get(travelRoute.size() - 1);
    }

    private void updateStraightGuidanceReset(GuidanceResult result) {
        if (result == null) {
            return;
        }
        if (result.getRouteStatus() == RouteStatus.OFF_ROUTE) {
            wasOffRoute = true;
            return;
        }
        if (wasOffRoute && result.getRouteStatus() == RouteStatus.ON_ROUTE) {
            wasOffRoute = false;
            straightGuidanceTracker.seed(result.getRouteProgressMeters());
        }
    }

    private void maybeSpeakPeriodicStraightGuidance(GuidanceResult result, NavigationLocation location) {
        if (tripState != TripState.RETURN_TRAVELLING || result == null || result.getSpeechText() != null) {
            String reason = tripState != TripState.RETURN_TRAVELLING
                    ? "trip state " + tripState : "higher priority guidance";
            logStraightGuidanceDecision(result, location, false, reason);
            logRealGuidance(result, location, false, reason, null, false);
            return;
        }

        double progress = result.getRouteProgressMeters();
        boolean pendingDecision = returnDecisionTracker.suppressesStraightGuidance();
        boolean onRoute = result.getRouteStatus() == RouteStatus.ON_ROUTE;
        boolean poorGps = isPoorGpsForStraightGuidance(location);
        long now = location != null ? location.getTimestampMillis() : System.currentTimeMillis();
        boolean eligible = straightGuidanceTracker.shouldPrompt(progress, pendingDecision, onRoute, poorGps, now);
        if (!eligible) {
            String reason = straightSuppressionReason(progress, pendingDecision, onRoute, poorGps);
            logStraightGuidanceDecision(result, location, false, reason);
            logRealGuidance(result, location, false, reason, null, false);
            return;
        }

        double crossedMilestone = straightGuidanceTracker.getNextPromptProgressMetres();
        String text = straightGuidanceText(result);
        Log.d(VOICE_TAG, String.format(Locale.US,
                "SPEECH_EVENT eventId=straight_%.0fm alreadySpoken=false text=%s", crossedMilestone, text));
        logRealGuidance(result, location, true, null,
                String.format(Locale.US, "straight_%.0f", crossedMilestone), true);
        straightGuidanceTracker.markPrompted(now);
        TrailSpeakBus.speak(text);
        lastSpokenGuidance = text;
        logStraightGuidanceDecision(result, location, true, text);
        Log.d(VOICE_TAG, String.format(Locale.US,
                "STRAIGHT_PROGRESS progress=%.1f nextMilestone=%.1f crossed=true cooldownReady=true decisionState=%s speech=true",
                straightGuidanceTracker.getMaxConfirmedProgressMetres(), straightGuidanceTracker.getNextPromptProgressMetres(),
                returnDecisionTracker.getState()));
    }

    private void logRealGuidance(GuidanceResult result, NavigationLocation location, boolean eligible,
                                 String suppressionReason, String eventId, boolean speakRequested) {
        if (location == null || location.isSimulated()) return;
        List<GeoPoint> route = getActiveTravelRoute();
        NavigationEngine.SnapResult raw = navigationEngine.snapToRoute(location.toGeoPoint(), route);
        Log.d(VOICE_TAG, String.format(Locale.US,
                "REAL_GUIDANCE lat=%.7f lon=%.7f accuracy=%.1f routeId=%s routePoints=%d snappedSegment=%d rawProgress=%.1f monotonicProgress=%.1f lastStraight=%.1f nextStraight=%.1f eligible=%s decisionState=%s guidance=%s eventId=%s speakRequested=%s speechSuppressed=%s suppression=%s text=%s",
                location.getLatitude(), location.getLongitude(), location.getAccuracyMeters(), activeRouteId,
                route.size(), raw.routeIndex, raw.routeDistanceMeters,
                result != null ? result.getRouteProgressMeters() : Double.NaN,
                straightGuidanceTracker.getLastPromptProgressMetres(),
                straightGuidanceTracker.getNextPromptProgressMetres(), eligible,
                returnDecisionTracker.getState(), eligible ? "PERIODIC_STRAIGHT" : "SILENT",
                eventId != null ? eventId : "--", speakRequested, !speakRequested,
                suppressionReason != null ? suppressionReason : "--",
                eligible ? StraightGuidanceTracker.STRAIGHT_TEXT : "--"));
    }

    private String straightSuppressionReason(double progress, boolean pendingDecision, boolean onRoute, boolean poorGps) {
        if (Double.isNaN(progress)) {
            return "missing route progress";
        }
        if (returnDecisionTracker.suppressesStraightGuidance()) {
            return returnDecisionTracker.getState().name();
        }
        if (!onRoute) {
            return "not on route";
        }
        if (poorGps) {
            return "poor GPS accuracy";
        }
        return "delta below interval";
    }

    private void logStraightGuidanceDecision(GuidanceResult result, NavigationLocation location, boolean eligible, String reasonOrSpeech) {
        double progress = result != null ? result.getRouteProgressMeters() : Double.NaN;
        double last = straightGuidanceTracker.getLastPromptProgressMetres();
        double delta = straightGuidanceTracker.deltaProgressMetres(progress);
        Log.d(VOICE_TAG, String.format(Locale.US,
                "RETURN_GUIDANCE provider=%s state=%s progress=%.1f lastPrompt=%.1f delta=%.1f interval=%.1f eligible=%s speech=%s suppression=%s",
                location != null && location.isSimulated() ? "SIMULATION" : "REAL_GPS",
                tripState,
                progress,
                last,
                delta,
                straightGuidanceTracker.getIntervalMetres(),
                eligible,
                eligible ? reasonOrSpeech : "--",
                eligible ? "--" : reasonOrSpeech));
    }

    private void speakSelectedBranchOnce(String passId, String text) {
        if (passId == null || passId.equals(lastDecisionSelectionPassId)) {
            return;
        }
        lastDecisionSelectionPassId = passId;
        Log.d(VOICE_TAG, "DECISION_TRANSITION id=" + passId + " to=SELECTED");
        Log.d(VOICE_TAG, "SPEECH_EVENT eventId=" + passId + "_selection alreadySpoken=false text=" + text);
        TrailSpeakBus.speakUrgentlyLatest(text, null);
    }

    private boolean isPoorGpsForStraightGuidance(NavigationLocation location) {
        return location != null && !location.isSimulated()
                && !Float.isNaN(location.getAccuracyMeters())
                && location.getAccuracyMeters() > NavigationEngine.PRECISE_GUIDANCE_MAX_ACCURACY_METERS;
    }

    private String straightGuidanceText(GuidanceResult result) {
        return StraightGuidanceTracker.STRAIGHT_TEXT;
    }

    private void resetStraightGuidanceProgress() {
        straightGuidanceTracker.reset();
    }

    private void speakNavigationInstruction(GuidanceResult result) {
        DecisionPoint point = result.getNextDecisionPoint();
        if (point != null && result.getRouteProgressMeters() >= point.getDistanceAlongRouteMeters() - NavigationEngine.JUNCTION_PASSED_MARGIN_METERS) {
            logVoiceRequest(result, "suppressed before TTS: junction passed", -1L);
            return;
        }
        maybePauseSimulationForSpeech(result);
        long requestedAt = TrailSpeakBus.speakLatest(result.getSpeechText(), (text, requestTime, startTime) -> {
            lastTtsDelayMillis = Math.max(0, startTime - requestTime);
            Log.d(VOICE_TAG, String.format(Locale.US,
                    "ttsStart=%d ttsDelay=%d finalText=%s",
                    startTime,
                    lastTtsDelayMillis,
                    text));
        });
        logVoiceRequest(result, "requested", requestedAt);
        lastSpokenGuidance = result.getSpeechText();
    }

    private void maybePauseSimulationForSpeech(GuidanceResult result) {
        if (!isSimulationMode || simulationLocationProvider == null || checkPauseForSpeech == null
                || !checkPauseForSpeech.isChecked() || !"direction".equals(result.getSpeechKind())) {
            return;
        }
        simulationLocationProvider.pause();
        mainHandler.postDelayed(() -> {
            if (isSimulationMode && simulationPlaying && simulationLocationProvider != null) {
                simulationLocationProvider.play();
            }
        }, SIMULATION_SPEECH_PAUSE_MS);
    }

    private void logVoiceRequest(GuidanceResult result, String reason, long requestedAt) {
        DecisionPoint point = result.getNextDecisionPoint();
        Log.d(VOICE_TAG, String.format(Locale.US,
                "progress=%.1f junction=%.1f distance=%.1f accuracy=-- warningThreshold=%.1f directionThreshold=%.1f instructionCreated=%d ttsRequest=%d ttsStart=-- passed=%s suppression=%s finalText=%s",
                result.getRouteProgressMeters(),
                point != null ? point.getDistanceAlongRouteMeters() : Double.NaN,
                result.getDistanceToNextDecisionPointMeters() != null ? result.getDistanceToNextDecisionPointMeters() : Double.NaN,
                result.getWarningThresholdMeters(),
                result.getDirectionThresholdMeters(),
                System.currentTimeMillis(),
                requestedAt,
                result.isJunctionPassed(),
                reason,
                result.getSpeechText() != null ? result.getSpeechText() : "--"));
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
        if (isSimulationMode && simulationTravelRoute.size() > 1) {
            return new ArrayList<>(simulationTravelRoute);
        }
        if (isReturnMode() && activeReturnRoute.size() > 1) {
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
        wasOffRoute = false;
        resetStraightGuidanceProgress();
        resetAlternatePathOffers();
    }

    private void resetNavigationState() {
        navigationState = new NavigationState();
        wasOffRoute = false;
        resetStraightGuidanceProgress();
        resetAlternatePathOffers();
    }

    private void announceNavigationArrival() {
        if (hasAnnouncedArrival) {
            return;
        }
        hasAnnouncedArrival = true;
        returnRouteIndex = 0;
        String message = arrivalMessage();
        if (textRouteGuide != null) {
            textRouteGuide.setText(message);
        }
        if (textCalibrationStatus != null) {
            textCalibrationStatus.setText(message);
        }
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
        tripState = TripState.OUTBOUND_TRAVELLING;
        activeDecisionPoints.clear();
        updatePathOnMap();
        if (textRouteGuide != null) {
            textRouteGuide.setText("Route guide: --");
        }
        Toast.makeText(this, "Tracking reset", Toast.LENGTH_SHORT).show();
    }

    private void centerOnCurrentPosition() {
        if (isSimulationMode && !pathPoints.isEmpty()) {
            fitRouteOnMap(pathPoints);
            return;
        }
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
        if (!isReturnMode() && imageDirectionArrow != null) {
            imageDirectionArrow.setRotation(heading);
        }

        if (isTracking) {
            textSteps.setText(String.format(Locale.getDefault(), "Steps: %d", deadReckoningEngine.getStepCount()));
            textDistance.setText(String.format(Locale.getDefault(), "Distance: %.2f m", deadReckoningEngine.getDistance()));

            if (!isReturnMode()) {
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
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putString(STATE_DECISION_PASS_ID, decisionPanelState.getPendingPassId());
        outState.putBoolean(STATE_DECISION_MINIMIZED, decisionPanelState.isMinimized());
        outState.putString(STATE_DECISION_SELECTED_BRANCH, decisionPanelState.getSelectedBranchId());
    }

    @Override
    protected void onResume() {
        super.onResume();
        mapView.onResume();
        if (!isSimulationMode && (!isViewMode || isReturnMode())) {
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
        finishDecisionVoiceChoice();
        super.onPause();
        mapView.onPause();
        sensorManager.unregisterListener(this);
        stopLocationUpdates();
    }

    @Override
    protected void onDestroy() {
        finishDecisionVoiceChoice();
        try {
            unregisterReceiver(glassesDecisionChoiceReceiver);
        } catch (IllegalArgumentException ignored) {
        }
        if (decisionSpeechRecognizer != null) {
            decisionSpeechRecognizer.destroy();
            decisionSpeechRecognizer = null;
        }
        alternatePathExecutor.shutdownNow();
        super.onDestroy();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == LOCATION_PERMISSION_REQUEST) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                enableLocationOverlayIfNeeded();
                startLocationUpdates();
                if (isReturnMode() && !isSimulationMode) {
                    registerSensors();
                }
            } else if (isReturnMode() || autoReturnMode) {
                Toast.makeText(this, R.string.location_required_for_return, Toast.LENGTH_LONG).show();
            }
        } else if (requestCode == DECISION_VOICE_PERMISSION_REQUEST
                && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED
                && returnDecisionTracker.hasPendingDecision()) {
            startDecisionVoiceChoice();
        }
    }
}
