package nisargpatel.deadreckoning.trail;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class MentraConnectionStateMachineTest {

    @Test
    public void startIsNotOptimisticallyStreaming() {
        MentraConnectionStateMachine state = connectedState();

        assertTrue(state.requestStart("USER_START", true, true));

        assertEquals(MentraConnectionStateMachine.State.STREAM_STARTING, state.getState());
        assertEquals(MentraConnectionStateMachine.CameraState.CAMERA_UNKNOWN, state.getCameraState());
        assertFalse(state.isStreaming());
        assertFalse(state.isLive());
    }

    @Test
    public void duplicateStartsDoNotSendDuplicateStreamCommands() {
        MentraConnectionStateMachine state = connectedState();

        assertTrue(state.requestStart("USER_START", true, true));
        assertFalse(state.requestStart("DUPLICATE", true, true));
        assertTrue(state.isStreamCommandSent());
    }

    @Test
    public void videoDisabledConfigurationIsRejected() {
        MentraConnectionStateMachine state = connectedState();

        assertFalse(state.requestStart("BAD_CONFIG", false, false));

        assertEquals(MentraConnectionStateMachine.State.CONNECTED, state.getState());
        assertEquals("Stream video must be enabled.", state.getLastError());
    }

    @Test
    public void videoOnlyModeEnablesVideoAndDisablesAudio() {
        MentraConnectionStateMachine state = connectedState();

        assertTrue(state.requestStart("VIDEO_ONLY", true, false));

        assertTrue(state.isVideoEnabled());
        assertFalse(state.isAudioEnabled());
    }

    @Test
    public void initializingKeepsOnlySdkStreamStarting() {
        MentraConnectionStateMachine state = connectedState();
        state.requestStart("USER_START", true, true);

        state.onStreamStatus("INITIALIZING", false);

        assertEquals(MentraConnectionStateMachine.State.STREAM_STARTING, state.getState());
        assertEquals(MentraConnectionStateMachine.CameraState.CAMERA_UNKNOWN, state.getCameraState());
    }

    @Test
    public void lateInitializingDoesNotDowngradeConfirmedStreaming() {
        MentraConnectionStateMachine state = connectedState();
        state.requestStart("USER_START", true, true);
        state.onStreamStatus("STREAMING", false);

        state.onStreamStatus("INITIALIZING", false);

        assertEquals(MentraConnectionStateMachine.State.STREAMING, state.getState());
        assertEquals(MentraConnectionStateMachine.VideoConfigState.NOT_PROVIDED,
                state.getVideoConfigState());
    }

    @Test
    public void resolvedVideoMetadataDoesNotRegressWhenLaterCopyOmitsIt() {
        MentraConnectionStateMachine state = connectedState();
        state.requestStart("USER_START", true, true);
        state.onStreamStatus("STREAMING", true);

        state.onStreamStatus("STREAMING", false);

        assertEquals(MentraConnectionStateMachine.State.STREAMING, state.getState());
        assertEquals(MentraConnectionStateMachine.VideoConfigState.RESOLVED,
                state.getVideoConfigState());
    }

    @Test
    public void reconnectingIsNeverMappedToStreaming() {
        MentraConnectionStateMachine state = streamingState();

        state.onStreamStatus("RECONNECTING", true);

        assertEquals(MentraConnectionStateMachine.State.STREAM_STARTING, state.getState());
        assertFalse(state.isStreaming());
        assertFalse(state.isLive());
    }

    @Test
    public void reconnectingKeepsExistingSessionAndRejectsDuplicateStart() {
        MentraConnectionStateMachine state = streamingState();

        state.onStreamStatus("RECONNECTING", false);

        assertTrue(state.isReconnectInProgress());
        assertTrue(state.isStreamCommandSent());
        assertEquals(MentraConnectionStateMachine.VideoConfigState.RESOLVED,
                state.getVideoConfigState());
        assertFalse(state.requestStart("CONNECTED_CALLBACK", true, true));
    }

    @Test
    public void reconnectFailureRequiresExactlyOneManualRetry() {
        MentraConnectionStateMachine state = streamingState();
        state.onStreamStatus("RECONNECTING", false);

        state.onStreamStatus("RECONNECT_FAILED", false);

        assertEquals(MentraConnectionStateMachine.State.ERROR, state.getState());
        assertTrue(state.isManualRetryRequired());
        assertEquals("Stream reconnect failed. Tap Start stream once to retry manually.",
                state.getLastError());
        assertFalse(state.requestStart("CONNECTED_CALLBACK", true, true));
        assertTrue(state.requestManualRetry("USER_START", true, true));
        assertEquals(MentraConnectionStateMachine.State.STREAM_STARTING, state.getState());
        assertFalse(state.isManualRetryRequired());
        assertFalse(state.requestManualRetry("USER_START", true, true));
    }

    @Test
    public void streamingWithoutResolvedVideoIsStreamingWithMissingVideoConfig() {
        MentraConnectionStateMachine state = connectedState();
        state.requestStart("USER_START", true, true);

        state.onStreamStatus("STREAMING", false);

        assertEquals(MentraConnectionStateMachine.State.STREAMING, state.getState());
        assertEquals(MentraConnectionStateMachine.VideoConfigState.NOT_PROVIDED, state.getVideoConfigState());
        assertEquals(MentraConnectionStateMachine.CameraState.CAMERA_UNKNOWN, state.getCameraState());
        assertEquals("SDK reports streaming, but video configuration was not supplied.", state.getLastError());
    }

    @Test
    public void resolvedVideoDoesNotRequireCameraStatusAndDoesNotConfirmRtmpPublisher() {
        MentraConnectionStateMachine state = connectedState();
        state.requestStart("USER_START", true, true);

        state.onStreamStatus("STREAMING", true);

        assertEquals(MentraConnectionStateMachine.State.STREAMING, state.getState());
        assertEquals(MentraConnectionStateMachine.VideoConfigState.RESOLVED, state.getVideoConfigState());
        assertEquals(MentraConnectionStateMachine.PublishState.CHECKING, state.getPublishState());
        assertFalse(state.isLive());
    }

    @Test
    public void fullSystemIsLiveOnlyAfterPublisherConfirmation() {
        MentraConnectionStateMachine state = streamingState();

        state.onPublishConfirmed();

        assertEquals(MentraConnectionStateMachine.PublishState.CONFIRMED, state.getPublishState());
        assertTrue(state.isLive());
    }

    @Test
    public void cameraTimeoutDoesNotOverwriteValidSdkStreamingState() {
        MentraConnectionStateMachine state = connectedState();
        state.requestStart("USER_START", true, true);
        state.onStreamStatus("STREAMING", false);

        state.onCameraActivationTimeout();

        assertEquals(MentraConnectionStateMachine.State.STREAMING, state.getState());
        assertEquals(MentraConnectionStateMachine.VideoConfigState.NOT_PROVIDED, state.getVideoConfigState());
        assertEquals("SDK reports streaming, but video configuration was not supplied.", state.getLastError());
    }

    @Test
    public void streamCallbackLossProducesSpecificTimeout() {
        MentraConnectionStateMachine state = connectedState();
        state.requestStart("USER_START", true, true);

        state.onStreamActivationTimeout();

        assertEquals(MentraConnectionStateMachine.State.ERROR, state.getState());
        assertEquals("Stream callback did not confirm streaming within 35 seconds.", state.getLastError());
    }

    @Test
    public void genericStreamErrorDoesNotInventInvalidVideoConfiguration() {
        MentraConnectionStateMachine state = connectedState();
        state.requestStart("USER_START", true, true);

        state.onStreamStatus("ERROR", false, false);

        assertEquals(MentraConnectionStateMachine.State.ERROR, state.getState());
        assertEquals(MentraConnectionStateMachine.VideoConfigState.UNKNOWN, state.getVideoConfigState());
    }

    @Test
    public void explicitInvalidVideoErrorMarksVideoConfigurationInvalid() {
        MentraConnectionStateMachine state = connectedState();
        state.requestStart("USER_START", true, true);

        state.onStreamStatus("ERROR", false, true);

        assertEquals(MentraConnectionStateMachine.VideoConfigState.INVALID, state.getVideoConfigState());
    }

    @Test
    public void stopMovesOnlyStreamLifecycleToStoppingThenConnected() {
        MentraConnectionStateMachine state = streamingState();

        assertTrue(state.requestStop("USER_STOP"));
        assertEquals(MentraConnectionStateMachine.State.STREAM_STOPPING, state.getState());
        assertEquals(MentraConnectionStateMachine.CameraState.CAMERA_UNKNOWN, state.getCameraState());

        state.onStreamStatus("STOPPED", false);
        assertEquals(MentraConnectionStateMachine.State.CONNECTED, state.getState());
        assertEquals(MentraConnectionStateMachine.CameraState.CAMERA_UNKNOWN, state.getCameraState());
    }

    @Test
    public void inconsistentStreamCanStillBeStopped() {
        MentraConnectionStateMachine state = connectedState();
        state.requestStart("USER_START", true, true);
        state.onStreamStatus("STREAMING", false);

        assertTrue(state.requestStop("DIAGNOSTIC_STOP"));
        assertEquals(MentraConnectionStateMachine.State.STREAM_STOPPING, state.getState());
    }

    @Test
    public void publisherTimeoutDoesNotClaimLive() {
        MentraConnectionStateMachine state = streamingState();

        state.onPublishTimeout();

        assertEquals(MentraConnectionStateMachine.PublishState.NOT_DETECTED, state.getPublishState());
        assertFalse(state.isLive());
        assertEquals("SDK stream is active, but no RTMP publisher was detected.", state.getLastError());
    }

    @Test
    public void missingPublisherRemainsSeparateFromSdkStreaming() {
        MentraConnectionStateMachine state = connectedState();
        state.requestStart("USER_START", true, true);
        state.onStreamStatus("STREAMING", false);

        state.onPublishTimeout();

        assertEquals(MentraConnectionStateMachine.State.STREAMING, state.getState());
        assertEquals(MentraConnectionStateMachine.VideoConfigState.NOT_PROVIDED, state.getVideoConfigState());
        assertEquals(MentraConnectionStateMachine.PublishState.NOT_DETECTED, state.getPublishState());
    }

    @Test
    public void cameraStatusEventIsIrrelevantToStreamSuccess() {
        MentraConnectionStateMachine state = connectedState();
        state.requestStart("USER_START", true, true);
        state.onStreamStatus("STREAMING", true);

        state.onCameraStatus("ERROR");

        assertTrue(state.isStreaming());
        assertEquals(MentraConnectionStateMachine.VideoConfigState.RESOLVED, state.getVideoConfigState());
        assertTrue(state.isStreamCallbackReceived());
    }

    @Test
    public void cameraStatusCallbackMapsOfficialWarmupStates() {
        MentraConnectionStateMachine state = connectedState();

        state.onCameraStatus("warming");
        assertEquals(MentraConnectionStateMachine.CameraState.CAMERA_STARTING, state.getCameraState());
        state.onCameraStatus("ready");
        assertEquals(MentraConnectionStateMachine.CameraState.CAMERA_READY, state.getCameraState());
        state.onCameraStatus("stopped");
        assertEquals(MentraConnectionStateMachine.CameraState.CAMERA_STOPPED, state.getCameraState());
    }

    @Test
    public void recreationDoesNotResetSessionState() {
        MentraConnectionStateMachine state = streamingState();
        state.setSessionRequested(true);
        MentraConnectionStateMachine sameSession = state;

        assertTrue(sameSession.isSessionRequested());
        assertEquals(MentraConnectionStateMachine.State.STREAMING, sameSession.getState());
        assertEquals(MentraConnectionStateMachine.VideoConfigState.RESOLVED,
                sameSession.getVideoConfigState());
    }

    @Test
    public void sdkReadyCannotOverwriteAnEarlyConnectedCallback() {
        MentraConnectionStateMachine state = new MentraConnectionStateMachine();
        state.onSdkInitializing();
        state.onConnected();
        state.onSdkReady();
        assertEquals(MentraConnectionStateMachine.State.CONNECTED, state.getState());
    }

    private static MentraConnectionStateMachine streamingState() {
        MentraConnectionStateMachine state = connectedState();
        state.requestStart("USER_START", true, true);
        state.onStreamStatus("STREAMING", true);
        return state;
    }

    private static MentraConnectionStateMachine connectedState() {
        MentraConnectionStateMachine state = new MentraConnectionStateMachine();
        state.onSdkInitializing();
        state.onSdkReady();
        state.onConnectRequested();
        state.onConnected();
        return state;
    }
}
