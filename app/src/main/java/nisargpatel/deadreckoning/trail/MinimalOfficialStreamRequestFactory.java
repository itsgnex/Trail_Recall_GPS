package nisargpatel.deadreckoning.trail;

import com.mentra.bluetoothsdk.StreamRequest;

/** Exact minimal SDK 0.1.20 streaming request used only by the temporary diagnostic. */
public final class MinimalOfficialStreamRequestFactory {
    public static final String RTMP_URL = "rtmp://10.117.240.212:1935/live/mentra-live";
    private MinimalOfficialStreamRequestFactory() {
    }

    public static StreamRequest create(String streamId) {
        return MentraStreamRequestFactory.videoOnly(RTMP_URL, streamId);
    }
}
