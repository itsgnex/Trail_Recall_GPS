package nisargpatel.deadreckoning.trail;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import androidx.core.content.ContextCompat;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Minimal HTTP server so Metra-Live on the Mac can POST trail voice commands to the phone.
 */
public final class TrailCommandServer {

    public static final int DEFAULT_PORT = 8766;

    private static final TrailCommandServer INSTANCE = new TrailCommandServer();

    private final AtomicBoolean running = new AtomicBoolean(false);
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private ExecutorService clientExecutor;

    private Context appContext;
    private Thread serverThread;
    private ServerSocket serverSocket;

    public static TrailCommandServer getInstance() {
        return INSTANCE;
    }

    public synchronized void start(Context context) {
        appContext = context.getApplicationContext();
        if (isListening()) {
            return;
        }
        stop();
        running.set(true);
        clientExecutor = Executors.newCachedThreadPool(r -> {
            Thread thread = new Thread(r, "TrailCommandClient");
            thread.setDaemon(true);
            return thread;
        });
        serverThread = new Thread(this::acceptLoop, "TrailCommandServer");
        serverThread.setDaemon(true);
        serverThread.start();
    }

    public void stop() {
        running.set(false);
        if (serverSocket != null && !serverSocket.isClosed()) {
            try {
                serverSocket.close();
            } catch (IOException ignored) {
            }
        }
        serverSocket = null;
        if (clientExecutor != null) {
            clientExecutor.shutdownNow();
            clientExecutor = null;
        }
        if (serverThread != null) {
            serverThread.interrupt();
            serverThread = null;
        }
    }

    public boolean isListening() {
        return running.get() && serverSocket != null && serverSocket.isBound() && !serverSocket.isClosed();
    }

    private void acceptLoop() {
        try {
            serverSocket = new ServerSocket();
            serverSocket.setReuseAddress(true);
            serverSocket.bind(new InetSocketAddress("0.0.0.0", DEFAULT_PORT));
            while (running.get()) {
                try {
                    Socket client = serverSocket.accept();
                    client.setSoTimeout(15000);
                    ExecutorService executor = clientExecutor;
                    if (executor != null) {
                        executor.execute(() -> handleClient(client));
                    } else {
                        client.close();
                    }
                } catch (IOException e) {
                    if (running.get()) {
                        e.printStackTrace();
                    }
                }
            }
        } catch (IOException e) {
            e.printStackTrace();
            running.set(false);
        }
    }

    private void handleClient(Socket client) {
        try (Socket socket = client;
             BufferedReader reader = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
             OutputStream out = socket.getOutputStream()) {

            String requestLine = reader.readLine();
            if (requestLine == null || requestLine.isEmpty()) {
                writeResponse(out, 400, "{\"ok\":false,\"error\":\"empty request\"}");
                return;
            }

            String[] parts = requestLine.split(" ");
            if (parts.length < 2) {
                writeResponse(out, 400, "{\"ok\":false,\"error\":\"bad request\"}");
                return;
            }

            String method = parts[0].toUpperCase(Locale.US);
            String rawPath = parts[1];
            String pathOnly = rawPath;
            String query = "";
            int queryIndex = rawPath.indexOf('?');
            if (queryIndex >= 0) {
                pathOnly = rawPath.substring(0, queryIndex);
                query = rawPath.substring(queryIndex + 1);
            }

            int contentLength = 0;
            StringBuilder bodyBuilder = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null && !line.isEmpty()) {
                String lower = line.toLowerCase(Locale.US);
                if (lower.startsWith("content-length:")) {
                    try {
                        contentLength = Integer.parseInt(line.substring("content-length:".length()).trim());
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
            if (contentLength > 0) {
                char[] body = new char[contentLength];
                reader.read(body, 0, contentLength);
                bodyBuilder.append(body);
            }

            if (!"GET".equals(method) && !"POST".equals(method)) {
                writeResponse(out, 405, "{\"ok\":false,\"error\":\"method not allowed\"}");
                return;
            }

            if ("/health".equals(pathOnly) || "/".equals(pathOnly)) {
                writeResponse(out, 200, "{\"ok\":true,\"service\":\"trail\"}");
                return;
            }

            if ("/trail/status".equals(pathOnly)) {
                boolean recording = TrailRecordingService.isRecording(appContext);
                writeResponse(out, 200, String.format(Locale.US, "{\"ok\":true,\"recording\":%s}", recording));
                return;
            }

            if ("/trail/speak".equals(pathOnly)) {
                String text = queryParam(query, "text");
                if (text == null || text.isEmpty()) {
                    text = bodyBuilder.toString().trim();
                }
                if (text != null && !text.isEmpty()) {
                    final String spoken = text;
                    mainHandler.post(() -> {
                        TrailSpeakBus.init(appContext);
                        TrailSpeakBus.speak(spoken);
                    });
                }
                writeResponse(out, 200, "{\"ok\":true,\"spoken\":true}");
                return;
            }

            String action = mapPathToAction(pathOnly);
            if (action == null) {
                writeResponse(out, 404, "{\"ok\":false,\"error\":\"not found\"}");
                return;
            }

            dispatchAction(action);
            writeResponse(out, 200, "{\"ok\":true,\"action\":\"" + action + "\"}");
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private String queryParam(String query, String key) {
        if (query == null || query.isEmpty()) {
            return null;
        }
        for (String part : query.split("&")) {
            int eq = part.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String name = part.substring(0, eq);
            if (!key.equals(name)) {
                continue;
            }
            try {
                return URLDecoder.decode(part.substring(eq + 1), StandardCharsets.UTF_8.name());
            } catch (Exception ignored) {
                return part.substring(eq + 1);
            }
        }
        return null;
    }

    private String mapPathToAction(String path) {
        switch (path) {
            case "/trail/start":
                return TrailRecordingService.ACTION_START;
            case "/trail/stop":
                return TrailRecordingService.ACTION_STOP;
            case "/trail/navigate-back":
                return TrailRecordingService.ACTION_NAVIGATE_BACK;
            default:
                return null;
        }
    }

    private void dispatchAction(String action) {
        Context context = appContext;
        if (context == null) {
            return;
        }
        mainHandler.post(() -> {
            Intent intent = new Intent(context, TrailRecordingService.class);
            intent.setAction(action);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(context, intent);
            } else {
                context.startService(intent);
            }
        });
    }

    private void writeResponse(OutputStream out, int status, String jsonBody) throws IOException {
        String statusText = status == 200 ? "OK" : status == 404 ? "Not Found" : "Bad Request";
        byte[] body = jsonBody.getBytes(StandardCharsets.UTF_8);
        String headers = "HTTP/1.1 " + status + " " + statusText + "\r\n"
                + "Content-Type: application/json\r\n"
                + "Content-Length: " + body.length + "\r\n"
                + "Connection: close\r\n\r\n";
        out.write(headers.getBytes(StandardCharsets.UTF_8));
        out.write(body);
        out.flush();
    }
}
