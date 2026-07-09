package nisargpatel.deadreckoning.trail;

import com.mentra.bluetoothsdk.MentraBluetoothSdk;

/** Keeps Mentra SDK reachable for trail TTS while streaming, even if the UI activity pauses. */
public final class MentraSdkRegistry {

    private static MentraBluetoothSdk sdk;

    private MentraSdkRegistry() {
    }

    public static void set(MentraBluetoothSdk value) {
        sdk = value;
    }

    public static MentraBluetoothSdk get() {
        return sdk;
    }
}
