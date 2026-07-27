package nisargpatel.deadreckoning.trail;

public final class MentraConnectionStateMachine {

    public enum State {
        SDK_UNINITIALIZED,
        SDK_INITIALIZING,
        SDK_READY,
        SCANNING,
        CONNECTING,
        CONNECTED,
        STREAM_STARTING,
        STREAMING,
        STREAM_STOPPING,
        DISCONNECTED,
        ERROR
    }

    public enum CameraState {
        CAMERA_UNKNOWN,
        CAMERA_STARTING,
        CAMERA_UNCONFIRMED,
        CAMERA_READY,
        CAMERA_ACTIVE,
        CAMERA_STOPPING,
        CAMERA_STOPPED,
        CAMERA_ERROR
    }

    public enum PublishState {
        NOT_CHECKED,
        CHECKING,
        CONFIRMED,
        NOT_DETECTED,
        UNREACHABLE
    }

    public enum VideoConfigState {
        UNKNOWN,
        RESOLVED,
        NOT_PROVIDED,
        INVALID
    }

    private State state = State.SDK_UNINITIALIZED;
    private CameraState cameraState = CameraState.CAMERA_UNKNOWN;
    private VideoConfigState videoConfigState = VideoConfigState.UNKNOWN;
    private PublishState publishState = PublishState.NOT_CHECKED;
    private boolean sessionRequested;
    private boolean cameraCommandSent;
    private boolean cameraCallbackReceived;
    private boolean streamCommandSent;
    private boolean streamCallbackReceived;
    private boolean videoEnabled;
    private boolean audioEnabled;
    private boolean reconnectInProgress;
    private boolean manualRetryRequired;
    private String lastReason = "not started";
    private String lastCallback = "none";
    private String lastError = "none";
    private String microphoneState = "disabled";

    public synchronized State getState() {
        return state;
    }

    public synchronized boolean isSessionRequested() {
        return sessionRequested;
    }

    public synchronized void setSessionRequested(boolean requested) {
        sessionRequested = requested;
    }

    public synchronized boolean isStreaming() {
        return state == State.STREAMING;
    }

    public synchronized boolean isLive() {
        return state == State.STREAMING
                && publishState == PublishState.CONFIRMED;
    }

    public synchronized boolean isStreamActive() {
        return state == State.STREAM_STARTING || state == State.STREAMING || state == State.STREAM_STOPPING;
    }

    public synchronized void onSdkInitializing() {
        transition(State.SDK_INITIALIZING, "SDK_INITIALIZE");
    }

    public synchronized void onSdkReady() {
        if (state == State.SDK_UNINITIALIZED || state == State.SDK_INITIALIZING) {
            transition(State.SDK_READY, "SDK_READY");
        }
    }

    public synchronized void onScanStarted() {
        if (!isStreamActive()) {
            transition(State.SCANNING, "SCAN_STARTED");
        }
    }

    public synchronized void onConnectRequested() {
        if (!isStreamActive()) {
            transition(State.CONNECTING, "CONNECT_REQUESTED");
        }
    }

    public synchronized void onConnected() {
        if (!isStreamActive() && !(state == State.ERROR && streamCommandSent)) {
            transition(State.CONNECTED, "SDK_CONNECTED_CALLBACK");
        }
    }

    public synchronized void onDisconnected() {
        cameraState = CameraState.CAMERA_UNKNOWN;
        videoConfigState = VideoConfigState.UNKNOWN;
        publishState = PublishState.NOT_CHECKED;
        streamCommandSent = false;
        reconnectInProgress = false;
        manualRetryRequired = false;
        transition(State.DISCONNECTED, "SDK_DISCONNECTED_CALLBACK");
    }

    public synchronized boolean requestStart(String reason) {
        return requestStart(reason, true, true);
    }

    public synchronized boolean requestStart(String reason, boolean video, boolean audio) {
        if (state != State.CONNECTED || !video) {
            if (!video) {
                recordError("Stream video must be enabled.");
            }
            return false;
        }
        return beginStart(reason, audio);
    }

    public synchronized boolean requestManualRetry(String reason, boolean video, boolean audio) {
        if (state != State.ERROR || !manualRetryRequired || !video) {
            return false;
        }
        return beginStart(reason, audio);
    }

    private boolean beginStart(String reason, boolean audio) {
        videoEnabled = true;
        audioEnabled = audio;
        cameraCommandSent = false;
        cameraCallbackReceived = false;
        streamCommandSent = true;
        streamCallbackReceived = false;
        videoConfigState = VideoConfigState.UNKNOWN;
        publishState = PublishState.NOT_CHECKED;
        reconnectInProgress = false;
        manualRetryRequired = false;
        lastError = "none";
        transition(State.STREAM_STARTING, reason);
        return true;
    }

    public synchronized boolean requestStop(String reason) {
        if (state != State.STREAMING && !(state == State.ERROR && streamCommandSent)) {
            return false;
        }
        transition(State.STREAM_STOPPING, reason);
        return true;
    }

    public synchronized void onStreamStatus(String status) {
        onStreamStatus(status, false);
    }

    public synchronized void onStreamStatus(String status, boolean hasResolvedVideo) {
        onStreamStatus(status, hasResolvedVideo, false);
    }

    public synchronized void onStreamStatus(String status, boolean hasResolvedVideo,
                                            boolean invalidVideoConfiguration) {
        String normalized = status == null ? "" : status.trim().toUpperCase();
        lastCallback = "stream_status:" + normalized;
        streamCallbackReceived = true;
        switch (normalized) {
            case "INITIALIZING":
                if (state != State.STREAMING) {
                    videoConfigState = VideoConfigState.UNKNOWN;
                    transition(State.STREAM_STARTING, "SDK_CALLBACK");
                }
                break;
            case "STREAMING":
            case "RECONNECTED":
                reconnectInProgress = false;
                manualRetryRequired = false;
                if (hasResolvedVideo) {
                    videoConfigState = VideoConfigState.RESOLVED;
                    lastError = "none";
                } else if (videoConfigState != VideoConfigState.RESOLVED) {
                    videoConfigState = VideoConfigState.NOT_PROVIDED;
                    recordError("SDK reports streaming, but video configuration was not supplied.");
                }
                if (publishState != PublishState.CONFIRMED) {
                    publishState = PublishState.CHECKING;
                }
                transition(State.STREAMING, "SDK_CALLBACK");
                break;
            case "RECONNECTING":
                reconnectInProgress = true;
                publishState = PublishState.CHECKING;
                transition(State.STREAM_STARTING, "SDK_RECONNECTING");
                break;
            case "STOPPING":
                transition(State.STREAM_STOPPING, "SDK_CALLBACK");
                break;
            case "STOPPED":
                videoConfigState = VideoConfigState.UNKNOWN;
                publishState = PublishState.NOT_CHECKED;
                streamCommandSent = false;
                reconnectInProgress = false;
                manualRetryRequired = false;
                transition(State.CONNECTED, "SDK_CALLBACK");
                break;
            case "RECONNECT_FAILED":
                reconnectInProgress = false;
                streamCommandSent = false;
                manualRetryRequired = true;
                recordError("Stream reconnect failed. Tap Start stream once to retry manually.");
                transition(State.ERROR, "SDK_RECONNECT_FAILED");
                break;
            case "ERROR":
                if (invalidVideoConfiguration) {
                    videoConfigState = VideoConfigState.INVALID;
                }
                if (reconnectInProgress) {
                    reconnectInProgress = false;
                    streamCommandSent = false;
                    manualRetryRequired = true;
                    recordError("Stream reconnect failed. Tap Start stream once to retry manually.");
                    transition(State.ERROR, "SDK_RECONNECT_FAILED");
                } else {
                    fail("stream_status:" + normalized);
                }
                break;
            default:
                fail("invalid_stream_status:" + normalized);
                break;
        }
    }

    public synchronized void onCameraStatus(String value) {
        String normalized = value == null ? "" : value.trim().toUpperCase();
        lastCallback = "camera_status:" + normalized;
        cameraCallbackReceived = true;
        switch (normalized) {
            case "WARMING":
            case "STARTING":
                cameraState = CameraState.CAMERA_STARTING;
                break;
            case "READY":
                cameraState = CameraState.CAMERA_READY;
                break;
            case "ACTIVE":
                cameraState = CameraState.CAMERA_ACTIVE;
                break;
            case "STOPPING":
                cameraState = CameraState.CAMERA_STOPPING;
                break;
            case "STOPPED":
                cameraState = CameraState.CAMERA_STOPPED;
                break;
            case "ERROR":
                cameraState = CameraState.CAMERA_ERROR;
                break;
            default:
                cameraState = CameraState.CAMERA_UNKNOWN;
                break;
        }
    }

    public synchronized void onCameraActivationTimeout() {
        if (state == State.STREAMING) {
            return;
        }
        if (cameraState == CameraState.CAMERA_STARTING) {
            cameraState = CameraState.CAMERA_ERROR;
            fail("Camera did not become active within 30 seconds.");
        }
    }

    public synchronized void onStreamActivationTimeout() {
        if (state == State.STREAM_STARTING) {
            fail("Stream callback did not confirm streaming within 35 seconds.");
        }
    }

    public synchronized void onPublishConfirmed() {
        if (state == State.STREAMING) {
            publishState = PublishState.CONFIRMED;
        }
    }

    public synchronized void onPublishTimeout() {
        if (publishState == PublishState.CHECKING) {
            publishState = PublishState.NOT_DETECTED;
            recordError("SDK stream is active, but no RTMP publisher was detected.");
        }
    }

    public synchronized void onPublishUnreachable() {
        if (publishState == PublishState.CHECKING) {
            publishState = PublishState.UNREACHABLE;
            recordError("RTMP publisher check could not reach MediaMTX.");
        }
    }

    public synchronized void recordCallback(String callback) {
        lastCallback = callback == null ? "unknown" : callback;
    }

    public synchronized void setCameraState(String value) {
        onCameraStatus(value);
    }

    public synchronized void setMicrophoneState(String value) {
        microphoneState = value == null || value.isEmpty() ? "unknown" : value;
    }

    public synchronized void recordError(String message) {
        lastError = message == null || message.isEmpty() ? "unknown" : message;
    }

    public synchronized void fail(String message) {
        recordError(message);
        transition(State.ERROR, "ERROR");
    }

    public synchronized String getLastReason() {
        return lastReason;
    }

    public synchronized String getLastCallback() {
        return lastCallback;
    }

    public synchronized String getLastError() {
        return lastError;
    }

    public synchronized CameraState getCameraState() {
        return cameraState;
    }

    public synchronized VideoConfigState getVideoConfigState() {
        return videoConfigState;
    }

    public synchronized PublishState getPublishState() {
        return publishState;
    }

    public synchronized String getMicrophoneState() {
        return microphoneState;
    }

    public synchronized boolean isCameraCommandSent() {
        return cameraCommandSent;
    }

    public synchronized boolean isCameraCallbackReceived() {
        return cameraCallbackReceived;
    }

    public synchronized boolean isStreamCommandSent() {
        return streamCommandSent;
    }

    public synchronized boolean isStreamCallbackReceived() {
        return streamCallbackReceived;
    }

    public synchronized boolean isVideoEnabled() {
        return videoEnabled;
    }

    public synchronized boolean isAudioEnabled() {
        return audioEnabled;
    }

    public synchronized boolean isReconnectInProgress() {
        return reconnectInProgress;
    }

    public synchronized boolean isManualRetryRequired() {
        return manualRetryRequired;
    }

    private void transition(State next, String reason) {
        state = next;
        lastReason = reason;
    }
}
