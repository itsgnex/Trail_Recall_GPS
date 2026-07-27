package nisargpatel.deadreckoning.trail;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.MediaPlayer;
import android.media.AudioTrack;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.util.Log;

import com.mentra.bluetoothsdk.MentraBluetoothSdk;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Plays TTS audio on Mentra Live glasses via the Mac backend.
 * Mentra docs: normal MediaPlayer (USAGE_MEDIA) + setOwnAppAudioPlaying on the main thread.
 */
public final class GlassesAudioPlayer {

    private static final String TAG = "GlassesAudioPlayer";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static MediaPlayer activePlayer;
    private static TextToSpeech androidTts;
    private static volatile boolean androidTtsReady;
    private static boolean androidTtsWarmUpRequested;
    private static boolean androidTtsWarmedUp;
    private static volatile boolean playbackRouteWarmedUp;
    private static long speechGeneration;

    public interface SpeechStartListener {
        void onSpeechStart(String text, long requestedAtMillis, long startedAtMillis);
    }

    public interface SpeechCompletionListener {
        void onSpeechComplete();
    }

    private GlassesAudioPlayer() {
    }

    public static void saveMacHost(Context context, String streamOrHost) {
        MacConnectionConfig.saveHost(context, streamOrHost);
    }

    public static void speak(Context context, String text) {
        speakInternal(context, text, null, false);
    }

    public static void speakCached(Context context, String text, String eventId, String audioUrl,
                                   long receivedAtMillis) {
        if (text == null || text.trim().isEmpty()) {
            return;
        }
        Context app = context.getApplicationContext();
        String trimmed = text.trim();
        String resolvedUrl = resolveCachedAudioUrl(app, eventId, audioUrl);
        Log.i(TAG, "cached audio URL received eventId=" + safe(eventId) + " url=" + resolvedUrl);
        new Thread(() -> {
            try {
                long downloadStartedAt = System.currentTimeMillis();
                Log.i(TAG, "cached audio download start eventId=" + safe(eventId) + " url=" + resolvedUrl);
                byte[] wav = fetchAudioUrl(resolvedUrl);
                Log.i(TAG, "cached audio download end eventId=" + safe(eventId)
                        + " bytes=" + wav.length
                        + " durationMs=" + (System.currentTimeMillis() - downloadStartedAt));
                File tempFile = File.createTempFile("glass-audio-", ".wav", app.getCacheDir());
                try (FileOutputStream out = new FileOutputStream(tempFile)) {
                    out.write(wav);
                }
                queueWavPlayback(
                        app, tempFile, trimmed, receivedAtMillis, eventId, null, true);
            } catch (Throwable t) {
                Log.w(TAG, "cached Mac TTS unavailable, using phone TTS: " + t.getMessage());
                MAIN.post(() -> speakWithAndroidTts(app, trimmed, receivedAtMillis, null));
            }
        }, "GlassesCachedAudio").start();
    }

    public static void speakPreferred(Context context, String text, String phraseId, String eventId,
                                      String audioUrl, long receivedAtMillis) {
        if (text == null || text.trim().isEmpty()) {
            return;
        }
        Context app = context.getApplicationContext();
        String trimmed = text.trim();
        Log.i(TAG, "speech command received eventId=" + safe(eventId));
        Log.i(TAG, "phraseId received phraseId=" + safe(phraseId));
        new Thread(() -> {
            CommonAudioCache cache = commonAudioCache(app);
            File commonFile = phraseId == null || phraseId.trim().isEmpty()
                    ? null : cache.getValid(phraseId);
            TrailSpeechPlaybackPlan.Source source = TrailSpeechPlaybackPlan.first(
                    commonFile != null, audioUrl, eventId);
            if (source == TrailSpeechPlaybackPlan.Source.COMMON_CACHE) {
                Log.i(TAG, "COMMON_AUDIO_ANDROID_HIT phraseId=" + phraseId);
                Log.i(TAG, "local file path phraseId=" + phraseId
                        + " path=" + commonFile.getAbsolutePath());
                queueWavPlayback(
                        app, commonFile, trimmed, receivedAtMillis, eventId, phraseId, false);
                return;
            }
            if (phraseId != null && !phraseId.trim().isEmpty()) {
                Log.i(TAG, "COMMON_AUDIO_ANDROID_MISS phraseId=" + phraseId);
            }
            if (source == TrailSpeechPlaybackPlan.Source.SUPPLIED_AUDIO_URL
                    || source == TrailSpeechPlaybackPlan.Source.EVENT_AUDIO_URL) {
                String resolvedUrl = resolveCachedAudioUrl(app, eventId, audioUrl);
                try {
                    if (phraseId != null && !phraseId.trim().isEmpty()) {
                        File downloaded = cache.getOrDownload(phraseId, () -> {
                            long startedAt = System.currentTimeMillis();
                            Log.i(TAG, "download start phraseId=" + phraseId + " url=" + resolvedUrl);
                            byte[] wav = fetchAudioUrl(resolvedUrl);
                            Log.i(TAG, "download end phraseId=" + phraseId
                                    + " bytes=" + wav.length
                                    + " durationMs=" + (System.currentTimeMillis() - startedAt));
                            return wav;
                        });
                        Log.i(TAG, "local file path phraseId=" + phraseId
                                + " path=" + downloaded.getAbsolutePath());
                        queueWavPlayback(
                                app, downloaded, trimmed, receivedAtMillis,
                                eventId, phraseId, false);
                    } else {
                        long startedAt = System.currentTimeMillis();
                        Log.i(TAG, "download start eventId=" + safe(eventId)
                                + " url=" + resolvedUrl);
                        byte[] wav = fetchAudioUrl(resolvedUrl);
                        Log.i(TAG, "download end eventId=" + safe(eventId)
                                + " bytes=" + wav.length
                                + " durationMs=" + (System.currentTimeMillis() - startedAt));
                        if (!CommonAudioCache.isValidWav(wav)) {
                            throw new IllegalStateException("Downloaded event audio is not a valid WAV.");
                        }
                        File temporary = writeTemporaryWav(app, wav);
                        queueWavPlayback(
                                app, temporary, trimmed, receivedAtMillis,
                                eventId, null, true);
                    }
                    return;
                } catch (Throwable error) {
                    Log.w(TAG, "fallback reason=cached_audio_failed eventId=" + safe(eventId)
                            + " phraseId=" + safe(phraseId)
                            + " message=" + error.getMessage());
                }
            }
            requestNativeTtsWithLegacyFallback(app, trimmed, eventId, receivedAtMillis);
        }, "TrailSpeechSelection").start();
    }

    public static long speakLatest(Context context, String text, SpeechStartListener listener) {
        return speakInternal(context, text, listener, true);
    }

    public static long speakLocalLatest(Context context, String text, SpeechStartListener listener) {
        return speakLocalLatest(context, text, listener, null);
    }

    public static long speakLocalLatest(Context context, String text, SpeechStartListener listener,
                                        SpeechCompletionListener completionListener) {
        if (text == null || text.trim().isEmpty()) {
            return -1L;
        }
        long requestedAt = System.currentTimeMillis();
        synchronized (GlassesAudioPlayer.class) {
            ++speechGeneration;
            releasePlayer();
            if (androidTts != null) {
                androidTts.stop();
            }
        }
        MAIN.post(() -> speakWithAndroidTts(context.getApplicationContext(), text.trim(), requestedAt, listener, null, null, completionListener));
        return requestedAt;
    }

    public static void prepareLocal(Context context) {
        MAIN.post(() -> ensureAndroidTts(context.getApplicationContext()));
    }

    public static void warmUpLocal(Context context) {
        Context app = context.getApplicationContext();
        MAIN.post(() -> {
            androidTtsWarmUpRequested = true;
            ensureAndroidTts(app);
            warmUpAndroidTts(app);
            warmUpPlaybackRoute();
        });
        new Thread(() -> {
            int removed = commonAudioCache(app).clearCorrupted();
            if (removed > 0) {
                Log.w(TAG, "fallback reason=corrupted_common_audio removed=" + removed);
            }
        }, "CommonAudioCacheCleanup").start();
    }

    public static int clearCommonAudioCache(Context context) {
        return commonAudioCache(context.getApplicationContext()).clearAll();
    }

    private static long speakInternal(Context context, String text, SpeechStartListener listener, boolean latestOnly) {
        if (text == null || text.trim().isEmpty()) {
            return -1L;
        }
        Context app = context.getApplicationContext();
        long requestedAt = System.currentTimeMillis();
        long generation;
        synchronized (GlassesAudioPlayer.class) {
            generation = latestOnly ? ++speechGeneration : speechGeneration;
            if (latestOnly) {
                releasePlayer();
                if (androidTts != null) {
                    androidTts.stop();
                }
            }
        }
        new Thread(() -> {
            String trimmed = text.trim();
            try {
                byte[] wav = fetchWav(app, trimmed);
                if (latestOnly && !isCurrentGeneration(generation)) {
                    Log.i(TAG, "dropping stale TTS before playback: " + trimmed);
                    return;
                }
                File tempFile = File.createTempFile("glass-audio-", ".wav", app.getCacheDir());
                try (FileOutputStream out = new FileOutputStream(tempFile)) {
                    out.write(wav);
                }
                MAIN.post(() -> {
                    if (latestOnly && !isCurrentGeneration(generation)) {
                        //noinspection ResultOfMethodCallIgnored
                        tempFile.delete();
                        Log.i(TAG, "dropping stale TTS on main thread: " + trimmed);
                        return;
                    }
                    playWavOnMainThread(
                            app, tempFile, trimmed, requestedAt, listener,
                            null, null, true);
                });
            } catch (Throwable t) {
                Log.w(TAG, "Mac TTS unavailable, using phone TTS: " + t.getMessage());
                MAIN.post(() -> {
                    if (!latestOnly || isCurrentGeneration(generation)) {
                        speakWithAndroidTts(app, trimmed, requestedAt, listener);
                    }
                });
            }
        }, "GlassesAudioPlayer").start();
        return requestedAt;
    }

    public static String defaultMacHost() {
        return MacConnectionConfig.DEFAULT_HOST;
    }

    public static String resolveMacHost(Context context) {
        return MacConnectionConfig.host(context);
    }

    private static String commandUrl(Context context) {
        return MacConnectionConfig.ttsCommandUrl(context);
    }

    private static byte[] fetchWav(Context context, String text) throws Exception {
        String baseUrl = commandUrl(context);
        String separator = baseUrl.contains("?") ? "&" : "?";
        String urlText = URLEncoder.encode(text, StandardCharsets.UTF_8.name());
        return fetchAudioUrl(baseUrl + separator + "mode=tts&format=audio&text=" + urlText
                + "&rate=16000&channels=1");
    }

    private static byte[] fetchAudioUrl(String audioUrl) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(audioUrl).openConnection();
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(30000);
        connection.setRequestProperty("Accept", "audio/wav, application/octet-stream");
        int code = connection.getResponseCode();
        InputStream stream = code >= 400 ? connection.getErrorStream() : connection.getInputStream();
        if (code != 200 || stream == null) {
            throw new IllegalStateException("HTTP " + code);
        }
        try (InputStream in = stream; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        } finally {
            connection.disconnect();
        }
    }

    private static CommonAudioCache commonAudioCache(Context context) {
        return new CommonAudioCache(new File(context.getFilesDir(), "common_audio"));
    }

    private static File writeTemporaryWav(Context context, byte[] wav) throws Exception {
        File temporary = File.createTempFile("glass-audio-", ".wav", context.getCacheDir());
        try (FileOutputStream output = new FileOutputStream(temporary)) {
            output.write(wav);
        }
        return temporary;
    }

    private static void queueWavPlayback(Context context, File file, String text,
                                         long receivedAtMillis, String eventId,
                                         String phraseId, boolean deleteAfterPlayback) {
        Log.i(TAG, "playback requested eventId=" + safe(eventId)
                + " phraseId=" + safe(phraseId)
                + " path=" + file.getAbsolutePath());
        MAIN.post(() -> playWavOnMainThread(
                context, file, text, receivedAtMillis, null,
                eventId, phraseId, deleteAfterPlayback));
    }

    private static void requestNativeTtsWithLegacyFallback(
            Context context, String text, String eventId, long receivedAtMillis) {
        Runnable legacyFallback = () -> {
            Log.w(TAG, "fallback reason=android_tts_unavailable eventId=" + safe(eventId));
            speakLegacyMacText(context, text, eventId, receivedAtMillis);
        };
        MAIN.post(() -> speakWithAndroidTts(
                context, text, receivedAtMillis, null, eventId, legacyFallback, null));
    }

    private static void speakLegacyMacText(
            Context context, String text, String eventId, long receivedAtMillis) {
        new Thread(() -> {
            try {
                Log.w(TAG, "fallback reason=legacy_mac_text_tts eventId=" + safe(eventId));
                byte[] wav = fetchWav(context, text);
                if (!CommonAudioCache.isValidWav(wav)) {
                    throw new IllegalStateException("Legacy Mac TTS returned an invalid WAV.");
                }
                queueWavPlayback(
                        context, writeTemporaryWav(context, wav), text,
                        receivedAtMillis, eventId, null, true);
            } catch (Throwable error) {
                Log.e(TAG, "legacy Mac text TTS failed eventId=" + safe(eventId), error);
            }
        }, "LegacyMacTextTts").start();
    }

    private static String resolveCachedAudioUrl(Context context, String eventId, String audioUrl) {
        String baseUrl = MacConnectionConfig.ttsBaseUrl(context);
        if (audioUrl != null && !audioUrl.trim().isEmpty()) {
            String value = audioUrl.trim();
            if (value.startsWith("http://") || value.startsWith("https://")) {
                return value;
            }
            return baseUrl + (value.startsWith("/") ? value : "/" + value);
        }
        try {
            return baseUrl + "/tts?eventId="
                    + URLEncoder.encode(eventId, StandardCharsets.UTF_8.name());
        } catch (Exception ignored) {
            return baseUrl + "/tts?eventId=" + eventId;
        }
    }

    private static void notifyPlaybackStart(Context context, String eventId) {
        if (eventId == null || eventId.trim().isEmpty()) {
            return;
        }
        HttpURLConnection connection = null;
        try {
            String encoded = URLEncoder.encode(eventId.trim(), StandardCharsets.UTF_8.name());
            connection = (HttpURLConnection) new URL(
                    MacConnectionConfig.ttsBaseUrl(context)
                            + "/playback-start?eventId=" + encoded).openConnection();
            connection.setConnectTimeout(3000);
            connection.setReadTimeout(3000);
            connection.setRequestMethod("GET");
            int code = connection.getResponseCode();
            if (code < 200 || code >= 300) {
                Log.w(TAG, "playback-start returned HTTP " + code + " eventId=" + eventId);
            }
        } catch (Throwable t) {
            Log.w(TAG, "playback-start failed eventId=" + eventId + ": " + t.getMessage());
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private static String safe(String value) {
        return value == null || value.isEmpty() ? "none" : value;
    }

    private static boolean isCurrentGeneration(long generation) {
        synchronized (GlassesAudioPlayer.class) {
            return generation == speechGeneration;
        }
    }

    private static void speakWithAndroidTts(Context context, String text, long requestedAt,
                                           SpeechStartListener listener) {
        speakWithAndroidTts(context, text, requestedAt, listener, null, null, null);
    }

    private static void speakWithAndroidTts(Context context, String text, long requestedAt,
                                           SpeechStartListener listener, String eventId,
                                           Runnable fallback, SpeechCompletionListener completionListener) {
        ensureAndroidTts(context);
        if (!androidTtsReady || androidTts == null) {
            Log.e(TAG, "Phone TTS not ready");
            if (fallback != null) {
                fallback.run();
            }
            if (completionListener != null) completionListener.onSpeechComplete();
            return;
        }
        AtomicBoolean playbackStarted = new AtomicBoolean(false);
        AtomicBoolean fallbackStarted = new AtomicBoolean(false);
        AtomicBoolean completionDelivered = new AtomicBoolean(false);
        String requestUtteranceId = "trail-speak-" + System.nanoTime();
        Runnable complete = () -> {
            if (completionListener != null && completionDelivered.compareAndSet(false, true)) {
                completionListener.onSpeechComplete();
            }
        };
        markAppAudioPlaying(true);
        androidTts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override
            public void onStart(String utteranceId) {
                if (!requestUtteranceId.equals(utteranceId)) return;
                long startedAt = System.currentTimeMillis();
                playbackStarted.set(true);
                Log.i(TAG, "Android TTS start eventId=" + safe(eventId));
                Log.i(TAG, "total command-to-playback latency eventId=" + safe(eventId)
                        + " durationMs=" + Math.max(0L, startedAt - requestedAt));
                if (eventId != null && !eventId.trim().isEmpty()) {
                    new Thread(
                            () -> notifyPlaybackStart(context, eventId),
                            "TtsPlaybackStartNotify"
                    ).start();
                }
                if (listener != null) {
                    listener.onSpeechStart(text, requestedAt, startedAt);
                }
            }

            @Override
            public void onDone(String utteranceId) {
                if (!requestUtteranceId.equals(utteranceId)) return;
                markAppAudioPlaying(false);
                Log.i(TAG, "Android TTS completion eventId=" + safe(eventId));
                complete.run();
            }

            @Override
            public void onError(String utteranceId) {
                if (!requestUtteranceId.equals(utteranceId)) return;
                markAppAudioPlaying(false);
                Log.e(TAG, "Android TTS error eventId=" + safe(eventId));
                if (!playbackStarted.get() && fallback != null
                        && fallbackStarted.compareAndSet(false, true)) {
                    fallback.run();
                }
                complete.run();
            }

            @Override
            public void onStop(String utteranceId, boolean interrupted) {
                if (!requestUtteranceId.equals(utteranceId)) return;
                markAppAudioPlaying(false);
                Log.w(TAG, "Android TTS stopped eventId=" + safe(eventId)
                        + " interrupted=" + interrupted);
                complete.run();
            }
        });
        Log.i(TAG, "Android TTS request eventId=" + safe(eventId));
        int result = androidTts.speak(text, TextToSpeech.QUEUE_FLUSH, null, requestUtteranceId);
        if (result == TextToSpeech.ERROR) {
            markAppAudioPlaying(false);
            Log.e(TAG, "Android TTS request rejected eventId=" + safe(eventId));
            if (fallback != null && fallbackStarted.compareAndSet(false, true)) {
                fallback.run();
            }
            complete.run();
        }
    }

    private static void ensureAndroidTts(Context context) {
        if (androidTts != null) {
            return;
        }
        androidTts = new TextToSpeech(context.getApplicationContext(), status -> {
            androidTtsReady = status == TextToSpeech.SUCCESS;
            if (androidTtsReady && androidTts != null) {
                androidTts.setLanguage(Locale.US);
                warmUpAndroidTts(context.getApplicationContext());
            }
        });
    }

    private static void warmUpAndroidTts(Context context) {
        if (!androidTtsWarmUpRequested || androidTtsWarmedUp
                || !androidTtsReady || androidTts == null) {
            return;
        }
        File warmUpFile = new File(context.getCacheDir(), "android-tts-warmup.wav");
        //noinspection ResultOfMethodCallIgnored
        warmUpFile.delete();
        int result = androidTts.synthesizeToFile(
                " ", null, warmUpFile, "trail-tts-warmup");
        androidTtsWarmedUp = result != TextToSpeech.ERROR;
        Log.i(TAG, "Android TTS warm-up requested success=" + androidTtsWarmedUp);
    }

    private static void warmUpPlaybackRoute() {
        if (playbackRouteWarmedUp) {
            return;
        }
        new Thread(() -> {
            AudioTrack track = null;
            try {
                int bufferSize = Math.max(
                        AudioTrack.getMinBufferSize(
                                16_000,
                                AudioFormat.CHANNEL_OUT_MONO,
                                AudioFormat.ENCODING_PCM_16BIT),
                        640);
                track = new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build())
                        .setAudioFormat(new AudioFormat.Builder()
                                .setSampleRate(16_000)
                                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                .build())
                        .setBufferSizeInBytes(bufferSize)
                        .setTransferMode(AudioTrack.MODE_STREAM)
                        .build();
                track.setVolume(0f);
                track.play();
                track.write(new byte[bufferSize], 0, bufferSize);
                track.stop();
                playbackRouteWarmedUp = true;
                Log.i(TAG, "Bluetooth playback route warmed silently");
            } catch (Throwable error) {
                Log.w(TAG, "fallback reason=playback_route_warmup_failed message="
                        + error.getMessage());
            } finally {
                if (track != null) {
                    track.release();
                }
            }
        }, "BluetoothRouteWarmup").start();
    }

    private static void playWavOnMainThread(Context context, File tempFile, String label, long requestedAt,
                                            SpeechStartListener listener, String eventId,
                                            String phraseId, boolean deleteAfterPlayback) {
        try {
            MediaPlayer player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build());
            player.setDataSource(tempFile.getAbsolutePath());

            player.setOnCompletionListener(mp -> {
                markAppAudioPlaying(false);
                releasePlayer();
                if (deleteAfterPlayback) {
                    //noinspection ResultOfMethodCallIgnored
                    tempFile.delete();
                }
                Log.i(TAG, "glasses audio finished: " + label);
            });
            player.setOnErrorListener((mp, what, extra) -> {
                markAppAudioPlaying(false);
                releasePlayer();
                if (deleteAfterPlayback) {
                    //noinspection ResultOfMethodCallIgnored
                    tempFile.delete();
                }
                Log.e(TAG, "glasses audio error what=" + what + " extra=" + extra);
                return true;
            });

            player.prepare();
            synchronized (GlassesAudioPlayer.class) {
                releasePlayer();
                activePlayer = player;
            }
            markAppAudioPlaying(true);
            player.start();
            long startedAt = System.currentTimeMillis();
            if (eventId != null && !eventId.trim().isEmpty()) {
                new Thread(
                        () -> notifyPlaybackStart(context, eventId),
                        "WavPlaybackStartNotify"
                ).start();
            }
            if (listener != null) {
                listener.onSpeechStart(label, requestedAt, startedAt);
            }
            Log.i(TAG, "playback started eventId=" + safe(eventId)
                    + " phraseId=" + safe(phraseId));
            Log.i(TAG, "command-to-playback latency eventId=" + safe(eventId)
                    + " durationMs=" + Math.max(0L, startedAt - requestedAt));
            Log.i(TAG, "glasses audio playing (route audio to Mentra Live in phone Bluetooth settings)");
        } catch (Throwable t) {
            markAppAudioPlaying(false);
            if (deleteAfterPlayback) {
                //noinspection ResultOfMethodCallIgnored
                tempFile.delete();
            }
            Log.e(TAG, "glasses audio playback failed", t);
        }
    }

    private static void markAppAudioPlaying(boolean playing) {
        MentraBluetoothSdk sdk = MentraSdkRegistry.get();
        if (sdk == null) {
            Log.w(TAG, "Mentra SDK not bound — open Glasses -> Start everything first");
            return;
        }
        try {
            sdk.setOwnAppAudioPlaying(playing);
        } catch (Throwable t) {
            Log.w(TAG, "setOwnAppAudioPlaying failed", t);
        }
    }

    private static void releasePlayer() {
        synchronized (GlassesAudioPlayer.class) {
            if (activePlayer != null) {
                try {
                    activePlayer.stop();
                } catch (Throwable ignored) {
                }
                try {
                    activePlayer.release();
                } catch (Throwable ignored) {
                }
                activePlayer = null;
            }
        }
    }
}
