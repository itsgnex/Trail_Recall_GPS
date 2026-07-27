package nisargpatel.deadreckoning.activity;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.location.LocationManager;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.mentra.bluetoothsdk.BluetoothError;
import com.mentra.bluetoothsdk.BluetoothScanState;
import com.mentra.bluetoothsdk.BluetoothSdkException;
import com.mentra.bluetoothsdk.ButtonPressEvent;
import com.mentra.bluetoothsdk.ConnectOptions;
import com.mentra.bluetoothsdk.Device;
import com.mentra.bluetoothsdk.DeviceModel;
import com.mentra.bluetoothsdk.GlassesConnectionState;
import com.mentra.bluetoothsdk.GlassesRuntimeState;
import com.mentra.bluetoothsdk.MentraBluetoothSdk;
import com.mentra.bluetoothsdk.MentraBluetoothSdkCallback;
import com.mentra.bluetoothsdk.MentraBluetoothScanCallback;
import com.mentra.bluetoothsdk.MentraBluetoothState;
import com.mentra.bluetoothsdk.MicLc3Event;
import com.mentra.bluetoothsdk.MicPcmEvent;
import com.mentra.bluetoothsdk.MicPreference;
import com.mentra.bluetoothsdk.PhotoRequest;
import com.mentra.bluetoothsdk.PhotoResponseEvent;
import com.mentra.bluetoothsdk.PhotoSize;
import com.mentra.bluetoothsdk.PhotoStatusEvent;
import com.mentra.bluetoothsdk.PhoneSdkRuntimeState;
import com.mentra.bluetoothsdk.ScanStopReason;
import com.mentra.bluetoothsdk.ScanSession;
import com.mentra.bluetoothsdk.SpeakingStatusEvent;
import com.mentra.bluetoothsdk.CameraStatusEvent;
import com.mentra.bluetoothsdk.StreamRequest;
import com.mentra.bluetoothsdk.StreamState;
import com.mentra.bluetoothsdk.StreamStatusEvent;

import com.mentra.bluetoothsdk.VersionInfoResult;

import java.io.ByteArrayOutputStream;
import java.io.FileOutputStream;
import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import nisargpatel.deadreckoning.R;
import nisargpatel.deadreckoning.trail.GlassesMicBridge;
import nisargpatel.deadreckoning.trail.MacSpeechPoller;
import nisargpatel.deadreckoning.trail.MinimalOfficialStreamRequestFactory;
import nisargpatel.deadreckoning.trail.MinimalStreamAttemptGate;
import nisargpatel.deadreckoning.trail.MacConnectionConfig;
import nisargpatel.deadreckoning.trail.TrailCommandCoordinator;
import nisargpatel.deadreckoning.util.NetworkUtil;
import nisargpatel.deadreckoning.trail.TrailCommandServer;
import nisargpatel.deadreckoning.trail.GlassesAudioPlayer;
import nisargpatel.deadreckoning.trail.MentraSdkRegistry;
import nisargpatel.deadreckoning.trail.MentraConnectionStateMachine;
import nisargpatel.deadreckoning.trail.MentraStreamRequestFactory;
import nisargpatel.deadreckoning.trail.SafeReflectionDumper;

import nisargpatel.deadreckoning.trail.TrailSpeakBus;

public class MentraLiveActivity extends AppCompatActivity {


    private static final int REQUEST_MENTRA_PERMISSIONS = 9001;
    private static final String[] BASE_REQUIRED_PERMISSIONS = new String[]{
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.RECORD_AUDIO
    };

    private MentraBluetoothSdk sdk;
    private ScanSession scanSession;
    private Device selectedDevice;
    private DeviceModel selectedScanModel = DeviceModel.MENTRA_LIVE;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable scanTimeoutRunnable = new Runnable() {
        @Override
        public void run() {
            if (scanSession != null) {
                scanSession.stop();
                scanSession = null;
            }
            if (discoveredDevices.isEmpty()) {
                setLastAction("No devices found");
            } else {
                setLastAction("Scan finished");
            }
            refreshState();
        }
    };

    private TextView tvStatus;
    private TextView tvDevice;
    private TextView tvScanModel;
    private TextView tvDiagnostics;
    private TextView tvStreamChecklist;
    private TextView tvRawStreamCallback;
    private TextView tvStreamStatus;
    private TextView tvLastAction;
    private LinearLayout llDevices;
    private EditText etWebhookUrl;
    private EditText etStreamUrl;
    private Button btnStartEverything;
    private Button btnPlayGlassesAudio;
    private Button btnToggleStream;
    private Button btnStartVideoOnly;
    private Button btnStopVideoDiagnostic;
    private Button btnMinimalOfficialStreamTest;
    private Button btnResetMentraSdkSession;
    private TextView tvMinimalStreamDiagnostic;
    private final MinimalStreamAttemptGate minimalStreamAttempt = MentraSdkRegistry.minimalStreamAttempt();
    private volatile String lastMinimalStreamEvent = "none";
    private boolean micEnablePending = false;
    private String activeStreamId;
    private Integer glassesMediaVolume;
    private String glassesVolumeStatus = "Glasses volume: unknown";
    private MediaPlayer glassesPlaybackPlayer;
    private volatile int publisherCheckGeneration;
    private volatile boolean publisherCheckRunning;
    private volatile StreamRequest lastStreamRequest;
    private volatile String lastRawStreamCallback = "No stream callback received yet.";

    private final Runnable streamActivationTimeoutRunnable = () -> {
        MentraSdkRegistry.state().onStreamActivationTimeout();
        setLastAction(MentraSdkRegistry.state().getLastError());
        refreshState();
    };

    private final List<Device> discoveredDevices = new ArrayList<>();

    private final MentraBluetoothSdkCallback listener = new MentraBluetoothSdkCallback() {
        @Override
        public void onStateChanged(MentraBluetoothState state) {
            runOnUiThread(MentraLiveActivity.this::refreshState);
        }

        @Override
        public void onGlassesChanged(GlassesRuntimeState state) {
            runOnUiThread(MentraLiveActivity.this::refreshState);
        }

        @Override
        public void onSdkStateChanged(PhoneSdkRuntimeState state) {
            runOnUiThread(MentraLiveActivity.this::refreshState);
        }

        @Override
        public void onScanChanged(BluetoothScanState state) {
            runOnUiThread(() -> {
                updateDevices(state.getDevices());
                refreshState();
                if (state.getActive()) {
                    setLastAction("Scanning...");
                } else if (state.getDevices().isEmpty()) {
                    setLastAction("No glasses found");
                } else {
                    setLastAction("Found " + state.getDevices().size() + " device(s)");
                }
            });
        }

        @Override
        public void onDeviceDiscovered(Device device) {
            runOnUiThread(() -> setLastAction("Found: " + shortDeviceName(device)));
        }

        @Override
        public void onDefaultDeviceChanged(Device device) {
            runOnUiThread(() -> {
                selectedDevice = device;
                setLastAction(device == null
                        ? "Default device cleared"
                        : "Default device: " + shortDeviceName(device));
            });
        }

        @Override
        public void onScanStopped(ScanStopReason reason) {
            runOnUiThread(() -> setLastAction("Scan stopped: " + reason));
        }

        @Override
        public void onLog(String message) {
            runOnUiThread(() -> setLastAction("SDK: " + message));
        }

        @Override
        public void onRawEvent(String eventName, java.util.Map<String, ? extends Object> values) {
            runOnUiThread(() -> setLastAction("Event: " + eventName));
        }

        @Override
        public void onButtonPress(ButtonPressEvent event) {
            runOnUiThread(() -> setLastAction("Button press"));
        }

        @Override
        public void onPhotoStatus(PhotoStatusEvent event) {
            runOnUiThread(() -> {
                String status = event == null ? "unknown" : event.getStatus();
                setLastAction("Photo status: " + (status == null || status.isEmpty() ? "unknown" : status));
            });
        }

        @Override
        public void onPhotoResponse(PhotoResponseEvent event) {
            runOnUiThread(() -> {
                String state = "unknown";
                if (event != null && event.getResponse() != null && event.getResponse().getState() != null) {
                    state = event.getResponse().getState();
                }
                setLastAction("Photo response: " + state);
            });
        }

        @Override
        public void onStreamStatus(StreamStatusEvent event) {
            final long callbackAt = System.currentTimeMillis();
            final String callbackThread = Thread.currentThread().getName();
            recordRawStreamCallback("listener", event, callbackAt, callbackThread, null);
            logMinimalStreamEvent("listener", event, callbackAt, callbackThread);
            runOnUiThread(() -> {
                StreamState state = event == null ? null : event.getState();
                boolean hasResolvedVideo = hasResolvedVideo(event);
                applyStreamStatusIfNew(event, "activity-listener");
                if (state != null) {
                    switch (state) {
                        case STREAMING:
                        case RECONNECTED:
                            handler.removeCallbacks(streamActivationTimeoutRunnable);
                            if (event.getStreamId() != null && !event.getStreamId().trim().isEmpty()) {
                                activeStreamId = event.getStreamId();
                            }
                            startPublisherCheck();
                            if (isEverythingRequested() && micEnablePending) {
                                enableGlassesMicrophone(true);
                                micEnablePending = false;
                                scheduleMicRetry();
                            }
                            break;
                        case RECONNECTING:
                            // Preserve the existing stream identity and let SDK 0.1.20 own retries.
                            // This only stops our HLS poller; it never calls startStream() again.
                            cancelPublisherCheck();
                            handler.removeCallbacks(streamActivationTimeoutRunnable);
                            break;
                        case STOPPED:
                        case ERROR:
                        case RECONNECT_FAILED:
                            activeStreamId = null;
                            cancelPublisherCheck();
                            handler.removeCallbacks(streamActivationTimeoutRunnable);
                            break;
                        default:
                            break;
                    }
                    if (state == StreamState.RECONNECTING) {
                        setLastAction("RTMP connection interrupted. SDK is reconnecting; no new publisher was started.");
                    } else if (state == StreamState.RECONNECT_FAILED) {
                        setLastAction(MentraSdkRegistry.state().getLastError());
                    } else {
                        setLastAction(hasResolvedVideo || state != StreamState.STREAMING
                                ? "Stream: " + state.getValue()
                                : "SDK reports streaming, but video configuration was not supplied.");
                    }
                } else {
                    setLastAction("Stream status updated");
                }
                refreshState();
            });
        }

        @Override
        public void onCameraStatus(CameraStatusEvent event) {
            runOnUiThread(() -> {
                String state = event == null ? "unknown" : event.getState();
                Log.i("MENTRA_CAMERA_CALLBACK", "timestamp=" + System.currentTimeMillis()
                        + " state=" + state
                        + " error=" + (event == null || event.getErrorMessage() == null
                        ? "none" : event.getErrorCode() + ":" + event.getErrorMessage()));
                setLastAction("Camera: " + state);
                refreshState();
            });
        }

        @Override
        public void onSpeakingStatus(SpeakingStatusEvent event) {
            runOnUiThread(() -> setLastAction("Speaking status"));
        }

        @Override
        public void onMicPcm(MicPcmEvent event) {
            if (event != null && event.getPcm() != null) {
                int frames = GlassesMicBridge.getInstance().getPcmFrames();
                if (frames == 1 || frames % 25 == 0) {
                    runOnUiThread(() -> setLastAction("Glasses mic PCM frames: " + frames));
                }
            }
        }

        @Override
        public void onMicLc3(MicLc3Event event) {
            if (event != null && event.getLc3() != null && event.getLc3().length > 0) {
                runOnUiThread(() -> setLastAction("Glasses mic LC3 only — PCM not enabled"));
            }
        }

        @Override
        public void onVersionInfo(VersionInfoResult result) {
            runOnUiThread(() -> setLastAction("Version loaded"));
        }

        @Override
        public void onError(BluetoothError error) {
            runOnUiThread(() -> {
                MentraSdkRegistry.state().recordError(error.getMessage());
                Log.e("MENTRA_ERROR", "operation=SDK_CALLBACK type=BluetoothError code="
                        + error.getCode() + " message=" + error.getMessage());
                lastMinimalStreamEvent = "SDK error callback: type=BluetoothError code="
                        + error.getCode() + " message=" + error.getMessage();
                setLastAction("Error: " + error.getMessage());
                renderMinimalStreamDiagnostic();
                refreshState();
            });
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_mentra_live);
        bindViews();
        setupButtons();
        if (etStreamUrl.getText().toString().trim().isEmpty()) {
            etStreamUrl.setText(MacConnectionConfig.rtmpUrl(this));
        }
        MacConnectionConfig.logConnection(this);

        sdk = MentraSdkRegistry.initialize(getApplicationContext());
        MentraSdkRegistry.addListener(listener);
        MentraSdkRegistry.state().setSessionRequested(false);
        micEnablePending = false;
        TrailSpeakBus.init(this);
        TrailCommandCoordinator.ensureRunning(this);
        refreshState();
    }

    @Override
    protected void onResume() {
        super.onResume();
        logLifecycle("onResume");
        TrailCommandCoordinator.ensureRunning(this);
        refreshState();
    }

    @Override
    protected void onPause() {
        logLifecycle("onPause");
        super.onPause();
    }

    @Override
    protected void onStop() {
        logLifecycle("onStop");
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        logLifecycle("onDestroy");
        if (scanSession != null) {
            logOperation("MENTRA_SCAN_REQUEST", "STOP", "ACTIVITY_DESTROY");
            scanSession.stop();
            scanSession = null;
        }
        handler.removeCallbacks(scanTimeoutRunnable);
        handler.removeCallbacks(streamActivationTimeoutRunnable);
        stopGlassesAudioPlayback();
        stopMacAudioPlayback();
        MentraSdkRegistry.removeListener(listener);
        sdk = null;
        super.onDestroy();
    }

    private void bindViews() {
        tvStatus = findViewById(R.id.tvStatus);
        tvDevice = findViewById(R.id.tvDevice);
        tvScanModel = findViewById(R.id.tvScanModel);
        tvDiagnostics = findViewById(R.id.tvDiagnostics);
        tvStreamChecklist = findViewById(R.id.tvStreamChecklist);
        tvRawStreamCallback = findViewById(R.id.tvRawStreamCallback);
        tvStreamStatus = findViewById(R.id.tvStreamStatus);
        tvLastAction = findViewById(R.id.tvLastAction);
        llDevices = findViewById(R.id.llDevices);
        etWebhookUrl = findViewById(R.id.etWebhookUrl);
        etStreamUrl = findViewById(R.id.etStreamUrl);
        btnStartEverything = findViewById(R.id.btnStartEverything);
        btnPlayGlassesAudio = findViewById(R.id.btnPlayGlassesAudio);
        btnToggleStream = findViewById(R.id.btnToggleStream);
        btnStartVideoOnly = findViewById(R.id.btnStartVideoOnly);
        btnStopVideoDiagnostic = findViewById(R.id.btnStopVideoDiagnostic);
        btnMinimalOfficialStreamTest = findViewById(R.id.btnMinimalOfficialStreamTest);
        btnResetMentraSdkSession = findViewById(R.id.btnResetMentraSdkSession);
        tvMinimalStreamDiagnostic = findViewById(R.id.tvMinimalStreamDiagnostic);
    }

    private void setupButtons() {
        btnStartEverything.setVisibility(View.GONE);
        if (btnPlayGlassesAudio != null) btnPlayGlassesAudio.setVisibility(View.GONE);
        if (btnStartVideoOnly != null) btnStartVideoOnly.setVisibility(View.GONE);
        if (btnStopVideoDiagnostic != null) btnStopVideoDiagnostic.setVisibility(View.GONE);
        btnMinimalOfficialStreamTest.setOnClickListener(v -> runMinimalOfficialStreamTest());
        btnResetMentraSdkSession.setOnClickListener(v -> resetMentraSdkSession());
        findViewById(R.id.btnScan).setOnClickListener(v -> startScan(DeviceModel.MENTRA_LIVE));
        findViewById(R.id.btnConnectSaved).setOnClickListener(v -> connectSaved());
        findViewById(R.id.btnDisconnect).setOnClickListener(v -> disconnect());
        if (btnToggleStream != null) btnToggleStream.setVisibility(View.GONE);
        if (findViewById(R.id.btnScan) != null) findViewById(R.id.btnScan).setVisibility(View.VISIBLE);
        if (findViewById(R.id.btnConnectSaved) != null) findViewById(R.id.btnConnectSaved).setVisibility(View.VISIBLE);
        if (findViewById(R.id.btnDisconnect) != null) findViewById(R.id.btnDisconnect).setVisibility(View.VISIBLE);
        if (llDevices != null) llDevices.setVisibility(View.VISIBLE);
    }

    private void startScan() {
        startScan(DeviceModel.MENTRA_LIVE);
    }

    private void startScan(DeviceModel model) {
        if (minimalStreamAttempt.isPending()) {
            setLastAction("Wait for the pending startStream() call to finish.");
            return;
        }
        selectedScanModel = model;
        if (!hasPermissions()) {
            ActivityCompat.requestPermissions(this, requiredPermissions(), REQUEST_MENTRA_PERMISSIONS);
            return;
        }

        if (!isLocationEnabled()) {
            setLastAction("Turn on Location services");
            refreshState();
            return;
        }

        if (sdk == null) {
            setLastAction("SDK not ready");
            return;
        }

        if (scanSession != null) {
            scanSession.stop();
            scanSession = null;
        }
        handler.removeCallbacks(scanTimeoutRunnable);

        setLastAction("Scanning " + deviceModelLabel(model) + "...");
        MentraSdkRegistry.state().onScanStarted();
        logOperation("MENTRA_SCAN_REQUEST", "START", "USER_SCAN");
        scanSession = sdk.scan(model, new MentraBluetoothScanCallback() {
            @Override
            public void onResults(List<Device> devices) {
                runOnUiThread(() -> updateDevices(devices));
            }

            @Override
            public void onComplete(List<Device> devices) {
                runOnUiThread(() -> {
                    stopActiveScan();
                    updateDevices(devices);
                    setLastAction(devices.isEmpty()
                            ? "No devices found"
                            : "Found " + devices.size() + " " + deviceModelLabel(model) + " device(s)");
                });
            }

            @Override
            public void onError(BluetoothError error) {
                runOnUiThread(() -> {
                    stopActiveScan();
                    setLastAction("Scan error");
                });
            }
        }, 10_000L);
        handler.postDelayed(scanTimeoutRunnable, 10_500L);
    }

    private void updateDevices(List<Device> devices) {
        discoveredDevices.clear();
        discoveredDevices.addAll(devices);
        llDevices.removeAllViews();

        if (devices.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText(defaultDeviceFromSdk() == null
                    ? "No devices found"
                    : "No devices found. Saved: " + shortDeviceName(defaultDeviceFromSdk()));
            empty.setTextSize(16f);
            empty.setTextColor(Color.DKGRAY);
            llDevices.addView(empty);
            return;
        }

        for (Device device : devices) {
            Button button = new Button(this);
            button.setAllCaps(false);
            button.setText(shortDeviceName(device));
            button.setOnClickListener(v -> connectDevice(device));
            llDevices.addView(button);
        }
    }

    private void connectDevice(Device device) {
        if (minimalStreamAttempt.isPending()) {
            setLastAction("Wait for the pending startStream() call to finish.");
            return;
        }
        if (sdk == null) {
            setLastAction("SDK not ready");
            return;
        }

        selectedDevice = device;
        sdk.setDefaultDevice(device);
        MentraSdkRegistry.state().onConnectRequested();
        logOperation("MENTRA_CONNECTION_REQUEST", "CONNECT", "USER_DEVICE_SELECTION");
        sdk.connect(device, new ConnectOptions(true, true));
        setLastAction("Connecting...");
        refreshState();
    }

    private void connectSaved() {
        if (sdk == null) {
            setLastAction("SDK not ready");
            return;
        }

        Device defaultDevice = defaultDeviceFromSdk();
        if (defaultDevice == null) {
            setLastAction("No saved glasses");
            return;
        }

        connectDevice(defaultDevice);
    }

    private void disconnect() {
        if (minimalStreamAttempt.isPending()) {
            setLastAction("Wait for the pending startStream() call to finish.");
            return;
        }
        if (sdk == null) {
            setLastAction("SDK not ready");
            return;
        }

        MentraSdkRegistry.state().setSessionRequested(false);
        Runnable disconnectAction = () -> {
            logOperation("MENTRA_CONNECTION_REQUEST", "DISCONNECT", "USER_DISCONNECT");
            sdk.disconnect();
            runOnUiThread(() -> {
                setLastAction("Disconnected");
                refreshState();
            });
        };
        if (MentraSdkRegistry.state().isStreaming()) {
            requestStreamStop("USER_DISCONNECT", disconnectAction);
        } else {
            disconnectAction.run();
        }
    }

    private void stopActiveScan() {
        if (scanSession != null) {
            scanSession.stop();
            scanSession = null;
        }
        handler.removeCallbacks(scanTimeoutRunnable);
    }

    private void requestPhoto() {
        if (sdk == null) {
            setLastAction("SDK not ready");
            return;
        }

        if (!hasPermissions()) {
            setLastAction("Permissions missing");
            return;
        }

        if (!isLocationEnabled()) {
            setLastAction("Turn on Location services");
            return;
        }

        String webhookUrl = etWebhookUrl.getText().toString().trim();
        if (webhookUrl.isEmpty()) {
            setLastAction("Enter photo URL");
            return;
        }
        if (!webhookUrl.startsWith("http://") && !webhookUrl.startsWith("https://")) {
            setLastAction("Photo URL must start with http:// or https://");
            return;
        }

        GlassesRuntimeState glasses = sdk.getGlasses();
        if (glasses == null || glasses.getConnection() != GlassesConnectionState.CONNECTED) {
            setLastAction("Connect the glasses first");
            return;
        }

        String requestId = "mentra-" + System.currentTimeMillis();
        logOperation("MENTRA_CAMERA_REQUEST", "PHOTO", "USER_PHOTO");
        setLastAction("Sending photo " + requestId + "...");

        new Thread(() -> {
            try {
                PhotoRequest request = new PhotoRequest(requestId, PhotoSize.MEDIUM, webhookUrl);
                PhotoResponseEvent response = sdk.requestPhoto(request);
                String state = response != null && response.getResponse() != null && response.getResponse().getState() != null
                        ? response.getResponse().getState()
                        : "requested";
                runOnUiThread(() -> setLastAction("Photo " + requestId + ": " + state));
            } catch (Throwable t) {
                final String message = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
                runOnUiThread(() -> setLastAction("Photo failed: " + message));
            }
        }).start();
    }

    private void startEverything() {
        if (sdk == null) {
            setLastAction("SDK not ready");
            return;
        }
        if (!hasPermissions()) {
            ActivityCompat.requestPermissions(this, requiredPermissions(), REQUEST_MENTRA_PERMISSIONS);
            setLastAction("Permissions required");
            return;
        }
        if (!isLocationEnabled()) {
            setLastAction("Turn on Location services");
            return;
        }

        if (isEverythingRequested()) {
            stopEverything();
            return;
        }

        MentraSdkRegistry.state().setSessionRequested(true);
        GlassesAudioPlayer.warmUpLocal(this);
        setLastAction("Starting everything...");
        refreshState();

        if (!isGlassesConnected()) {
            setLastAction("Scan nearby glasses and tap one below");
            startScan(DeviceModel.MENTRA_LIVE);
            refreshState();
            return;
        }

        startEverythingAfterConnect();
    }

    private void startEverythingAfterConnect() {
        if (!isEverythingRequested() || !isGlassesConnected()) {
            return;
        }
        TrailCommandCoordinator.ensureRunning(this);
        GlassesAudioPlayer.saveMacHost(this, etStreamUrl.getText().toString().trim());
        MacSpeechPoller.start(this);
        GlassesMicBridge.getInstance().configure(this);
        if (MentraSdkRegistry.state().isStreaming()) {
            enableGlassesMicrophone(true);
            micEnablePending = false;
        } else {
            micEnablePending = true;
            requestStreamStart("CONNECTED_CALLBACK");
        }
        setLastAction("Mentra connected — starting stream and glasses mic");
        handler.postDelayed(this::refreshState, 1500L);
        refreshState();
    }

    private int micEnableAttempt = 0;

    private void scheduleMicRetry() {
        handler.postDelayed(() -> {
            if (!isEverythingRequested() || !MentraSdkRegistry.state().isStreaming()) {
                return;
            }
            if (GlassesMicBridge.getInstance().getPcmFrames() > 0) {
                setLastAction("Glasses mic live — " + GlassesMicBridge.getInstance().statusLine());
                return;
            }
            micEnableAttempt++;
            applyMicEnableProfile(micEnableAttempt);
            setLastAction("Mic retry #" + micEnableAttempt + " — speak into glasses. "
                    + GlassesMicBridge.getInstance().statusLine());
            if (micEnableAttempt < 3) {
                handler.postDelayed(() -> {
                    if (isEverythingRequested() && GlassesMicBridge.getInstance().getPcmFrames() == 0) {
                        micEnableAttempt++;
                        applyMicEnableProfile(micEnableAttempt);
                        setLastAction("Mic retry #" + micEnableAttempt + " — "
                                + GlassesMicBridge.getInstance().statusLine());
                    }
                }, 4000);
            }
        }, 2500);
    }

    private void applyMicEnableProfile(int attempt) {
        if (sdk == null) {
            return;
        }
        try {
            logOperation("MENTRA_MIC_REQUEST", "START", "MIC_PROFILE_" + attempt);
            sdk.setVoiceActivityDetectionEnabled(false);
            switch (attempt) {
                case 2:
                    sdk.setPreferredMic(MicPreference.GLASSES);
                    sdk.setMicState(true, true, true, true);
                    break;
                case 3:
                    sdk.setPreferredMic(MicPreference.AUTO);
                    sdk.setMicState(true, true, true, false);
                    break;
                default:
                    sdk.setPreferredMic(MicPreference.GLASSES);
                    sdk.setMicState(true, true, true, false);
                    break;
            }
            GlassesMicBridge.getInstance().configure(this);
            GlassesMicBridge.getInstance().start();
            MentraSdkRegistry.state().setMicrophoneState("enabled profile " + attempt);
        } catch (Throwable t) {
            MentraSdkRegistry.state().recordError(t.getMessage());
            Log.e("MENTRA_ERROR", "operation=START_MIC message=" + t.getMessage(), t);
            Log.w("MentraLive", "Mic profile " + attempt + " failed: " + t.getMessage());
        }
    }

    private void enableGlassesMicrophone(boolean enabled) {
        if (sdk == null) {
            return;
        }
        if (enabled && !hasPermissions()) {
            ActivityCompat.requestPermissions(this, requiredPermissions(), REQUEST_MENTRA_PERMISSIONS);
            setLastAction("Mic needs RECORD_AUDIO — allow permission");
            return;
        }
        try {
            if (enabled) {
                micEnableAttempt = 1;
                applyMicEnableProfile(1);
                setLastAction(GlassesMicBridge.getInstance().statusLine());
            } else {
                micEnableAttempt = 0;
                logOperation("MENTRA_MIC_REQUEST", "STOP", "USER_STOP_SESSION");
                sdk.setMicState(false, false, false, false);
                GlassesMicBridge.getInstance().stop();
                MentraSdkRegistry.state().setMicrophoneState("disabled");
            }
        } catch (Throwable t) {
            Log.w("MentraLive", "Glasses mic setup failed: " + t.getMessage());
            setLastAction("Glasses mic failed: " + t.getMessage());
        }
    }

    private void stopEverything() {
        MentraSdkRegistry.state().setSessionRequested(false);
        keepScreenOn(false);
        micEnablePending = false;
        MacSpeechPoller.stop();
        enableGlassesMicrophone(false);
        if (MentraSdkRegistry.state().isStreaming()) {
            requestStreamStop("USER_STOP", null);
        }
        setLastAction("Stopped everything");
        refreshState();
    }

    private boolean isGlassesConnected() {
        GlassesRuntimeState glasses = sdk == null ? null : sdk.getGlasses();
        return glasses != null && (glasses.getConnection() == GlassesConnectionState.CONNECTED || glasses.getConnected());
    }

    private void toggleStream() {
        if (MentraSdkRegistry.state().isStreaming()) {
            requestStreamStop("USER_STOP", null);
        } else {
            requestStreamStart("USER_START");
        }
    }

    private void runMinimalOfficialStreamTest() {
        if (sdk == null) {
            setLastAction("SDK not ready");
            return;
        }
        if (minimalStreamAttempt.isPending()) {
            setLastAction("One startStream() call is already pending.");
            return;
        }
        if (minimalStreamAttempt.getStartCallCount() > 0) {
            setLastAction("This fresh SDK session already used its one stream attempt. Reset the SDK session first.");
            return;
        }
        BluetoothScanState scanState = sdk.getScanState();
        if (scanSession != null || (scanState != null && scanState.getActive())) {
            setLastAction("Wait for scanning to finish before the minimal stream test.");
            return;
        }
        if (!isGlassesConnected()) {
            setLastAction("Connect exactly one glasses device explicitly first.");
            return;
        }
        if (MentraSdkRegistry.state().isStreaming()
                || MentraSdkRegistry.state().getState() == MentraConnectionStateMachine.State.STREAM_STARTING) {
            setLastAction("An existing stream is active or pending. Reset the SDK session before this test.");
            return;
        }

        Device activeDevice = deviceFromSdk();
        if (activeDevice == null) {
            setLastAction("Connected glasses identifier is unavailable.");
            return;
        }

        final long startedAt = System.currentTimeMillis();
        if (!minimalStreamAttempt.begin(startedAt)) {
            setLastAction("Minimal stream attempt was already consumed.");
            return;
        }

        final MentraBluetoothSdk callSdk = sdk;
        final String streamId = "minimal-official-" + startedAt;
        final StreamRequest request = MinimalOfficialStreamRequestFactory.create(streamId);
        lastStreamRequest = request;
        lastMinimalStreamEvent = "none";
        MentraSdkRegistry.beginStreamAttempt();
        MentraSdkRegistry.state().setSessionRequested(false);
        micEnablePending = false;

        Log.i("MENTRA_MINIMAL_STREAM_DEVICE", "name=" + activeDevice.getName()
                + " id=" + activeDevice.getId()
                + " address=" + activeDevice.getAddress()
                + " model=" + activeDevice.getModel());
        Log.i("MENTRA_MINIMAL_STREAM_CALL", "phase=START"
                + " startedAt=" + startedAt
                + " thread=" + Thread.currentThread().getName()
                + " streamId=" + streamId
                + " request=" + request
                + " toMap=" + request.toMap());
        logStreamRequestConfig(request, "minimal-official", true);
        setLastAction("Minimal startStream() call pending — no other SDK command is allowed.");
        renderMinimalStreamDiagnostic();

        new Thread(() -> {
            final String callThread = Thread.currentThread().getName();
            try {
                // Exactly one SDK command for this diagnostic attempt.
                StreamStatusEvent returned = callSdk.startStream(request);
                long returnedAt = System.currentTimeMillis();
                long elapsedMs = returnedAt - startedAt;
                Log.i("MENTRA_MINIMAL_STREAM_CALL", "phase=RETURN"
                        + " returnedAt=" + returnedAt
                        + " elapsedMs=" + elapsedMs
                        + " thread=" + callThread
                        + " returnValue=" + returned);
                recordRawStreamCallback("minimal-startStream-return", returned, returnedAt, callThread, null);
                if (returned == null) {
                    minimalStreamAttempt.fail("FAILURE: startStream() returned null; no result was received.", returnedAt);
                } else if (isTimeoutStreamResult(returned)) {
                    applyStreamStatusIfNew(returned, "minimal-startStream-timeout-return");
                    minimalStreamAttempt.fail("FAILURE: Timed out waiting for glasses response", returnedAt);
                } else {
                    applyStreamStatusIfNew(returned, "minimal-startStream-return");
                    String result = returned.getState() == null ? returned.toString() : returned.getState().name();
                    minimalStreamAttempt.completeResult(result, returnedAt);
                }
            } catch (Throwable error) {
                long failedAt = System.currentTimeMillis();
                long elapsedMs = failedAt - startedAt;
                String code = bluetoothExceptionCode(error);
                String message = error.getMessage() == null
                        ? error.getClass().getSimpleName() : error.getMessage();
                boolean timeout = message.toLowerCase(java.util.Locale.US).contains("timed out")
                        || (code != null && code.toLowerCase(java.util.Locale.US).contains("timeout"));
                String failure = timeout
                        ? "FAILURE: Timed out waiting for glasses response"
                        : "FAILURE: " + error.getClass().getSimpleName() + ": " + message;
                minimalStreamAttempt.fail(failure, failedAt);
                Log.e("MENTRA_MINIMAL_STREAM_CALL", "phase=EXCEPTION"
                        + " failedAt=" + failedAt
                        + " elapsedMs=" + elapsedMs
                        + " thread=" + callThread
                        + " exceptionType=" + error.getClass().getName()
                        + " code=" + code
                        + " message=" + message, error);
                recordRawStreamCallback("minimal-startStream-exception", null, failedAt, callThread, error);
                MentraSdkRegistry.state().fail(failure + (code == null ? "" : " [" + code + "]"));
            }
            runOnUiThread(() -> {
                setLastAction(minimalStreamAttempt.getMessage());
                renderMinimalStreamDiagnostic();
                refreshState();
            });
        }, "MentraMinimalStartStream").start();
    }

    private void resetMentraSdkSession() {
        if (minimalStreamAttempt.isPending()) {
            setLastAction("Cannot reset while startStream() is pending. Wait for its result or timeout.");
            return;
        }
        stopActiveScan();
        handler.removeCallbacks(streamActivationTimeoutRunnable);
        cancelPublisherCheck();
        keepScreenOn(false);
        activeStreamId = null;
        micEnablePending = false;
        MentraSdkRegistry.state().setSessionRequested(false);
        MentraSdkRegistry.removeListener(listener);
        try {
            sdk = MentraSdkRegistry.reset(getApplicationContext(), "USER_MINIMAL_DIAGNOSTIC_RESET");
        } catch (Throwable resetError) {
            Log.e("MENTRA_MINIMAL_SDK_RESET", "type=" + resetError.getClass().getName()
                    + " message=" + resetError.getMessage(), resetError);
            sdk = MentraSdkRegistry.initialize(getApplicationContext());
        }
        MentraSdkRegistry.addListener(listener);
        selectedDevice = null;
        discoveredDevices.clear();
        updateDevices(discoveredDevices);
        minimalStreamAttempt.reset();
        lastMinimalStreamEvent = "none";
        lastRawStreamCallback = "No stream callback received in the fresh SDK session.";
        Log.i("MENTRA_MINIMAL_SDK_RESET", "complete=true autoReconnect=false freshSdk=" + sdk);
        setLastAction("Fresh SDK session created. Reconnect glasses only with an explicit button/device tap.");
        renderMinimalStreamDiagnostic();
        refreshState();
    }

    private boolean isTimeoutStreamResult(StreamStatusEvent event) {
        if (event == null) {
            return false;
        }
        String raw = String.valueOf(event.getStatus()) + " " + String.valueOf(event.getValues());
        String normalized = raw.toLowerCase(java.util.Locale.US);
        return normalized.contains("timed out") || normalized.contains("timeout");
    }

    private String bluetoothExceptionCode(Throwable error) {
        Throwable current = error;
        while (current != null) {
            if (current instanceof BluetoothSdkException) {
                return ((BluetoothSdkException) current).getCode();
            }
            current = current.getCause();
        }
        return null;
    }

    private void logMinimalStreamEvent(String source, StreamStatusEvent event,
                                       long timestamp, String threadName) {
        long startedAt = minimalStreamAttempt.getStartedAtMs();
        long elapsedMs = startedAt == 0L ? -1L : Math.max(0L, timestamp - startedAt);
        String state = event == null || event.getState() == null ? "null" : event.getState().name();
        String values = event == null ? "null" : String.valueOf(event.getValues());
        lastMinimalStreamEvent = "source=" + source
                + " state=" + state
                + " elapsedMs=" + elapsedMs
                + " values=" + values;
        Log.i("MENTRA_MINIMAL_STREAM_EVENT", "timestamp=" + timestamp
                + " elapsedMs=" + elapsedMs
                + " thread=" + threadName
                + " source=" + source
                + " class=" + (event == null ? "null" : event.getClass().getName())
                + " state=" + state
                + " status=" + (event == null ? "null" : event.getStatus())
                + " resolvedConfig=" + (event == null ? "null" : event.getResolvedConfig())
                + " values=" + values);
        runOnUiThread(this::renderMinimalStreamDiagnostic);
    }

    private void renderMinimalStreamDiagnostic() {
        if (tvMinimalStreamDiagnostic == null) {
            return;
        }
        long elapsedMs = minimalStreamAttempt.isPending()
                ? Math.max(0L, System.currentTimeMillis() - minimalStreamAttempt.getStartedAtMs())
                : minimalStreamAttempt.getElapsedMs();
        tvMinimalStreamDiagnostic.setText("Minimal official SDK 0.1.20 stream diagnostic"
                + "\nrequest=" + MinimalOfficialStreamRequestFactory.RTMP_URL
                + "\nsound=false"
                + "\naudio=null"
                + "\nvideo=StreamVideoConfig(fps=15)"
                + "\nstartStream calls=" + minimalStreamAttempt.getStartCallCount()
                + "\npending=" + minimalStreamAttempt.isPending()
                + "\nresult received=" + minimalStreamAttempt.isResultReceived()
                + "\nfailed=" + minimalStreamAttempt.isFailed()
                + "\nelapsedMs=" + elapsedMs
                + "\nstatus=" + minimalStreamAttempt.getMessage()
                + "\nlast event=" + lastMinimalStreamEvent);
        updateDiagnosticCommandControls();
    }

    private void updateDiagnosticCommandControls() {
        boolean pending = minimalStreamAttempt.isPending();
        boolean attemptAvailable = minimalStreamAttempt.getStartCallCount() == 0;
        if (btnMinimalOfficialStreamTest != null) {
            btnMinimalOfficialStreamTest.setEnabled(!pending && attemptAvailable && isGlassesConnected());
        }
        if (btnResetMentraSdkSession != null) {
            btnResetMentraSdkSession.setEnabled(!pending);
        }
        int[] commandIds = {R.id.btnScan, R.id.btnConnectSaved, R.id.btnDisconnect};
        for (int id : commandIds) {
            View command = findViewById(id);
            if (command != null) {
                command.setEnabled(!pending);
            }
        }
        if (llDevices != null) {
            for (int index = 0; index < llDevices.getChildCount(); index++) {
                llDevices.getChildAt(index).setEnabled(!pending);
            }
        }
    }

    private void requestStreamStart(String reason) {
        requestStreamStart(reason, false);
    }

    private void requestStreamStart(String reason, boolean audioEnabled) {
        if (sdk == null) {
            setLastAction("SDK not ready");
            return;
        }

        if (!hasPermissions()) {
            setLastAction("Permissions missing");
            return;
        }

        if (!isLocationEnabled()) {
            setLastAction("Turn on Location services");
            return;
        }

        GlassesRuntimeState glasses = sdk.getGlasses();
        if (glasses == null || glasses.getConnection() != GlassesConnectionState.CONNECTED) {
            setLastAction("Connect the glasses first");
            return;
        }

        String streamUrl = etStreamUrl.getText().toString().trim();
        if (streamUrl.isEmpty()) {
            setLastAction("Enter stream URL");
            return;
        }
        if (streamUrl.contains("<") || streamUrl.contains(">") || streamUrl.contains("YOUR_")) {
            setLastAction("Replace the placeholder IP before starting stream");
            return;
        }
        if (!streamUrl.startsWith("rtmp://") && !streamUrl.startsWith("rtmps://") && !streamUrl.startsWith("srt://") && !streamUrl.startsWith("http://") && !streamUrl.startsWith("https://")) {
            setLastAction("Stream URL must start with rtmp://, rtmps://, srt://, http:// or https://");
            return;
        }

        MentraConnectionStateMachine state = MentraSdkRegistry.state();
        MentraConnectionStateMachine.State before = state.getState();
        if (state.isReconnectInProgress()) {
            Log.i("MENTRA_STREAM_REQUEST", "action=START ignored=true state=" + before
                    + " reason=SDK_RECONNECT_IN_PROGRESS");
            setLastAction("SDK is reconnecting the existing stream. Wait; no new publisher was started.");
            refreshState();
            return;
        }
        boolean manualRetry = state.isManualRetryRequired() && reason.startsWith("USER_");
        boolean startAccepted = manualRetry
                ? state.requestManualRetry(reason, true, audioEnabled)
                : state.requestStart(reason, true, audioEnabled);
        if (!startAccepted) {
            Log.i("MENTRA_STREAM_REQUEST", "action=START ignored=true state=" + before + " reason=" + reason);
            if (state.isManualRetryRequired()) {
                setLastAction("Stream reconnect failed. Tap Start stream once to retry manually.");
            } else if (before != MentraConnectionStateMachine.State.STREAMING
                    && before != MentraConnectionStateMachine.State.STREAM_STARTING) {
                setLastAction("Cannot start stream while state is " + before);
            }
            refreshState();
            return;
        }

        final String streamId = "stream-" + System.currentTimeMillis();
        final StreamRequest request = audioEnabled
                ? MentraStreamRequestFactory.normal(streamUrl, streamId)
                : MentraStreamRequestFactory.videoOnly(streamUrl, streamId);
        lastStreamRequest = request;
        MentraSdkRegistry.beginStreamAttempt();
        logStateTransition(before, state.getState(), reason);
        logBothStreamRequestConfigs(request, audioEnabled);
        logOperation("MENTRA_STREAM_REQUEST", "START", reason + " url=" + streamUrl);
        setLastAction("Starting stream " + streamId + "...");
        handler.postDelayed(streamActivationTimeoutRunnable, 35_000L);
        new Thread(() -> {
            final long startedAt = System.currentTimeMillis();
            final long startedNanos = System.nanoTime();
            final String callThread = Thread.currentThread().getName();
            try {
                StreamStatusEvent response = sdk.startStream(request);
                final long returnedAt = System.currentTimeMillis();
                final long durationMs = (System.nanoTime() - startedNanos) / 1_000_000L;
                Log.i("MENTRA_START_STREAM_CALL", "startedAt=" + startedAt
                        + " returnedAt=" + returnedAt
                        + " durationMs=" + durationMs
                        + " thread=" + callThread
                        + " returnValue=" + response);
                recordRawStreamCallback("startStream-return", response, returnedAt, callThread, null);

                StreamState responseState = response == null ? null : response.getState();
                boolean hasResolvedVideo = hasResolvedVideo(response);
                applyStreamStatusIfNew(response, "startStream-return");
                runOnUiThread(() -> {
                    if (responseState == StreamState.STREAMING
                            || responseState == StreamState.RECONNECTED
                            || responseState == StreamState.ERROR
                            || responseState == StreamState.RECONNECT_FAILED
                            || responseState == StreamState.STOPPED) {
                        handler.removeCallbacks(streamActivationTimeoutRunnable);
                    }
                    if (responseState == StreamState.STREAMING || responseState == StreamState.RECONNECTED) {
                        activeStreamId = streamId;
                        keepScreenOn(true);
                        startPublisherCheck();
                    }
                    if (MentraSdkRegistry.state().isStreaming()) {
                        setLastAction(hasResolvedVideo
                                ? "Stream " + streamId + ": " + MentraSdkRegistry.state().getState()
                                : "SDK reports streaming, but video configuration was not supplied.");
                    } else if (responseState != null) {
                        setLastAction("Stream result: " + responseState.getValue());
                    } else {
                        setLastAction("No terminal start result; awaiting stream callback.");
                    }
                    refreshState();
                });
            } catch (Throwable t) {
                final long returnedAt = System.currentTimeMillis();
                final long durationMs = (System.nanoTime() - startedNanos) / 1_000_000L;
                final String message = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
                Log.e("MENTRA_START_STREAM_CALL", "startedAt=" + startedAt
                        + " returnedAt=" + returnedAt
                        + " durationMs=" + durationMs
                        + " thread=" + callThread
                        + " returnValue=<threw " + t.getClass().getName() + ">", t);
                recordRawStreamCallback("startStream-throw", null, returnedAt, callThread, t);
                final boolean streamingWasConfirmed = MentraSdkRegistry.state().isStreaming();
                if (!streamingWasConfirmed) {
                    MentraSdkRegistry.state().fail("startStream failed: " + message);
                }
                runOnUiThread(() -> {
                    handler.removeCallbacks(streamActivationTimeoutRunnable);
                    if (streamingWasConfirmed) {
                        activeStreamId = streamId;
                        keepScreenOn(true);
                        setLastAction("SDK remains STREAMING; startStream returned an exception: " + message);
                        startPublisherCheck();
                    } else {
                        activeStreamId = null;
                        setLastAction("Stream failed: " + MentraSdkRegistry.state().getLastError());
                    }
                    refreshState();
                });
            }
        }, "MentraStartStream").start();
    }

    private void requestStreamStop(String reason, Runnable afterStop) {
        MentraConnectionStateMachine state = MentraSdkRegistry.state();
        MentraConnectionStateMachine.State before = state.getState();
        if (!state.requestStop(reason)) {
            Log.i("MENTRA_STREAM_REQUEST", "action=STOP ignored=true state=" + before + " reason=" + reason);
            if (afterStop != null) {
                afterStop.run();
            }
            return;
        }
        logStateTransition(before, state.getState(), reason);
        cancelPublisherCheck();
        handler.removeCallbacks(streamActivationTimeoutRunnable);
        Log.i("MENTRA_STREAM_REQUEST", "action=STOP stateBefore=" + before + " reason=" + reason);
        logOperation("MENTRA_STREAM_REQUEST", "STOP", reason);
        setLastAction("Stopping stream...");
        new Thread(() -> {
            try {
                long returnedAt = System.currentTimeMillis();
                String returnThread = Thread.currentThread().getName();
                StreamStatusEvent response = sdk.stopStream();
                returnedAt = System.currentTimeMillis();
                recordRawStreamCallback("stopStream-return", response, returnedAt, returnThread, null);
                StreamState resultState = response == null ? null : response.getState();
                if (resultState == null) {
                    state.onStreamStatus("STOPPED", false);
                } else {
                    applyStreamStatusIfNew(response, "stopStream-return");
                }
                if (afterStop != null) {
                    afterStop.run();
                }
                runOnUiThread(() -> {
                    activeStreamId = null;
                    keepScreenOn(false);
                    setLastAction("Stream stopped");
                    refreshState();
                });
            } catch (Throwable t) {
                String message = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
                state.fail(message);
                Log.e("MENTRA_ERROR", "operation=STOP_STREAM message=" + message, t);
                runOnUiThread(() -> {
                    setLastAction("Stop stream failed: " + message);
                    refreshState();
                });
            }
        }, "MentraStreamStop").start();
    }

    private void toggleMicCapture() {
        setLastAction("Mic capture replaced by the Mac audio bridge");
    }

    private void stopMicCapture() {
        // no-op; replaced by Mac audio playback.
    }

    private void playMacAudioOnMentraSpeakers() {
        GlassesAudioPlayer.speak(this, "Testing the glasses speakers. You should hear this in the glasses.");
    }

    /** @deprecated use {@link GlassesAudioPlayer#speak} */
    private void speakOnGlasses(String text) {
        GlassesAudioPlayer.speak(this, text);
    }

    private String backendAudioBaseUrl() {
        return MacConnectionConfig.ttsCommandUrl(this);
    }

    private void playWavOnGlasses(byte[] wavBytes, String label) throws Exception {
        File tempFile = File.createTempFile("mentra-glass-audio-", ".wav", getCacheDir());
        try (FileOutputStream out = new FileOutputStream(tempFile)) {
            out.write(wavBytes);
        }

        MediaPlayer player = new MediaPlayer();
        player.setAudioAttributes(mediaAudioAttributes());
        player.setDataSource(tempFile.getAbsolutePath());

        AudioDeviceInfo route = chooseBluetoothAudioRoute((AudioManager) getSystemService(AUDIO_SERVICE));
        if (route != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            player.setPreferredDevice(route);
        }

        player.setOnCompletionListener(mp -> {
            stopGlassesAudioPlayback();
            if (tempFile.exists()) {
                // best-effort cleanup
                //noinspection ResultOfMethodCallIgnored
                tempFile.delete();
            }
            runOnUiThread(() -> setLastAction("Glasses audio finished"));
        });
        player.setOnErrorListener((mp, what, extra) -> {
            stopGlassesAudioPlayback();
            if (tempFile.exists()) {
                // best-effort cleanup
                //noinspection ResultOfMethodCallIgnored
                tempFile.delete();
            }
            runOnUiThread(() -> setLastAction("Glasses audio playback error"));
            return true;
        });

        player.prepare();
        synchronized (this) {
            stopGlassesAudioPlayback();
            glassesPlaybackPlayer = player;
        }
        player.start();
    }

    private void stopGlassesAudioPlayback() {
        synchronized (this) {
            if (glassesPlaybackPlayer != null) {
                try {
                    glassesPlaybackPlayer.stop();
                } catch (Throwable ignored) {
                }
                try {
                    glassesPlaybackPlayer.release();
                } catch (Throwable ignored) {
                }
                glassesPlaybackPlayer = null;
            }
        }
    }

    private byte[] fetchMacAudio(String baseUrl, String text) throws Exception {
        String separator = baseUrl.contains("?") ? "&" : "?";
        String urlText = URLEncoder.encode(text, StandardCharsets.UTF_8.name());
        URL url = new URL(baseUrl + separator + "mode=tts&format=audio&text=" + urlText + "&rate=16000&channels=1");
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(30000);
        connection.setRequestProperty("Accept", "audio/wav, application/octet-stream");
        int code = connection.getResponseCode();
        InputStream stream = code >= 400 ? connection.getErrorStream() : connection.getInputStream();
        if (code != 200 || stream == null) {
            throw new IllegalStateException("HTTP " + code);
        }
        try (InputStream in = stream; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        } finally {
            connection.disconnect();
        }
    }

    private void stopMacAudioPlayback() {
        // Mac audio test path removed.
    }

    private void checkGlassesMediaVolume() {
        if (sdk == null) {
            setLastAction("SDK not ready");
            return;
        }
        if (selectedDevice == null && deviceFromSdk() == null) {
            setLastAction("Connect the glasses first");
            return;
        }
        glassesVolumeStatus = "Glasses volume: reading...";
        refreshState();
        new Thread(() -> {
            try {
                Object result = sdk.getGlassesMediaVolume();
                Integer volume = null;
                String response = null;
                try {
                    Object level = result.getClass().getMethod("getLevel").invoke(result);
                    if (level instanceof Number) {
                        volume = ((Number) level).intValue();
                    }
                } catch (Throwable ignored) {
                }
                try {
                    Object values = result.getClass().getMethod("getValues").invoke(result);
                    response = String.valueOf(values);
                } catch (Throwable ignored) {
                }
                final Integer finalVolume = volume;
                final String finalResponse = response;
                runOnUiThread(() -> {
                    glassesMediaVolume = finalVolume;
                    glassesVolumeStatus = finalVolume != null
                            ? "Glasses volume: " + finalVolume + " / 15"
                            : "Glasses volume: " + (finalResponse == null ? "unavailable" : finalResponse);
                    setLastAction(glassesVolumeStatus);
                    refreshState();
                });
            } catch (Throwable t) {
                final String message = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
                runOnUiThread(() -> {
                    glassesMediaVolume = null;
                    glassesVolumeStatus = "Glasses volume failed: " + message;
                    setLastAction(glassesVolumeStatus);
                    refreshState();
                });
            }
        }, "MentraVolumeCheck").start();
    }

    private AudioDeviceInfo chooseBluetoothAudioRoute(AudioManager audioManager) {
        if (audioManager == null) {
            return null;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            for (AudioDeviceInfo device : audioManager.getAvailableCommunicationDevices()) {
                if (isBluetoothAudioOutput(device)) {
                    return device;
                }
            }
        }
        for (AudioDeviceInfo device : audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            if (isBluetoothAudioOutput(device)) {
                return device;
            }
        }
        return null;
    }

    private String requireGlassesAudioRoute() {
        List<AudioDeviceInfo> outputs = bluetoothAudioOutputs();
        if (outputs.isEmpty()) {
            throw new IllegalStateException("Pair/connect the glasses as a Bluetooth audio device first.");
        }
        return audioOutputLabel(outputs.get(0));
    }

    private List<AudioDeviceInfo> bluetoothAudioOutputs() {
        AudioManager audioManager = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (audioManager == null) {
            return new ArrayList<>();
        }
        List<AudioDeviceInfo> outputs = new ArrayList<>();
        for (AudioDeviceInfo device : audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            if (isBluetoothAudioOutput(device)) {
                outputs.add(device);
            }
        }
        return outputs;
    }

    private boolean isBluetoothAudioOutput(AudioDeviceInfo device) {
        switch (device.getType()) {
            case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:
            case AudioDeviceInfo.TYPE_BLUETOOTH_SCO:
            case AudioDeviceInfo.TYPE_BLE_HEADSET:
            case AudioDeviceInfo.TYPE_BLE_SPEAKER:
                return true;
            default:
                return false;
        }
    }

    private String audioOutputLabel(AudioDeviceInfo device) {
        String name = device.getProductName() == null ? null : device.getProductName().toString();
        if (name == null || name.trim().isEmpty()) {
            name = "Bluetooth audio";
        }
        return name;
    }

    private AudioAttributes mediaAudioAttributes() {
        return new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build();
    }

    private boolean hasResolvedVideo(StreamStatusEvent event) {
        return event != null
                && event.getResolvedConfig() != null
                && event.getResolvedConfig().getVideo() != null;
    }

    private boolean applyStreamStatusIfNew(StreamStatusEvent event, String source) {
        return MentraSdkRegistry.applyStreamStatus(event, source);
    }

    private String resolvedVideoSummary(StreamStatusEvent event) {
        if (!hasResolvedVideo(event)) {
            return "none";
        }
        return event.getResolvedConfig().getVideo().getWidth() + "x"
                + event.getResolvedConfig().getVideo().getHeight()
                + "@" + event.getResolvedConfig().getVideo().getFps()
                + " bitrate=" + event.getResolvedConfig().getVideo().getBitrate()
                + " capture=" + event.getResolvedConfig().getVideo().getCaptureWidth() + "x"
                + event.getResolvedConfig().getVideo().getCaptureHeight();
    }

    private void logBothStreamRequestConfigs(StreamRequest selected, boolean audioEnabled) {
        StreamRequest normal = audioEnabled ? selected
                : MentraStreamRequestFactory.normal(selected.getStreamUrl(), selected.getStreamId());
        StreamRequest videoOnly = audioEnabled
                ? MentraStreamRequestFactory.videoOnly(selected.getStreamUrl(), selected.getStreamId()) : selected;
        logStreamRequestConfig(normal, "normal", audioEnabled);
        logStreamRequestConfig(videoOnly, "video-only", !audioEnabled);
    }

    private void logStreamRequestConfig(StreamRequest request, String mode, boolean selected) {
        String block = "mode=" + mode
                + "\nselected=" + selected
                + "\nurl=" + request.getStreamUrl()
                + "\nstreamId=" + request.getStreamId()
                + "\nsound=" + request.getSound()
                + "\nvideo=" + request.getVideo()
                + "\naudio=" + request.getAudio()
                + "\nwidth=" + (request.getVideo() == null ? "null" : request.getVideo().getWidth())
                + "\nheight=" + (request.getVideo() == null ? "null" : request.getVideo().getHeight())
                + "\nfps=" + (request.getVideo() == null ? "null" : request.getVideo().getFps())
                + "\nbitrate=" + (request.getVideo() == null ? "null" : request.getVideo().getBitrate())
                + "\ncodec=SDK_DEFAULT (no codec field in SDK 0.1.20 StreamVideoConfig)"
                + "\nconstructor=StreamRequest(String,String,boolean,StreamVideoConfig,StreamAudioConfig)"
                + "\nsdkVersion=0.1.20"
                + "\ntoMap=" + request.toMap();
        logLong("MENTRA_STREAM_REQUEST_CONFIG", block);
    }

    private void recordRawStreamCallback(String source, StreamStatusEvent event, long timestamp,
                                         String threadName, Throwable throwable) {
        StreamState state = event == null ? null : event.getState();
        java.util.Map<String, Object> values = event == null ? null : event.getValues();
        Object message = firstValue(values, "message", "errorMessage", "errorDetails", "reason");
        Object errorCode = firstValue(values, "errorCode", "error_code", "error");
        Object resolved = event == null ? null : event.getResolvedConfig();
        Object video = event == null || event.getResolvedConfig() == null
                ? null : event.getResolvedConfig().getVideo();
        Object audio = event == null || event.getResolvedConfig() == null
                ? null : event.getResolvedConfig().getAudio();
        StreamRequest requested = lastStreamRequest;
        String allFields = isDebuggable() ? SafeReflectionDumper.dump(event) : "reflection disabled";
        String throwableText = throwable == null ? "null" : SafeReflectionDumper.dump(throwable);
        String block = "MENTRA_RAW_STREAM_CALLBACK"
                + "\nsource=" + source
                + "\ntimestamp=" + timestamp
                + "\nthread=" + threadName
                + "\nclass=" + (event == null ? "null" : event.getClass().getName())
                + "\nstate=" + (state == null ? "null" : state.name())
                + "\nrawStatusValue=" + (state == null ? "null" : state.getValue())
                + "\nstatus=" + (event == null ? "null" : event.getStatus())
                + "\nmessage=" + message
                + "\nerrorCode=" + errorCode
                + "\nresolvedConfig=" + resolved
                + "\nvideo=" + video
                + "\naudio=" + audio
                + "\nrequestedConfig=" + requested
                + "\nrtmpUrl=" + (requested == null ? "null" : requested.getStreamUrl())
                + "\nvideoWidth=" + (requested == null || requested.getVideo() == null ? "null" : requested.getVideo().getWidth())
                + "\nvideoHeight=" + (requested == null || requested.getVideo() == null ? "null" : requested.getVideo().getHeight())
                + "\nfps=" + (requested == null || requested.getVideo() == null ? "null" : requested.getVideo().getFps())
                + "\nbitrate=" + (requested == null || requested.getVideo() == null ? "null" : requested.getVideo().getBitrate())
                + "\ncodec=SDK_DEFAULT"
                + "\nsound=" + (requested == null ? "null" : requested.getSound())
                + "\nreconnectState=" + (state == null ? "null" : state.name())
                + "\nthrowable=" + throwableText
                + "\ncause=" + (throwable == null ? "null" : throwable.getCause())
                + "\nvalues=" + values
                + "\nallFields=" + allFields;
        logLong("MENTRA_RAW_STREAM_CALLBACK", block);

        lastRawStreamCallback = "Last raw SDK stream callback:"
                + "\nclass=" + (event == null ? "null" : event.getClass().getName())
                + "\nstate=" + (state == null ? "null" : state.name())
                + "\nvideo config=" + video
                + "\naudio config=" + audio
                + "\nmessage=" + message
                + "\nerror=" + errorCode
                + "\nsource/thread=" + source + " / " + threadName;
        if (tvRawStreamCallback != null) {
            runOnUiThread(() -> tvRawStreamCallback.setText(lastRawStreamCallback));
        }
    }

    private Object firstValue(java.util.Map<String, Object> values, String... keys) {
        if (values == null) {
            return null;
        }
        for (String key : keys) {
            if (values.containsKey(key)) {
                return values.get(key);
            }
        }
        return null;
    }

    private void logLong(String tag, String value) {
        if (value == null) {
            Log.i(tag, "null");
            return;
        }
        final int chunkSize = 3_500;
        for (int start = 0; start < value.length(); start += chunkSize) {
            Log.i(tag, value.substring(start, Math.min(value.length(), start + chunkSize)));
        }
    }

    private boolean isDebuggable() {
        return (getApplicationInfo().flags
                & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0;
    }

    private synchronized void cancelPublisherCheck() {
        publisherCheckGeneration++;
        publisherCheckRunning = false;
    }

    private synchronized void startPublisherCheck() {
        if (publisherCheckRunning || MentraSdkRegistry.state().getPublishState()
                == MentraConnectionStateMachine.PublishState.CONFIRMED) {
            return;
        }
        publisherCheckRunning = true;
        final int generation = ++publisherCheckGeneration;
        final String hlsUrl = MacConnectionConfig.hlsUrl(this);
        new Thread(() -> {
            long deadline = System.currentTimeMillis() + 15_000L;
            boolean confirmed = false;
            boolean mediaMtxReachable = false;
            while (generation == publisherCheckGeneration
                    && MentraSdkRegistry.state().isStreaming()
                    && System.currentTimeMillis() < deadline) {
                HttpURLConnection connection = null;
                try {
                    connection = (HttpURLConnection) new URL(hlsUrl).openConnection();
                    connection.setConnectTimeout(1_500);
                    connection.setReadTimeout(1_500);
                    connection.setRequestMethod("GET");
                    int responseCode = connection.getResponseCode();
                    mediaMtxReachable = true;
                    if (responseCode == HttpURLConnection.HTTP_OK) {
                        confirmed = true;
                        break;
                    }
                } catch (Exception error) {
                    Log.w("MENTRA_RTMP_PUBLISH", "poll failed hls=" + hlsUrl
                            + " error=" + error.getClass().getSimpleName() + ":" + error.getMessage());
                } finally {
                    if (connection != null) {
                        connection.disconnect();
                    }
                }
                try {
                    Thread.sleep(1_000L);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            if (generation != publisherCheckGeneration) {
                return;
            }
            if (confirmed) {
                MentraSdkRegistry.state().onPublishConfirmed();
                Log.i("MENTRA_RTMP_PUBLISH", "status=CONFIRMED hls=" + hlsUrl);
            } else if (mediaMtxReachable) {
                MentraSdkRegistry.state().onPublishTimeout();
                Log.e("MENTRA_RTMP_PUBLISH", "status=NOT_DETECTED timeoutSeconds=15 hls=" + hlsUrl);
            } else {
                MentraSdkRegistry.state().onPublishUnreachable();
                Log.e("MENTRA_RTMP_PUBLISH", "status=UNREACHABLE timeoutSeconds=15 hls=" + hlsUrl);
            }
            publisherCheckRunning = false;
            runOnUiThread(this::refreshState);
        }, "MentraPublisherCheck").start();
    }

    private void refreshState() {
        if (sdk == null) {
            tvStatus.setText("Not ready");
            tvStatus.setTextColor(Color.DKGRAY);
            tvDevice.setText("Device: none");
            return;
        }

        String status = "Not connected";
        int color = Color.parseColor("#D32F2F");
        MentraConnectionStateMachine session = MentraSdkRegistry.state();

        if (!hasPermissions()) {
            status = "Permissions missing";
            color = Color.parseColor("#D32F2F");
        } else if (!isLocationEnabled()) {
            status = "Location off";
            color = Color.parseColor("#D32F2F");
        }

        GlassesRuntimeState glasses = sdk.getGlasses();
        BluetoothScanState scan = sdk.getScanState();
        PhoneSdkRuntimeState phone = sdk.getSdkState();
        boolean phoneBusy = phone != null && phone.getOtherBluetoothConnected();

        if (glasses != null) {
            GlassesConnectionState connection = glasses.getConnection();
            if (connection == GlassesConnectionState.CONNECTED || glasses.getConnected()) {
                status = "Connected";
                color = Color.parseColor("#2E7D32");
            } else if (connection == GlassesConnectionState.CONNECTING || connection == GlassesConnectionState.BONDING) {
                status = "Connecting...";
                color = Color.parseColor("#F57C00");
            }
        }

        if ("Not connected".equals(status) && phoneBusy) {
            status = "Phone BT busy";
            color = Color.parseColor("#8E24AA");
        }

        if (scan != null && scan.getActive() && !"Connected".equals(status) && !phoneBusy) {
            status = "Scanning...";
            color = Color.parseColor("#1976D2");
        } else if (phoneBusy && scan != null && scan.getActive()) {
            stopActiveScan();
        }

        if (session.getState() == MentraConnectionStateMachine.State.ERROR) {
            color = Color.parseColor("#D32F2F");
        } else if (session.getState() == MentraConnectionStateMachine.State.STREAM_STARTING
                || session.getState() == MentraConnectionStateMachine.State.STREAM_STOPPING
                || (session.isStreaming() && !session.isLive())) {
            color = Color.parseColor("#F57C00");
        }

        tvStatus.setText("Mentra: " + (session.isLive() ? "LIVE" : session.getState()));
        tvStatus.setTextColor(color);

        Device device = deviceFromSdk();
        tvDevice.setText(device == null ? "Device: none" : "Device: " + shortDeviceName(device));
        tvScanModel.setText("Scan model: " + deviceModelLabel(selectedScanModel));
        if (btnStartEverything != null) {
            btnStartEverything.setText(isEverythingRequested() ? "Stop everything" : "Start everything");
        }
        if (btnToggleStream != null) {
            btnToggleStream.setText(session.isStreaming() ? "Stop stream" : "Start stream");
        }
        if (tvStreamStatus != null) {
            String rtmp = etStreamUrl == null ? MacConnectionConfig.rtmpUrl(this) : etStreamUrl.getText().toString().trim();
            String preview = MacConnectionConfig.hlsUrl(this);
            tvStreamStatus.setText("SDK stream: " + streamDisplayState(session.getState())
                    + "\nVideo config: " + videoConfigDisplayState(session.getVideoConfigState())
                    + "\nRTMP publish: " + publishDisplayState(session.getPublishState())
                    + "\nRTMP: " + rtmp + "\nPreview: " + preview);
        }
        if (tvStreamChecklist != null) {
            tvStreamChecklist.setText("Stream checklist"
                    + "\n" + check(minimalStreamAttempt.getStartCallCount() == 1) + " Stream command sent"
                    + "\n" + check(minimalStreamAttempt.isResultReceived()) + " Returned result received"
                    + "\n" + check(session.getState() == MentraConnectionStateMachine.State.STREAMING) + " SDK reports STREAMING"
                    + "\n" + check(session.getVideoConfigState() == MentraConnectionStateMachine.VideoConfigState.RESOLVED) + " Resolved video config supplied"
                    + "\n" + check(session.getPublishState() == MentraConnectionStateMachine.PublishState.CONFIRMED) + " RTMP publisher detected");
        }
        if (tvRawStreamCallback != null) {
            tvRawStreamCallback.setText(lastRawStreamCallback);
        }
        renderMinimalStreamDiagnostic();
        StringBuilder diag = new StringBuilder();
        diag.append("SDK initialized: yes");
        diag.append(" | SDK connected: ").append(isGlassesConnected() ? "yes" : "no");
        diag.append(" | State: ").append(session.getState());
        diag.append(" | Permissions: ").append(hasPermissions() ? "ok" : "missing");
        diag.append(" | Location: ").append(isLocationEnabled() ? "on" : "off");
        diag.append(" | Bluetooth: ").append(phoneBusy ? "busy" : "free");
        diag.append(" | Scan: ").append(scan != null && scan.getActive() ? "active" : "idle");
        diag.append(" | Devices: ").append(discoveredDevices.size());
        diag.append(" | Connected: ").append(glasses != null && glasses.getConnection() == GlassesConnectionState.CONNECTED ? "yes" : "no");
        diag.append(" | Stream: ").append(session.getState());
        String phoneIp = NetworkUtil.localWifiIpv4();
        diag.append(" | Phone IP: ").append(phoneIp == null ? "unknown" : phoneIp);
        diag.append(" | Trail HTTP: ").append(TrailCommandServer.getInstance().isListening() ? ":8766 ok" : ":8766 down");
        diag.append(" | Mac IP: ").append(MacConnectionConfig.host(this));
        diag.append(" | TTS health: ").append(MacSpeechPoller.healthStatus());
        diag.append(" | Mic health: ").append(GlassesMicBridge.getInstance().statusLine());
        diag.append(" | Stream target: ").append(MacConnectionConfig.rtmpUrl(this));
        diag.append(" | Camera: ").append(session.getCameraState());
        diag.append(" | RTMP publish: ").append(session.getPublishState());
        diag.append(" | Microphone: ").append(session.getMicrophoneState());
        diag.append(" | Last callback: ").append(session.getLastCallback());
        diag.append(" | Last stream error: ").append(session.getLastError());
        diag.append(" | Glasses volume: ").append(glassesVolumeStatus);
        diag.append(" | Route: ").append(bluetoothAudioOutputs().isEmpty() ? "No Bluetooth route" : audioOutputLabel(bluetoothAudioOutputs().get(0)));
        diag.append(" | BT out: ").append(bluetoothAudioOutputs().isEmpty() ? "none" : audioOutputLabel(bluetoothAudioOutputs().get(0)));
        if (activeStreamId != null) {
            diag.append(" (").append(activeStreamId).append(")");
        }
        tvDiagnostics.setText(diag.toString());

    }

    private String streamDisplayState(MentraConnectionStateMachine.State state) {
        switch (state) {
            case STREAM_STARTING:
                return "STARTING";
            case STREAM_STOPPING:
                return "STOPPING";
            default:
                return state.name();
        }
    }

    private String videoConfigDisplayState(MentraConnectionStateMachine.VideoConfigState state) {
        return state == MentraConnectionStateMachine.VideoConfigState.NOT_PROVIDED
                ? "NOT PROVIDED" : state.name();
    }

    private String publishDisplayState(MentraConnectionStateMachine.PublishState state) {
        return state == MentraConnectionStateMachine.PublishState.NOT_DETECTED
                ? "NOT DETECTED" : state.name();
    }

    private String check(boolean complete) {
        return complete ? "[x]" : "[ ]";
    }

    private boolean hasPermissions() {
        for (String permission : requiredPermissions()) {
            if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
        }
        return true;
    }

    private String[] requiredPermissions() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return BASE_REQUIRED_PERMISSIONS;
        }
        return new String[]{
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.RECORD_AUDIO,
                Manifest.permission.POST_NOTIFICATIONS
        };
    }

    private boolean isLocationEnabled() {
        LocationManager manager = (LocationManager) getSystemService(LOCATION_SERVICE);
        if (manager == null) {
            return false;
        }
        try {
            return manager.isProviderEnabled(LocationManager.GPS_PROVIDER)
                    || manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER);
        } catch (Exception ignored) {
            return false;
        }
    }

    private void openLocationSettings() {
        startActivity(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS));
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_MENTRA_PERMISSIONS) {
            boolean granted = true;
            for (int result : grantResults) {
                granted &= result == PackageManager.PERMISSION_GRANTED;
            }
            if (granted) {
                refreshState();
                setLastAction("Permissions granted. Connect explicitly before running the diagnostic.");
            } else {
                setLastAction("Permissions denied — mic and stream need Location + Bluetooth + Microphone");
            }
        }
    }

    private String shortDeviceName(Device device) {
        String name = device.getName();
        if (name == null || name.trim().isEmpty()) {
            name = "Mentra glasses";
        }
        return name;
    }

    private Device deviceFromSdk() {
        if (sdk == null) {
            return selectedDevice;
        }
        PhoneSdkRuntimeState phoneState = sdk.getSdkState();
        if (phoneState != null && phoneState.getDefaultDevice() != null) {
            return phoneState.getDefaultDevice();
        }
        if (sdk.getDefaultDevice() != null) {
            return sdk.getDefaultDevice();
        }
        if (selectedDevice != null) {
            return selectedDevice;
        }
        return null;
    }

    private Device defaultDeviceFromSdk() {
        if (sdk == null) {
            return selectedDevice;
        }
        PhoneSdkRuntimeState phoneState = sdk.getSdkState();
        if (phoneState != null && phoneState.getDefaultDevice() != null) {
            return phoneState.getDefaultDevice();
        }
        return sdk.getDefaultDevice();
    }

    private String deviceModelLabel(DeviceModel model) {
        return model == DeviceModel.G2 ? "G2" : "Mentra Live";
    }

    private void keepScreenOn(boolean enabled) {
        if (enabled) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    private void setLastAction(String message) {
        tvLastAction.setText(message);
        refreshState();
    }

    private boolean isEverythingRequested() {
        return MentraSdkRegistry.state().isSessionRequested();
    }

    private void logLifecycle(String callback) {
        Log.i("MENTRA_LIFECYCLE", "timestamp=" + System.currentTimeMillis()
                + " callback=" + callback
                + " state=" + MentraSdkRegistry.state().getState()
                + " changingConfigurations=" + isChangingConfigurations()
                + " finishing=" + isFinishing(), new Throwable("Activity lifecycle caller"));
    }

    private void logOperation(String tag, String action, String reason) {
        Log.i(tag, "timestamp=" + System.currentTimeMillis()
                + " action=" + action
                + " reason=" + reason
                + " state=" + MentraSdkRegistry.state().getState(),
                new Throwable("Mentra operation caller"));
    }

    private void logStateTransition(MentraConnectionStateMachine.State from,
                                    MentraConnectionStateMachine.State to,
                                    String reason) {
        Log.i("MENTRA_STATE", "timestamp=" + System.currentTimeMillis()
                + " from=" + from + " to=" + to + " reason=" + reason);
    }
}
