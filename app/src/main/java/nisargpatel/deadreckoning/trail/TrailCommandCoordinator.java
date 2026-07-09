package nisargpatel.deadreckoning.trail;

import android.content.Context;
import android.content.Intent;
import android.os.Build;

import androidx.core.content.ContextCompat;

/**
 * Keeps the voice-command HTTP listener and trail recording service available
 * while the app is in use (phone in pocket during a glasses session).
 */
public final class TrailCommandCoordinator {

    private TrailCommandCoordinator() {
    }

    public static void ensureRunning(Context context) {
        Context app = context.getApplicationContext();
        TrailSpeakBus.init(app);
        Intent serviceIntent = new Intent(app, TrailRecordingService.class);
        serviceIntent.setAction(TrailRecordingService.ACTION_ENSURE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ContextCompat.startForegroundService(app, serviceIntent);
        } else {
            app.startService(serviceIntent);
        }
        TrailCommandServer.getInstance().start(app);
    }

    public static void stop(Context context) {
        TrailCommandServer.getInstance().stop();
        context.getApplicationContext().stopService(new Intent(context, TrailRecordingService.class));
    }
}
