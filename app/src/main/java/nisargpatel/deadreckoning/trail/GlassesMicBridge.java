package nisargpatel.deadreckoning.trail;

import android.content.Context;
import android.util.Log;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Streams glasses PCM from the Mentra SDK to Metra-Live on the Mac for wake/STT.
 * Uses the Mac LAN IP from the RTMP stream URL (same Wi‑Fi as the phone).
 */
public final class GlassesMicBridge {

    private static final String TAG = "GlassesMicBridge";
    private static final int MIC_PORT = 8767;
    private static final int QUEUE_CAPACITY = 48;

    private static final GlassesMicBridge INSTANCE = new GlassesMicBridge();

    private final AtomicBoolean enabled = new AtomicBoolean(false);
    private final AtomicInteger pcmFrames = new AtomicInteger();
    private final AtomicInteger sentChunks = new AtomicInteger();
    private final AtomicInteger droppedChunks = new AtomicInteger();
    private final ExecutorService sender = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "GlassesMicBridge");
        thread.setDaemon(true);
        return thread;
    });
    private final ArrayBlockingQueue<byte[]> queue = new ArrayBlockingQueue<>(QUEUE_CAPACITY);

    private final List<String> micHosts = new ArrayList<>();
    private volatile String activeHost = "";
    private volatile String lastError = "";
    private volatile boolean macReachable;

    public static GlassesMicBridge getInstance() {
        return INSTANCE;
    }

    public void configure(Context context) {
        micHosts.clear();
        String macHost = GlassesAudioPlayer.resolveMacHost(context);
        if (macHost == null || macHost.isEmpty()) {
            macHost = GlassesAudioPlayer.defaultMacHost();
        }
        micHosts.add(macHost);
        activeHost = "";
    }

    public void start() {
        pcmFrames.set(0);
        sentChunks.set(0);
        droppedChunks.set(0);
        lastError = "";
        macReachable = false;
        activeHost = "";
        queue.clear();
        if (!enabled.compareAndSet(false, true)) {
            enabled.set(true);
        }
        sender.execute(this::drainLoop);
        sender.execute(this::pingMacHealth);
        Log.i(TAG, "Mic upload targets: " + micHosts + " port " + MIC_PORT);
    }

    public void stop() {
        enabled.set(false);
        queue.clear();
    }

    public void onPcmChunk(byte[] pcm) {
        if (!enabled.get() || pcm == null || pcm.length == 0) {
            return;
        }
        pcmFrames.incrementAndGet();
        byte[] copy = pcm.clone();
        if (!queue.offer(copy)) {
            queue.poll();
            if (!queue.offer(copy)) {
                droppedChunks.incrementAndGet();
            }
        }
    }

    public String statusLine() {
        return "Mic PCM frames=" + pcmFrames.get()
                + " sent=" + sentChunks.get()
                + " host=" + (activeHost.isEmpty() ? micHosts.toString() : activeHost)
                + (macReachable ? " reachable" : " unreachable")
                + (lastError.isEmpty() ? "" : " err=" + lastError);
    }

    public int getPcmFrames() {
        return pcmFrames.get();
    }

    private void pingMacHealth() {
        for (String host : micHosts) {
            if (pingHost(host)) {
                activeHost = host;
                macReachable = true;
                lastError = "";
                Log.i(TAG, "Mic server reachable at " + host);
                return;
            }
        }
        macReachable = false;
        Log.w(TAG, "Mic server unreachable on all hosts: " + micHosts);
    }

    private boolean pingHost(String host) {
        HttpURLConnection connection = null;
        try {
            URL url = new URL("http://" + host + ":" + MIC_PORT + "/health");
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(2500);
            connection.setReadTimeout(2500);
            int code = connection.getResponseCode();
            return code >= 200 && code < 300;
        } catch (Exception exc) {
            lastError = exc.getMessage() == null ? "health failed" : exc.getMessage();
            return false;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private void drainLoop() {
        while (enabled.get()) {
            try {
                byte[] chunk = queue.poll(400, TimeUnit.MILLISECONDS);
                if (chunk == null) {
                    continue;
                }
                postChunk(chunk);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private void postChunk(byte[] pcm) {
        if (!activeHost.isEmpty() && uploadToHost(activeHost, pcm)) {
            return;
        }
        for (String host : micHosts) {
            if (uploadToHost(host, pcm)) {
                activeHost = host;
                macReachable = true;
                lastError = "";
                return;
            }
        }
    }

    private boolean uploadToHost(String host, byte[] pcm) {
        HttpURLConnection connection = null;
        try {
            URL url = new URL("http://" + host + ":" + MIC_PORT + "/mic/pcm");
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("POST");
            connection.setConnectTimeout(4000);
            connection.setReadTimeout(4000);
            connection.setDoOutput(true);
            connection.setRequestProperty("Content-Type", "application/octet-stream");
            connection.setRequestProperty("X-Sample-Rate", "16000");
            connection.setRequestProperty("X-Channels", "1");
            connection.setRequestProperty("X-Bits-Per-Sample", "16");
            connection.setFixedLengthStreamingMode(pcm.length);
            try (OutputStream out = connection.getOutputStream()) {
                out.write(pcm);
            }
            int code = connection.getResponseCode();
            if (code >= 200 && code < 300) {
                sentChunks.incrementAndGet();
                return true;
            }
            lastError = host + " HTTP " + code;
        } catch (Exception exc) {
            lastError = host + ": " + (exc.getMessage() == null ? "upload failed" : exc.getMessage());
            if (sentChunks.get() == 0 && pcmFrames.get() <= 3) {
                Log.w(TAG, "Mic upload failed: " + lastError);
            }
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
        return false;
    }
}
