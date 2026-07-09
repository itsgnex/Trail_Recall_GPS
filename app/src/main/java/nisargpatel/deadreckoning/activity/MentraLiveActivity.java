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
import com.mentra.bluetoothsdk.ButtonPressEvent;
import com.mentra.bluetoothsdk.ConnectOptions;
import com.mentra.bluetoothsdk.Device;
import com.mentra.bluetoothsdk.DeviceModel;
import com.mentra.bluetoothsdk.GlassesConnectionState;
import com.mentra.bluetoothsdk.GlassesRuntimeState;
import com.mentra.bluetoothsdk.MentraBluetoothSdk;
import com.mentra.bluetoothsdk.MentraBluetoothSdkCallback;
import com.mentra.bluetoothsdk.MentraBluetoothSdkConfig;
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
import com.mentra.bluetoothsdk.StreamAudioConfig;
import com.mentra.bluetoothsdk.StreamRequest;
import com.mentra.bluetoothsdk.StreamState;
import com.mentra.bluetoothsdk.StreamStatusEvent;
import com.mentra.bluetoothsdk.StreamVideoConfig;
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
import nisargpatel.deadreckoning.trail.TrailCommandCoordinator;
import nisargpatel.deadreckoning.util.NetworkUtil;
import nisargpatel.deadreckoning.trail.TrailCommandServer;
import nisargpatel.deadreckoning.trail.GlassesAudioPlayer;
import nisargpatel.deadreckoning.trail.MentraSdkRegistry;
import nisargpatel.deadreckoning.trail.TrailSpeakBus;

public class MentraLiveActivity extends AppCompatActivity {

    /** Stable RTMP publish profile for Wi‑Fi → Mac (matches Metra-Live ingest size). */
    private static final int STREAM_WIDTH = 640;
    private static final int STREAM_HEIGHT = 360;
    private static final int STREAM_FPS = 10;
    private static final int STREAM_BITRATE = 900_000;

    private static final int REQUEST_MENTRA_PERMISSIONS = 9001;
    private static final String[] REQUIRED_PERMISSIONS = new String[]{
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
    private TextView tvStreamStatus;
    private TextView tvLastAction;
    private LinearLayout llDevices;
    private EditText etWebhookUrl;
    private EditText etStreamUrl;
    private Button btnStartEverything;
    private Button btnPlayGlassesAudio;
    private Button btnToggleStream;
    private boolean streamRequested = false;
    private boolean everythingRequested = false;
    private boolean micEnablePending = false;
    private String activeStreamId;
    private Integer glassesMediaVolume;
    private String glassesVolumeStatus = "Glasses volume: unknown";
    private MediaPlayer glassesPlaybackPlayer;

    private final List<Device> discoveredDevices = new ArrayList<>();

    private final MentraBluetoothSdkCallback listener = new MentraBluetoothSdkCallback() {
        @Override
        public void onStateChanged(MentraBluetoothState state) {
            runOnUiThread(MentraLiveActivity.this::refreshState);
        }

        @Override
        public void onGlassesChanged(GlassesRuntimeState state) {
            runOnUiThread(() -> {
                refreshState();
                if (everythingRequested && isGlassesConnected()) {
                    startEverythingAfterConnect();
                }
            });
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
            runOnUiThread(() -> {
                StreamState state = event == null ? null : event.getState();
                if (state != null) {
                    switch (state) {
                        case STREAMING:
                        case RECONNECTING:
                        case RECONNECTED:
                            streamRequested = true;
                            activeStreamId = event.getStreamId();
                            if (everythingRequested) {
                                enableGlassesMicrophone(true);
                                micEnablePending = false;
                                scheduleMicRetry();
                            }
                            break;
                        case STOPPED:
                        case ERROR:
                            streamRequested = false;
                            activeStreamId = null;
                            break;
                        default:
                            break;
                    }
                    setLastAction("Stream: " + state.getValue());
                } else {
                    setLastAction("Stream status updated");
                }
                refreshState();
            });
        }

        @Override
        public void onCameraStatus(CameraStatusEvent event) {
            runOnUiThread(() -> setLastAction("Camera ready"));
        }

        @Override
        public void onSpeakingStatus(SpeakingStatusEvent event) {
            runOnUiThread(() -> setLastAction("Speaking status"));
        }

        @Override
        public void onMicPcm(MicPcmEvent event) {
            if (event != null && event.getPcm() != null) {
                GlassesMicBridge.getInstance().onPcmChunk(event.getPcm());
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
            runOnUiThread(() -> setLastAction("Error: " + error.getMessage()));
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.activity_mentra_live);
        bindViews();
        setupButtons();
        if (etStreamUrl.getText().toString().trim().isEmpty()) {
            etStreamUrl.setText("rtmp://192.168.1.65:1935/live/mentra-live");
        }

        sdk = MentraBluetoothSdk.create(getApplicationContext(), new MentraBluetoothSdkConfig(), listener);
        GlassesAudioPlayer.bindSdk(sdk);
        MentraSdkRegistry.set(sdk);
        TrailSpeakBus.init(this);
        TrailCommandCoordinator.ensureRunning(this);
        refreshState();
        attemptAutoConnect();
    }

    @Override
    protected void onResume() {
        super.onResume();
        TrailCommandCoordinator.ensureRunning(this);
        refreshState();
        attemptAutoConnect();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (scanSession != null) {
            scanSession.stop();
            scanSession = null;
        }
        handler.removeCallbacks(scanTimeoutRunnable);
        stopGlassesAudioPlayback();
        stopMacAudioPlayback();
        if (sdk != null) {
            try {
                if (streamRequested) {
                    sdk.stopStream();
                }
            } catch (Throwable ignored) {
            }
            if (!everythingRequested) {
                sdk.close();
                sdk = null;
                MentraSdkRegistry.set(null);
                GlassesAudioPlayer.bindSdk(null);
            } else {
                MentraSdkRegistry.set(sdk);
                GlassesAudioPlayer.bindSdk(sdk);
            }
        }
    }

    private void bindViews() {
        tvStatus = findViewById(R.id.tvStatus);
        tvDevice = findViewById(R.id.tvDevice);
        tvScanModel = findViewById(R.id.tvScanModel);
        tvDiagnostics = findViewById(R.id.tvDiagnostics);
        tvStreamStatus = findViewById(R.id.tvStreamStatus);
        tvLastAction = findViewById(R.id.tvLastAction);
        llDevices = findViewById(R.id.llDevices);
        etWebhookUrl = findViewById(R.id.etWebhookUrl);
        etStreamUrl = findViewById(R.id.etStreamUrl);
        btnStartEverything = findViewById(R.id.btnStartEverything);
        btnPlayGlassesAudio = findViewById(R.id.btnPlayGlassesAudio);
        btnToggleStream = findViewById(R.id.btnToggleStream);
    }

    private void setupButtons() {
        btnStartEverything.setOnClickListener(v -> startEverything());
        if (btnPlayGlassesAudio != null) btnPlayGlassesAudio.setOnClickListener(v -> playMacAudioOnMentraSpeakers());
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
        selectedScanModel = model;
        if (!hasPermissions()) {
            ActivityCompat.requestPermissions(this, REQUIRED_PERMISSIONS, REQUEST_MENTRA_PERMISSIONS);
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
        if (sdk == null) {
            setLastAction("SDK not ready");
            return;
        }

        selectedDevice = device;
        sdk.setDefaultDevice(device);
        sdk.connect(device, new ConnectOptions(true, true));
        setLastAction("Connecting...");
        refreshState();
        if (everythingRequested) {
            handler.postDelayed(() -> {
                if (isGlassesConnected()) {
                    startEverythingAfterConnect();
                }
            }, 1200L);
        }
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

    private void attemptAutoConnect() {
        if (sdk == null) {
            return;
        }

        GlassesRuntimeState glasses = sdk.getGlasses();
        if (glasses != null && glasses.getConnection() != null && glasses.getConnection().isConnected()) {
            return;
        }

        Device defaultDevice = defaultDeviceFromSdk();
        if (defaultDevice == null) {
            return;
        }

        setLastAction("Trying saved glasses...");
        sdk.setDefaultDevice(defaultDevice);
        sdk.connectDefault(new ConnectOptions(true, true));
    }

    private void disconnect() {
        if (sdk == null) {
            setLastAction("SDK not ready");
            return;
        }

        sdk.disconnect();
        setLastAction("Disconnected");
        refreshState();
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
            ActivityCompat.requestPermissions(this, REQUIRED_PERMISSIONS, REQUEST_MENTRA_PERMISSIONS);
            setLastAction("Permissions required");
            return;
        }
        if (!isLocationEnabled()) {
            setLastAction("Turn on Location services");
            return;
        }

        if (everythingRequested) {
            stopEverything();
            return;
        }

        everythingRequested = true;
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
        TrailCommandCoordinator.ensureRunning(this);
        GlassesAudioPlayer.saveMacHost(this, etStreamUrl.getText().toString().trim());
        MacSpeechPoller.start(this);
        GlassesMicBridge.getInstance().configure(this);
        micEnablePending = true;
        if (!streamRequested) {
            toggleStream();
        } else {
            enableGlassesMicrophone(true);
            micEnablePending = false;
        }
        setLastAction("Mentra connected — starting stream and glasses mic");
        refreshState();
    }

    private int micEnableAttempt = 0;

    private void scheduleMicRetry() {
        handler.postDelayed(() -> {
            if (!everythingRequested || !streamRequested) {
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
                    if (everythingRequested && GlassesMicBridge.getInstance().getPcmFrames() == 0) {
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
        } catch (Throwable t) {
            Log.w("MentraLive", "Mic profile " + attempt + " failed: " + t.getMessage());
        }
    }

    private void enableGlassesMicrophone(boolean enabled) {
        if (sdk == null) {
            return;
        }
        if (enabled && !hasPermissions()) {
            ActivityCompat.requestPermissions(this, REQUIRED_PERMISSIONS, REQUEST_MENTRA_PERMISSIONS);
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
                sdk.setMicState(false, false, false, false);
                GlassesMicBridge.getInstance().stop();
            }
        } catch (Throwable t) {
            Log.w("MentraLive", "Glasses mic setup failed: " + t.getMessage());
            setLastAction("Glasses mic failed: " + t.getMessage());
        }
    }

    private void stopEverything() {
        everythingRequested = false;
        keepScreenOn(false);
        micEnablePending = false;
        MacSpeechPoller.stop();
        enableGlassesMicrophone(false);
        if (streamRequested) {
            toggleStream();
        }
        if (sdk != null) {
            try {
                sdk.close();
            } catch (Throwable ignored) {
            }
            sdk = null;
            MentraSdkRegistry.set(null);
            GlassesAudioPlayer.bindSdk(null);
        }
        setLastAction("Stopped everything");
        refreshState();
    }

    private boolean isGlassesConnected() {
        GlassesRuntimeState glasses = sdk == null ? null : sdk.getGlasses();
        return glasses != null && (glasses.getConnection() == GlassesConnectionState.CONNECTED || glasses.getConnected());
    }

    private void toggleStream() {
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

        if (streamRequested) {
            setLastAction("Stopping stream...");
            new Thread(() -> {
                try {
                    sdk.stopStream();
                    runOnUiThread(() -> {
                        streamRequested = false;
                        activeStreamId = null;
                        keepScreenOn(false);
                        setLastAction("Stream stopped");
                        refreshState();
                    });
                } catch (Throwable t) {
                    final String message = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
                    runOnUiThread(() -> setLastAction("Stop stream failed: " + message));
                }
            }).start();
            return;
        }

        final String streamId = "stream-" + System.currentTimeMillis();
        setLastAction("Starting stream " + streamId + "...");
        new Thread(() -> {
            try {
                StreamRequest request = new StreamRequest(
                        streamUrl,
                        streamId,
                        true,
                        new StreamVideoConfig(STREAM_WIDTH, STREAM_HEIGHT, STREAM_BITRATE, STREAM_FPS),
                        new StreamAudioConfig()
                );
                StreamStatusEvent response = sdk.startStream(request);
                StreamState state = response == null ? null : response.getState();
                runOnUiThread(() -> {
                    streamRequested = true;
                    activeStreamId = streamId;
                    keepScreenOn(true);
                    setLastAction("Stream " + streamId + ": " + (state == null ? "started" : state.getValue()));
                    if (tvStreamStatus != null) {
                        String rtmp = streamUrl;
                        String preview = rtmp.replaceFirst("^rtmp://", "http://").replace(":1935/", ":8888/") + "/index.m3u8";
                        tvStreamStatus.setText("Streaming to backend: " + rtmp + "\nPreview: " + preview);
                    }
                    refreshState();
                });
            } catch (Throwable t) {
                final String message = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
                runOnUiThread(() -> {
                    streamRequested = false;
                    activeStreamId = null;
                    setLastAction("Stream failed: " + message);
                    refreshState();
                });
            }
        }).start();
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
        String streamUrl = etStreamUrl == null ? "" : etStreamUrl.getText().toString().trim();
        String host = "192.168.1.65";
        if (streamUrl.startsWith("rtmp://")) {
            String remainder = streamUrl.substring("rtmp://".length());
            int slash = remainder.indexOf('/');
            String hostPort = slash >= 0 ? remainder.substring(0, slash) : remainder;
            int colon = hostPort.indexOf(':');
            host = colon >= 0 ? hostPort.substring(0, colon) : hostPort;
        }
        return "http://" + host + ":8765/command";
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

    private void refreshState() {
        if (sdk == null) {
            tvStatus.setText("Not ready");
            tvStatus.setTextColor(Color.DKGRAY);
            tvDevice.setText("Device: none");
            return;
        }

        String status = "Not connected";
        int color = Color.parseColor("#D32F2F");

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

        tvStatus.setText(status);
        tvStatus.setTextColor(color);

        Device device = deviceFromSdk();
        tvDevice.setText(device == null ? "Device: none" : "Device: " + shortDeviceName(device));
        tvScanModel.setText("Scan model: " + deviceModelLabel(selectedScanModel));
        if (btnStartEverything != null) {
            btnStartEverything.setText(everythingRequested ? "Stop everything" : "Start everything");
        }
        if (btnToggleStream != null) {
            btnToggleStream.setText(streamRequested ? "Stop stream" : "Start stream");
        }
        if (tvStreamStatus != null) {
            String rtmp = etStreamUrl == null ? "rtmp://192.168.1.65:1935/live/mentra-live" : etStreamUrl.getText().toString().trim();
            String preview = rtmp.replaceFirst("^rtmp://", "http://").replace(":1935/", ":8888/") + "/index.m3u8";
            tvStreamStatus.setText(streamRequested
                    ? "Streaming to backend: " + rtmp + "\nPreview: " + preview
                    : "Stream target: " + rtmp + "\nPreview: " + preview);
        }
        StringBuilder diag = new StringBuilder();
        diag.append("Permissions: ").append(hasPermissions() ? "ok" : "missing");
        diag.append(" | Location: ").append(isLocationEnabled() ? "on" : "off");
        diag.append(" | Bluetooth: ").append(phoneBusy ? "busy" : "free");
        diag.append(" | Scan: ").append(scan != null && scan.getActive() ? "active" : "idle");
        diag.append(" | Devices: ").append(discoveredDevices.size());
        diag.append(" | Connected: ").append(glasses != null && glasses.getConnection() == GlassesConnectionState.CONNECTED ? "yes" : "no");
        diag.append(" | Stream: ").append(streamRequested ? "active" : "idle");
        String phoneIp = NetworkUtil.localWifiIpv4();
        diag.append(" | Phone IP: ").append(phoneIp == null ? "unknown" : phoneIp);
        diag.append(" | Trail HTTP: ").append(TrailCommandServer.getInstance().isListening() ? ":8766 ok" : ":8766 down");
        diag.append(" | Mic→Mac: ").append(GlassesMicBridge.getInstance().statusLine());
        diag.append(" | Glasses volume: ").append(glassesVolumeStatus);
        diag.append(" | Route: ").append(bluetoothAudioOutputs().isEmpty() ? "No Bluetooth route" : audioOutputLabel(bluetoothAudioOutputs().get(0)));
        diag.append(" | BT out: ").append(bluetoothAudioOutputs().isEmpty() ? "none" : audioOutputLabel(bluetoothAudioOutputs().get(0)));
        if (activeStreamId != null) {
            diag.append(" (").append(activeStreamId).append(")");
        }
        tvDiagnostics.setText(diag.toString());

    }

    private boolean hasPermissions() {
        for (String permission : REQUIRED_PERMISSIONS) {
            if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
        }
        return true;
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
                if (everythingRequested) {
                    if (isGlassesConnected()) {
                        startEverythingAfterConnect();
                    } else {
                        setLastAction("Scan nearby glasses and tap one below");
                        startScan(DeviceModel.MENTRA_LIVE);
                    }
                }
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
}
