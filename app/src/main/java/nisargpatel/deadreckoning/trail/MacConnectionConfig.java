package nisargpatel.deadreckoning.trail;

import android.content.Context;
import android.util.Log;

/** Single source of truth for Android-to-Mac connection targets. */
public final class MacConnectionConfig {

    public static final String DEFAULT_HOST = "10.117.240.212";

    private static final String LEGACY_HOTSPOT_MAC = "10.117.240.212";
    private static final String LEGACY_HOTSPOT_PHONE = "10.117.240.233";

    private static final String TAG = "MAC_CONNECTION";
    private static final String PREFS = "GlassesAudioPlayer";
    private static final String KEY_MAC_HOST = "mac_host_v2";

    private MacConnectionConfig() {
    }

    public static String host(Context context) {
        Context app = context.getApplicationContext();
        String saved = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_MAC_HOST, DEFAULT_HOST);
        String migrated = migrateLegacyHost(saved);
        if (!migrated.equals(saved)) {
            app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_MAC_HOST, migrated)
                    .apply();
            Log.i(TAG, "Migrated saved Mac host from " + saved + " to " + migrated);
        }
        return migrated;
    }

    public static void saveHost(Context context, String streamOrHost) {
        String host = parseHost(streamOrHost);
        if (host == null || host.isEmpty()) {
            return;
        }
        host = migrateLegacyHost(host);
        context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_MAC_HOST, host)
                .apply();
    }

    public static String ttsBaseUrl(Context context) {
        return "http://" + host(context) + ":8765";
    }

    public static String ttsCommandUrl(Context context) {
        return ttsBaseUrl(context) + "/command";
    }

    public static String micBaseUrl(Context context) {
        return micBaseUrl(host(context));
    }

    public static String micBaseUrl(String host) {
        return "http://" + host + ":8767";
    }

    public static String micPcmUrl(Context context) {
        return micBaseUrl(context) + "/mic/pcm";
    }

    public static String micPcmUrl(String host) {
        return micBaseUrl(host) + "/mic/pcm";
    }

    public static String rtmpUrl(Context context) {
        return "rtmp://" + host(context) + ":1935/live/mentra-live";
    }

    public static String hlsUrl(Context context) {
        return "http://" + host(context) + ":8888/live/mentra-live/index.m3u8";
    }

    public static void logConnection(Context context) {
        Log.i(TAG, "host=" + host(context)
                + "\ntts=" + ttsBaseUrl(context)
                + "\nmic=" + micPcmUrl(context)
                + "\nrtmp=" + rtmpUrl(context));
    }

    static String migrateLegacyHost(String savedHost) {
        if (savedHost == null || savedHost.trim().isEmpty()
                || LEGACY_HOTSPOT_MAC.equals(savedHost)
                || LEGACY_HOTSPOT_PHONE.equals(savedHost)) {
            return DEFAULT_HOST;
        }
        return savedHost;
    }

    private static String parseHost(String streamOrHost) {
        if (streamOrHost == null) {
            return null;
        }
        String value = streamOrHost.trim();
        int scheme = value.indexOf("://");
        if (scheme >= 0) {
            value = value.substring(scheme + 3);
        }
        int slash = value.indexOf('/');
        if (slash >= 0) {
            value = value.substring(0, slash);
        }
        int colon = value.indexOf(':');
        return colon >= 0 ? value.substring(0, colon) : value;
    }
}
