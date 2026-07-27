package nisargpatel.deadreckoning.trail;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class TrailSpeechPlaybackPlanTest {

    @Test
    public void suppliedAudioUrlPrecedesEventAndNativeTts() {
        assertEquals(
                TrailSpeechPlaybackPlan.Source.SUPPLIED_AUDIO_URL,
                TrailSpeechPlaybackPlan.first(
                        false, "/tts?phraseId=arrival", "event-1")
        );
    }

    @Test
    public void nativeTtsIsUsedWhenNoSavedOrCachedAudioExists() {
        assertEquals(
                TrailSpeechPlaybackPlan.Source.ANDROID_TTS,
                TrailSpeechPlaybackPlan.first(false, null, null)
        );
    }

    @Test
    public void localCommonAudioHasHighestPriority() {
        assertEquals(
                TrailSpeechPlaybackPlan.Source.COMMON_CACHE,
                TrailSpeechPlaybackPlan.first(
                        true, "/tts?phraseId=arrival", "event-1")
        );
    }
}
