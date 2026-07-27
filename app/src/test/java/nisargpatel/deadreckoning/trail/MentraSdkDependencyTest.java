package nisargpatel.deadreckoning.trail;

import com.mentra.bluetoothsdk.BluetoothSdkException;
import com.mentra.bluetoothsdk.StreamRequest;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

public class MentraSdkDependencyTest {

    @Test
    public void nativeSdkExceptionDoesNotRequireExpoModules() {
        assertEquals(IllegalStateException.class, BluetoothSdkException.class.getSuperclass());
    }

    @Test
    public void videoOnlyDiagnosticUsesExplicitVideoAndDisablesSound() {
        StreamRequest request = MentraStreamRequestFactory.videoOnly(
                "rtmp://10.117.240.212:1935/live/mentra-live",
                "diagnostic");

        assertFalse(request.getSound());
        assertNotNull(request.getVideo());
        assertNull(request.getAudio());
        assertNotNull(request.toMap().get("video"));
        assertEquals(false, request.toMap().get("sound"));
    }
}
