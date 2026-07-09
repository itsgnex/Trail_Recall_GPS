package nisargpatel.deadreckoning.trail;

import android.content.Context;

/**
 * Speaks short confirmations and navigation prompts on the glasses speakers.
 */
public final class TrailSpeakBus {

    private static Context appContext;

    private TrailSpeakBus() {
    }

    public static void init(Context context) {
        appContext = context.getApplicationContext();
    }

    public static void speak(String text) {
        if (appContext == null || text == null || text.isEmpty()) {
            return;
        }
        GlassesAudioPlayer.speak(appContext, text);
    }
}
