package nisargpatel.deadreckoning.trail;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.os.Build;
import android.os.IBinder;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;

import org.osmdroid.util.GeoPoint;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import nisargpatel.deadreckoning.R;
import nisargpatel.deadreckoning.activity.MainContainerActivity;
import nisargpatel.deadreckoning.activity.MainNavigationActivity;
import nisargpatel.deadreckoning.model.Trip;
import nisargpatel.deadreckoning.sensor.DeadReckoningEngine;
import nisargpatel.deadreckoning.sensor.PreciseHeadingEstimator;
import nisargpatel.deadreckoning.storage.TripStorage;
import nisargpatel.deadreckoning.util.GeoPathUtils;

/**
 * Background trail recorder for voice commands while the phone stays in a pocket.
 */
public class TrailRecordingService extends Service implements SensorEventListener {

    public static final String ACTION_ENSURE = "nisargpatel.deadreckoning.trail.ENSURE";
    public static final String ACTION_START = "nisargpatel.deadreckoning.trail.START";
    public static final String ACTION_STOP = "nisargpatel.deadreckoning.trail.STOP";
    public static final String ACTION_NAVIGATE_BACK = "nisargpatel.deadreckoning.trail.NAVIGATE_BACK";

    private static final String CHANNEL_ID = "trail_recording";
    private static final int NOTIFICATION_ID = 4101;
    private static final String PREFS = "TrailRecordingService";
    private static final String KEY_RECORDING = "recording";

    private FusedLocationProviderClient fusedLocationClient;
    private LocationCallback locationCallback;
    private SensorManager sensorManager;
    private Sensor sensorGravity;
    private Sensor sensorMagnetic;
    private Sensor sensorLinearAcceleration;

    private DeadReckoningEngine deadReckoningEngine;
    private PreciseHeadingEstimator headingEstimator;
    private TripStorage tripStorage;

    private final List<GeoPoint> pathPoints = new ArrayList<>();
    private GeoPoint lastGpsPoint;
    private boolean recording;

    public static boolean isRecording(Context context) {
        return context.getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(KEY_RECORDING, false);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        tripStorage = new TripStorage(this);
        deadReckoningEngine = new DeadReckoningEngine();
        headingEstimator = new PreciseHeadingEstimator();
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this);
        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        sensorGravity = sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY);
        sensorMagnetic = sensorManager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD);
        sensorLinearAcceleration = sensorManager.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION);
        createNotificationChannel();
        locationCallback = new LocationCallback() {
            @Override
            public void onLocationResult(LocationResult locationResult) {
                if (locationResult == null || !recording) {
                    return;
                }
                Location location = locationResult.getLastLocation();
                if (location != null) {
                    handleLocation(location);
                }
            }
        };
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent != null ? intent.getAction() : ACTION_ENSURE;
        if (action == null) {
            action = ACTION_ENSURE;
        }

        switch (action) {
            case ACTION_START:
                startForegroundCompat(buildNotification(getString(R.string.trail_voice_recording)));
                startRecording();
                break;
            case ACTION_STOP:
                startForegroundCompat(buildNotification(getString(R.string.trail_voice_ready)));
                stopRecording(true);
                break;
            case ACTION_NAVIGATE_BACK:
                startForegroundCompat(buildNotification(getString(R.string.trail_voice_ready)));
                if (recording) {
                    stopRecording(true);
                }
                openNavigateBack();
                break;
            case ACTION_ENSURE:
            default:
                startForegroundCompat(buildNotification(getString(R.string.trail_voice_ready)));
                break;
        }
        return START_STICKY;
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        if (recording) {
            stopRecording(false);
        }
        stopLocationUpdates();
        unregisterSensors();
        super.onDestroy();
    }

    private void startRecording() {
        if (recording) {
            return;
        }
        if (!hasLocationPermission()) {
            toast(R.string.trail_voice_location_required);
            return;
        }

        recording = true;
        setRecordingFlag(true);
        pathPoints.clear();
        lastGpsPoint = null;
        deadReckoningEngine.start();
        registerSensors();
        startLocationUpdates();
        updateNotification(getString(R.string.trail_voice_recording));
        speakConfirmation(R.string.trail_speech_started);
        toast(R.string.trail_voice_started);
    }

    private void stopRecording(boolean saveTrip) {
        if (!recording && !saveTrip) {
            return;
        }

        recording = false;
        setRecordingFlag(false);
        deadReckoningEngine.stop();
        stopLocationUpdates();
        unregisterSensors();

        if (saveTrip) {
            Trip trip = buildSavedTrip();
            if (trip != null) {
                tripStorage.saveTrip(trip);
                speakConfirmation(R.string.trail_speech_saved);
                toast(R.string.trail_voice_saved);
            } else {
                toast(R.string.trail_voice_nothing_saved);
            }
        }

        updateNotification(getString(R.string.trail_voice_ready));
    }

    private void openNavigateBack() {
        Trip trip = tripStorage.getLatestTrip();
        if (trip == null || !trip.hasNavigableRoute()) {
            speakConfirmation(R.string.trail_speech_no_route);
            toast(R.string.no_saved_route);
            return;
        }

        Intent intent = new Intent(this, MainNavigationActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        intent.putExtra("trip_id", trip.getId());
        intent.putExtra("view_mode", true);
        intent.putExtra("auto_return_mode", true);
        startActivity(intent);
        toast(R.string.return_navigation_started);
    }

    private Trip buildSavedTrip() {
        List<GeoPoint> recordedPath = new ArrayList<>();
        GeoPathUtils.appendUniquePoints(recordedPath, pathPoints);
        if (recordedPath.size() < 2) {
            return null;
        }

        Trip trip = new Trip("Trail " + System.currentTimeMillis());
        trip.setPathPoints(new ArrayList<>(recordedPath));
        trip.setTotalSteps(deadReckoningEngine.getStepCount());
        trip.finish();
        return trip;
    }

    private void handleLocation(Location location) {
        float accuracy = location.getAccuracy();
        GeoPoint gpsPoint = new GeoPoint(location.getLatitude(), location.getLongitude());
        deadReckoningEngine.calibrateWithGPS(location);

        boolean useGps = accuracy < 15;
        if (useGps) {
            if (lastGpsPoint == null) {
                pathPoints.add(gpsPoint);
            } else {
                double distance = GeoPathUtils.distanceBetween(lastGpsPoint, gpsPoint);
                if (distance > 1.0) {
                    pathPoints.add(gpsPoint);
                }
            }
            lastGpsPoint = gpsPoint;
        }

        updateNotification(String.format(Locale.US, "%s · %d pts",
                getString(R.string.trail_voice_recording), pathPoints.size()));
    }

    @SuppressLint("MissingPermission")
    private void startLocationUpdates() {
        if (!hasLocationPermission()) {
            return;
        }
        LocationRequest request = new LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 2000L)
                .setMinUpdateIntervalMillis(1000L)
                .build();
        fusedLocationClient.requestLocationUpdates(request, locationCallback, getMainLooper());
    }

    private void stopLocationUpdates() {
        fusedLocationClient.removeLocationUpdates(locationCallback);
    }

    private void registerSensors() {
        if (sensorGravity != null) {
            sensorManager.registerListener(this, sensorGravity, SensorManager.SENSOR_DELAY_GAME);
        }
        if (sensorMagnetic != null) {
            sensorManager.registerListener(this, sensorMagnetic, SensorManager.SENSOR_DELAY_GAME);
        }
        if (sensorLinearAcceleration != null) {
            sensorManager.registerListener(this, sensorLinearAcceleration, SensorManager.SENSOR_DELAY_GAME);
        }
    }

    private void unregisterSensors() {
        sensorManager.unregisterListener(this);
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (!recording) {
            return;
        }
        float[] values = event.values.clone();
        switch (event.sensor.getType()) {
            case Sensor.TYPE_GRAVITY:
                headingEstimator.updateGravity(values);
                break;
            case Sensor.TYPE_MAGNETIC_FIELD:
                headingEstimator.updateMagneticField(values);
                break;
            case Sensor.TYPE_LINEAR_ACCELERATION:
                deadReckoningEngine.updateSensors(
                        headingEstimator.getGravity(),
                        headingEstimator.getMagneticField(),
                        headingEstimator.getGyroscope(),
                        values,
                        event.timestamp
                );
                break;
            default:
                break;
        }
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    private boolean hasLocationPermission() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED;
    }

    private void setRecordingFlag(boolean value) {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(KEY_RECORDING, value).apply();
    }

    private void toast(int resId) {
        Toast.makeText(getApplicationContext(), resId, Toast.LENGTH_SHORT).show();
    }

    private void speakConfirmation(int resId) {
        TrailSpeakBus.speak(getString(resId));
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return;
        }
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                getString(R.string.trail_voice_channel),
                NotificationManager.IMPORTANCE_LOW
        );
        channel.setDescription(getString(R.string.trail_voice_channel_desc));
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.createNotificationChannel(channel);
        }
    }

    private Notification buildNotification(String contentText) {
        Intent openApp = new Intent(this, MainContainerActivity.class);
        PendingIntent pendingIntent = PendingIntent.getActivity(
                this,
                0,
                openApp,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        return new NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(contentText)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentIntent(pendingIntent)
                .setOngoing(true)
                .build();
    }

    private void startForegroundCompat(Notification notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private void updateNotification(String contentText) {
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager != null) {
            manager.notify(NOTIFICATION_ID, buildNotification(contentText));
        }
    }
}
