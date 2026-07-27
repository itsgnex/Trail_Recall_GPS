package nisargpatel.deadreckoning.trail;

public final class TrailSpeechPlaybackPlan {

    public enum Source {
        COMMON_CACHE,
        SUPPLIED_AUDIO_URL,
        EVENT_AUDIO_URL,
        ANDROID_TTS,
        LEGACY_MAC_TEXT
    }

    private TrailSpeechPlaybackPlan() {
    }

    public static Source first(boolean commonCacheHit, String suppliedAudioUrl, String eventId) {
        if (commonCacheHit) {
            return Source.COMMON_CACHE;
        }
        if (notEmpty(suppliedAudioUrl)) {
            return Source.SUPPLIED_AUDIO_URL;
        }
        if (notEmpty(eventId)) {
            return Source.EVENT_AUDIO_URL;
        }
        return Source.ANDROID_TTS;
    }

    private static boolean notEmpty(String value) {
        return value != null && !value.trim().isEmpty();
    }
}
