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
        GlassesAudioPlayer.prepareLocal(appContext);
    }

    public static void speak(String text) {
        if (appContext == null || text == null || text.isEmpty()) {
            return;
        }
        GlassesAudioPlayer.speakLatest(appContext, text, null);
    }

    public static long speakLatest(String text, GlassesAudioPlayer.SpeechStartListener listener) {
        if (appContext == null || text == null || text.isEmpty()) {
            return -1L;
        }
        return GlassesAudioPlayer.speakLatest(appContext, text, listener);
    }

    public static long speakUrgentlyLatest(String text, GlassesAudioPlayer.SpeechStartListener listener) {
        if (appContext == null || text == null || text.isEmpty()) {
            return -1L;
        }
        return GlassesAudioPlayer.speakLocalLatest(appContext, text, listener);
    }
}
