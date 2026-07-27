package nisargpatel.deadreckoning.trail;

import android.content.Context;
import android.util.Log;

import com.mentra.bluetoothsdk.BluetoothError;
import com.mentra.bluetoothsdk.BluetoothScanState;
import com.mentra.bluetoothsdk.CameraStatusEvent;
import com.mentra.bluetoothsdk.GlassesRuntimeState;
import com.mentra.bluetoothsdk.MentraBluetoothSdk;
import com.mentra.bluetoothsdk.MentraBluetoothSdkCallback;
import com.mentra.bluetoothsdk.MentraBluetoothSdkConfig;
import com.mentra.bluetoothsdk.MentraBluetoothState;
import com.mentra.bluetoothsdk.MicPcmEvent;
import com.mentra.bluetoothsdk.PhoneSdkRuntimeState;
import com.mentra.bluetoothsdk.StreamStatusEvent;

/** Application-scoped owner for the single active Mentra SDK session. */
public final class MentraSdkRegistry {

    private static final String TAG = "MENTRA_STATE";
    private static final MentraConnectionStateMachine STATE = new MentraConnectionStateMachine();
    private static final StreamEventDeduplicator STREAM_EVENTS = new StreamEventDeduplicator();
    private static final MinimalStreamAttemptGate MINIMAL_STREAM_ATTEMPT = new MinimalStreamAttemptGate();
    private static MentraBluetoothSdk sdk;

    private static final MentraBluetoothSdkCallback OWNER_LISTENER = new MentraBluetoothSdkCallback() {
        @Override
        public void onStateChanged(MentraBluetoothState state) {
            STATE.recordCallback("state_changed");
            logState("SDK_STATE_CALLBACK");
        }

        @Override
        public void onSdkStateChanged(PhoneSdkRuntimeState state) {
            STATE.recordCallback("sdk_state_changed");
            logState("SDK_PHONE_STATE_CALLBACK");
        }

        @Override
        public void onGlassesChanged(GlassesRuntimeState glasses) {
            MentraConnectionStateMachine.State before = STATE.getState();
            STATE.recordCallback("glasses_changed:" + glasses.getConnection());
            if (glasses.getConnected() || glasses.getConnection().isConnected()) {
                STATE.onConnected();
            } else if (!glasses.getConnection().isBusy()) {
                STATE.onDisconnected();
            }
            logTransition(before, "SDK_CONNECTION_CALLBACK");
        }

        @Override
        public void onScanChanged(BluetoothScanState scan) {
            MentraConnectionStateMachine.State before = STATE.getState();
            STATE.recordCallback("scan_changed:" + (scan.getActive() ? "active" : "idle"));
            if (scan.getActive()) {
                STATE.onScanStarted();
            }
            logTransition(before, "SDK_SCAN_CALLBACK");
        }

        @Override
        public void onStreamStatus(StreamStatusEvent event) {
            MentraConnectionStateMachine.State before = STATE.getState();
            String status = event == null || event.getState() == null ? "UNKNOWN" : event.getState().name();
            long timestamp = System.currentTimeMillis();
            long startedAt = MINIMAL_STREAM_ATTEMPT.getStartedAtMs();
            Log.i("MENTRA_MINIMAL_STREAM_EVENT", "timestamp=" + timestamp
                    + " elapsedMs=" + (startedAt == 0L ? -1L : Math.max(0L, timestamp - startedAt))
                    + " thread=" + Thread.currentThread().getName()
                    + " source=application-listener"
                    + " class=" + (event == null ? "null" : event.getClass().getName())
                    + " state=" + status
                    + " status=" + (event == null ? "null" : event.getStatus())
                    + " resolvedConfig=" + (event == null ? "null" : event.getResolvedConfig())
                    + " values=" + (event == null ? "null" : event.getValues()));
            applyStreamStatus(event, "owner-listener");
            Log.i("MENTRA_STREAM_CALLBACK", "timestamp=" + System.currentTimeMillis()
                    + " status=" + status
                    + " streamId=" + (event == null ? "none" : event.getStreamId())
                    + " resolvedVideo=" + resolvedVideoSummary(event));
            logTransition(before, "SDK_STREAM_CALLBACK");
        }

        @Override
        public void onCameraStatus(CameraStatusEvent event) {
            String cameraState = event == null ? "unknown" : event.getState();
            STATE.onCameraStatus(cameraState);
            Log.i("MENTRA_CAMERA_CALLBACK", "timestamp=" + System.currentTimeMillis()
                    + " state=" + cameraState
                    + " error=" + (event == null || event.getErrorMessage() == null
                    ? "none" : event.getErrorCode() + ":" + event.getErrorMessage()));
            logState("SDK_CAMERA_CALLBACK");
        }

        @Override
        public void onMicPcm(MicPcmEvent event) {
            if (event != null && event.getPcm() != null) {
                GlassesMicBridge.getInstance().onPcmChunk(event.getPcm());
            }
        }

        @Override
        public void onError(BluetoothError error) {
            STATE.recordError(error == null ? "unknown SDK error" : error.getMessage());
            Log.e("MENTRA_ERROR", "operation=SDK_CALLBACK message=" + STATE.getLastError());
        }
    };

    private MentraSdkRegistry() {
    }

    public static synchronized MentraBluetoothSdk initialize(Context context) {
        if (sdk != null) {
            return sdk;
        }
        STATE.onSdkInitializing();
        Log.i(TAG, "timestamp=" + System.currentTimeMillis() + " action=SDK_INITIALIZE",
                new Throwable("Mentra SDK initialization caller"));
        sdk = MentraBluetoothSdk.create(
                context.getApplicationContext(),
                new MentraBluetoothSdkConfig(),
                OWNER_LISTENER
        );
        STATE.onSdkReady();
        logState("SDK_CREATED");
        return sdk;
    }

    public static synchronized MentraBluetoothSdk get() {
        if (MINIMAL_STREAM_ATTEMPT.isPending()) {
            Log.w(TAG, "SDK command access blocked while minimal startStream() is pending");
            return null;
        }
        return sdk;
    }

    public static MentraConnectionStateMachine state() {
        return STATE;
    }

    public static MinimalStreamAttemptGate minimalStreamAttempt() {
        return MINIMAL_STREAM_ATTEMPT;
    }

    public static synchronized void beginStreamAttempt() {
        STREAM_EVENTS.clear();
    }

    public static synchronized boolean applyStreamStatus(StreamStatusEvent event, String source) {
        if (event == null || event.getState() == null) {
            Log.w("MENTRA_STREAM_EVENT", "timestamp=" + System.currentTimeMillis()
                    + " source=" + source + " ignored=no_status");
            return false;
        }
        boolean hasResolvedVideo = event.getResolvedConfig() != null
                && event.getResolvedConfig().getVideo() != null;
        boolean shouldProcess = STREAM_EVENTS.shouldProcess(
                event.getStreamId(), event.getState().name(), hasResolvedVideo);
        Log.i("MENTRA_STREAM_EVENT", "timestamp=" + System.currentTimeMillis()
                + " source=" + source
                + " streamId=" + event.getStreamId()
                + " state=" + event.getState().name()
                + " resolvedVideo=" + hasResolvedVideo
                + " duplicate=" + !shouldProcess);
        if (shouldProcess) {
            STATE.onStreamStatus(event.getState().name(), hasResolvedVideo,
                    explicitlyInvalidVideo(event));
        }
        return shouldProcess;
    }

    public static synchronized void addListener(MentraBluetoothSdkCallback listener) {
        if (sdk != null && listener != null) {
            sdk.addListener(listener);
        }
    }

    public static synchronized void removeListener(MentraBluetoothSdkCallback listener) {
        if (sdk != null && listener != null) {
            sdk.removeListener(listener);
        }
    }

    public static synchronized MentraBluetoothSdk reset(Context context, String reason) {
        STREAM_EVENTS.clear();
        if (sdk != null) {
            Log.i(TAG, "timestamp=" + System.currentTimeMillis()
                    + " action=SDK_RESET_DISCONNECT reason=" + reason);
            try {
                sdk.disconnect();
            } catch (Throwable disconnectError) {
                Log.w(TAG, "SDK reset disconnect failed: " + disconnectError.getMessage(), disconnectError);
            }
            Log.i(TAG, "timestamp=" + System.currentTimeMillis()
                    + " action=SDK_RESET_CLOSE reason=" + reason);
            try {
                sdk.close();
            } finally {
                sdk = null;
            }
        }
        STATE.setSessionRequested(false);
        STATE.onDisconnected();
        MINIMAL_STREAM_ATTEMPT.reset();
        return initialize(context.getApplicationContext());
    }

    public static synchronized void close(String reason) {
        if (sdk == null) {
            return;
        }
        Log.i(TAG, "timestamp=" + System.currentTimeMillis() + " action=SDK_CLOSE reason=" + reason,
                new Throwable("Mentra SDK close caller"));
        sdk.close();
        sdk = null;
        STATE.setSessionRequested(false);
        STATE.onDisconnected();
    }

    private static void logState(String reason) {
        Log.i(TAG, "timestamp=" + System.currentTimeMillis()
                + " state=" + STATE.getState()
                + " reason=" + reason
                + " callback=" + STATE.getLastCallback());
    }

    private static String resolvedVideoSummary(StreamStatusEvent event) {
        if (event == null || event.getResolvedConfig() == null
                || event.getResolvedConfig().getVideo() == null) {
            return "none";
        }
        return event.getResolvedConfig().getVideo().getWidth() + "x"
                + event.getResolvedConfig().getVideo().getHeight()
                + "@" + event.getResolvedConfig().getVideo().getFps()
                + " bitrate=" + event.getResolvedConfig().getVideo().getBitrate()
                + " capture=" + event.getResolvedConfig().getVideo().getCaptureWidth() + "x"
                + event.getResolvedConfig().getVideo().getCaptureHeight();
    }

    private static boolean explicitlyInvalidVideo(StreamStatusEvent event) {
        if (event == null || event.getValues() == null) {
            return false;
        }
        String raw = String.valueOf(event.getValues()).toLowerCase();
        return raw.contains("video")
                && (raw.contains("invalid") || raw.contains("unsupported")
                || raw.contains("bad config"));
    }

    private static void logTransition(MentraConnectionStateMachine.State from, String reason) {
        Log.i(TAG, "timestamp=" + System.currentTimeMillis()
                + " from=" + from
                + " to=" + STATE.getState()
                + " reason=" + reason
                + " callback=" + STATE.getLastCallback());
    }
}
