package nisargpatel.deadreckoning.trail;

import android.content.Context;
import android.util.Log;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Narrow control-plane bridge for temporary Android-owned decision prompts. */
public final class MacInteractionBridge {
    private static final String TAG = "MacInteractionBridge";
    private static final String REASON = "android_decision_point";
    private static final ExecutorService REQUESTS = Executors.newSingleThreadExecutor();

    private MacInteractionBridge() {
    }

    public static void pause(Context context) {
        post(context, "/interaction/pause");
    }

    public static void resume(Context context) {
        post(context, "/interaction/resume");
    }

    private static void post(Context context, String path) {
        Context app = context.getApplicationContext();
        REQUESTS.execute(() -> {
            HttpURLConnection connection = null;
            try {
                connection = (HttpURLConnection) new URL(MacConnectionConfig.ttsBaseUrl(app) + path).openConnection();
                byte[] body = ("{\"reason\":\"" + REASON + "\"}").getBytes(StandardCharsets.UTF_8);
                connection.setConnectTimeout(2000);
                connection.setReadTimeout(2000);
                connection.setRequestMethod("POST");
                connection.setDoOutput(true);
                connection.setFixedLengthStreamingMode(body.length);
                connection.setRequestProperty("Content-Type", "application/json");
                try (OutputStream out = connection.getOutputStream()) {
                    out.write(body);
                }
                Log.i(TAG, path + " HTTP " + connection.getResponseCode());
            } catch (Exception error) {
                Log.w(TAG, path + " failed: " + error.getMessage());
            } finally {
                if (connection != null) connection.disconnect();
            }
        });
    }
}
