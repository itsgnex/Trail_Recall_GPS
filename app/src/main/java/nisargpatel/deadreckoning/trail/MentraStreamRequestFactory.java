package nisargpatel.deadreckoning.trail;

import com.mentra.bluetoothsdk.StreamRequest;
import com.mentra.bluetoothsdk.StreamVideoConfig;

/** Builds SDK 0.1.20 stream requests without relying on omitted model defaults. */
public final class MentraStreamRequestFactory {
    public static final int WIDTH = 320;
    public static final int HEIGHT = 180;
    public static final int FPS = 5;
    public static final int BITRATE = 250_000;

    private MentraStreamRequestFactory() {
    }

    public static StreamRequest normal(String url, String streamId) {
        return videoOnly(url, streamId);
    }

    public static StreamRequest videoOnly(String url, String streamId) {
        return new StreamRequest(url, streamId, false, explicitVideo(), null);
    }

    private static StreamVideoConfig explicitVideo() {
        return new StreamVideoConfig(WIDTH, HEIGHT, BITRATE, FPS);
    }
}
