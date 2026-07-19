package nisargpatel.deadreckoning.trail;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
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

/**
 * Plays TTS audio on Mentra Live glasses via the Mac backend.
 * Mentra docs: normal MediaPlayer (USAGE_MEDIA) + setOwnAppAudioPlaying on the main thread.
 */
public final class GlassesAudioPlayer {

    private static final String TAG = "GlassesAudioPlayer";
    private static final String PREFS = "GlassesAudioPlayer";
    private static final String KEY_MAC_HOST = "mac_host";
    private static final String DEFAULT_MAC_HOST = "10.18.15.85";

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static MediaPlayer activePlayer;
    private static TextToSpeech androidTts;
    private static boolean androidTtsReady;
    private static long speechGeneration;

    public interface SpeechStartListener {
        void onSpeechStart(String text, long requestedAtMillis, long startedAtMillis);
    }

    private GlassesAudioPlayer() {
    }

    public static void bindSdk(MentraBluetoothSdk sdk) {
        MentraSdkRegistry.set(sdk);
    }

    public static void saveMacHost(Context context, String streamOrHost) {
        String host = parseHost(streamOrHost);
        if (host == null || host.isEmpty()) {
            return;
        }
        context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_MAC_HOST, host)
                .apply();
    }

    public static void speak(Context context, String text) {
        speakInternal(context, text, null, false);
    }

    public static long speakLatest(Context context, String text, SpeechStartListener listener) {
        return speakInternal(context, text, listener, true);
    }

    public static long speakLocalLatest(Context context, String text, SpeechStartListener listener) {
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
        MAIN.post(() -> speakWithAndroidTts(context.getApplicationContext(), text.trim(), requestedAt, listener));
        return requestedAt;
    }

    public static void prepareLocal(Context context) {
        MAIN.post(() -> ensureAndroidTts(context.getApplicationContext()));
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
                    playWavOnMainThread(app, tempFile, trimmed, requestedAt, listener);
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

    private static String macHost(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_MAC_HOST, DEFAULT_MAC_HOST);
    }

    public static String defaultMacHost() {
        return DEFAULT_MAC_HOST;
    }

    public static String resolveMacHost(Context context) {
        return macHost(context.getApplicationContext());
    }

    private static String commandUrl(Context context) {
        return "http://" + macHost(context) + ":8765/command";
    }

    private static String parseHost(String streamOrHost) {
        if (streamOrHost == null) {
            return null;
        }
        String value = streamOrHost.trim();
        if (value.isEmpty()) {
            return null;
        }
        if (value.startsWith("rtmp://")) {
            String remainder = value.substring("rtmp://".length());
            int slash = remainder.indexOf('/');
            String hostPort = slash >= 0 ? remainder.substring(0, slash) : remainder;
            int colon = hostPort.indexOf(':');
            return colon >= 0 ? hostPort.substring(0, colon) : hostPort;
        }
        if (value.startsWith("http://")) {
            String remainder = value.substring("http://".length());
            int slash = remainder.indexOf('/');
            String hostPort = slash >= 0 ? remainder.substring(0, slash) : remainder;
            int colon = hostPort.indexOf(':');
            return colon >= 0 ? hostPort.substring(0, colon) : hostPort;
        }
        return value;
    }

    private static byte[] fetchWav(Context context, String text) throws Exception {
        String baseUrl = commandUrl(context);
        String separator = baseUrl.contains("?") ? "&" : "?";
        String urlText = URLEncoder.encode(text, StandardCharsets.UTF_8.name());
        URL url = new URL(baseUrl + separator + "mode=tts&format=audio&text=" + urlText + "&rate=16000&channels=1");
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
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

    private static boolean isCurrentGeneration(long generation) {
        synchronized (GlassesAudioPlayer.class) {
            return generation == speechGeneration;
        }
    }

    private static void speakWithAndroidTts(Context context, String text, long requestedAt,
                                           SpeechStartListener listener) {
        ensureAndroidTts(context);
        if (!androidTtsReady || androidTts == null) {
            Log.e(TAG, "Phone TTS not ready");
            return;
        }
        markAppAudioPlaying(true);
        androidTts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override
            public void onStart(String utteranceId) {
                if (listener != null) {
                    listener.onSpeechStart(text, requestedAt, System.currentTimeMillis());
                }
            }

            @Override
            public void onDone(String utteranceId) {
                markAppAudioPlaying(false);
            }

            @Override
            public void onError(String utteranceId) {
                markAppAudioPlaying(false);
            }
        });
        androidTts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "trail-speak");
        Log.i(TAG, "phone TTS speaking: " + text);
    }

    private static void ensureAndroidTts(Context context) {
        if (androidTts != null) {
            return;
        }
        androidTts = new TextToSpeech(context.getApplicationContext(), status -> {
            androidTtsReady = status == TextToSpeech.SUCCESS;
            if (androidTtsReady && androidTts != null) {
                androidTts.setLanguage(Locale.US);
            }
        });
    }

    private static void playWavOnMainThread(Context context, File tempFile, String label, long requestedAt,
                                            SpeechStartListener listener) {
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
                //noinspection ResultOfMethodCallIgnored
                tempFile.delete();
                Log.i(TAG, "glasses audio finished: " + label);
            });
            player.setOnErrorListener((mp, what, extra) -> {
                markAppAudioPlaying(false);
                releasePlayer();
                //noinspection ResultOfMethodCallIgnored
                tempFile.delete();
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
            if (listener != null) {
                listener.onSpeechStart(label, requestedAt, System.currentTimeMillis());
            }
            Log.i(TAG, "glasses audio playing (route audio to Mentra Live in phone Bluetooth settings)");
        } catch (Throwable t) {
            markAppAudioPlaying(false);
            //noinspection ResultOfMethodCallIgnored
            tempFile.delete();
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
