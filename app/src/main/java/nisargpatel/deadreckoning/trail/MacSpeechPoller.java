package nisargpatel.deadreckoning.trail;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.util.Log;

import androidx.core.content.ContextCompat;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * While the glasses stream is active, poll the Mac for queued TTS so replies play
 * on glasses speakers even when the phone trail HTTP server (:8766) is unreachable.
 */
public final class MacSpeechPoller {

    private static final String TAG = "MacSpeechPoller";
    private static final AtomicBoolean running = new AtomicBoolean(false);
    private static Thread pollThread;
    private static volatile String ttsHealth = "not checked";

    private MacSpeechPoller() {
    }

    public static void start(Context context) {
        if (!running.compareAndSet(false, true)) {
            return;
        }
        Context app = context.getApplicationContext();
        pollThread = new Thread(() -> pollLoop(app), "MacSpeechPoller");
        pollThread.setDaemon(true);
        pollThread.start();
        Log.i(TAG, "started");
    }

    public static void stop() {
        running.set(false);
        if (pollThread != null) {
            pollThread.interrupt();
            pollThread = null;
        }
        Log.i(TAG, "stopped");
    }

    public static String healthStatus() {
        return ttsHealth;
    }

    private static void pollLoop(Context app) {
        while (running.get()) {
            try {
                URL url = new URL(MacConnectionConfig.ttsBaseUrl(app) + "/pending");
                HttpURLConnection connection = (HttpURLConnection) url.openConnection();
                connection.setConnectTimeout(4000);
                connection.setReadTimeout(6000);
                connection.setRequestMethod("GET");
                int code = connection.getResponseCode();
                ttsHealth = code >= 200 && code < 300 ? "reachable" : "HTTP " + code;
                if (code == 200) {
                    String body = readBody(connection);
                    String text = parsePendingText(body);
                    if (text != null && !text.isEmpty()) {
                        Log.i(TAG, "playing queued speech from Mac");
                        GlassesAudioPlayer.speak(app, text);
                    }
                }
                connection.disconnect();

                URL trailUrl = new URL(MacConnectionConfig.ttsBaseUrl(app) + "/pending-trail");
                HttpURLConnection trailConn = (HttpURLConnection) trailUrl.openConnection();
                trailConn.setConnectTimeout(4000);
                trailConn.setReadTimeout(6000);
                trailConn.setRequestMethod("GET");
                if (trailConn.getResponseCode() == 200) {
                    String action = parsePendingAction(readBody(trailConn));
                    if (action != null && !action.isEmpty()) {
                        Log.i(TAG, "running queued trail action: " + action);
                        dispatchTrailAction(app, action);
                    }
                }
                trailConn.disconnect();
            } catch (Throwable t) {
                ttsHealth = "unreachable";
                Log.d(TAG, "poll failed: " + t.getMessage());
            }
            try {
                Thread.sleep(700);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private static String readBody(HttpURLConnection connection) throws Exception {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8))) {
            StringBuilder builder = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                builder.append(line);
            }
            return builder.toString();
        }
    }

    private static String parsePendingText(String body) {
        if (body == null || body.isEmpty()) {
            return "";
        }
        try {
            JSONObject json = new JSONObject(body);
            return json.optString("text", "").trim();
        } catch (Exception ignored) {
            return "";
        }
    }

    private static String parsePendingAction(String body) {
        if (body == null || body.isEmpty()) {
            return "";
        }
        try {
            JSONObject json = new JSONObject(body);
            return json.optString("action", "").trim();
        } catch (Exception ignored) {
            return "";
        }
    }

    private static void dispatchTrailAction(Context app, String action) {
        String serviceAction;
        switch (action) {
            case "start":
                serviceAction = TrailRecordingService.ACTION_START;
                break;
            case "stop":
                serviceAction = TrailRecordingService.ACTION_STOP;
                break;
            case "navigate-back":
                serviceAction = TrailRecordingService.ACTION_NAVIGATE_BACK;
                break;
            default:
                return;
        }
        Intent intent = new Intent(app, TrailRecordingService.class);
        intent.setAction(serviceAction);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ContextCompat.startForegroundService(app, intent);
        } else {
            app.startService(intent);
        }
    }
}
