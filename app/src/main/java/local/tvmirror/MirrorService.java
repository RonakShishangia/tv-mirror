package local.tvmirror;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.Log;

import java.io.File;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Keeps the AirPlay receiver ready in the background ("always ready"). While idle only the native listener
 * and the device announcement run; the decoders start when a sender connects (MirrorEngine).
 */
public final class MirrorService extends Service {
    private static final String TAG = "TVMirror";
    private static final String CHANNEL = "receiver";
    static final int WIDTH = 1920, HEIGHT = 1080;
    private static final String PREFS = "receiver";
    private static final String KEY_REQUIRE_CODE = "require_code";
    private static final String KEY_SMOOTH = "smooth_motion";
    private static final String KEY_VIDEO_LINKS = "video_links";
    private static final String ACTION_RESTART = "local.tvmirror.RESTART";
    private static final String ALLOWED_DEVICES = "allowed-devices.txt";

    private static volatile int lastStartResult = Integer.MIN_VALUE;

    private HandlerThread worker;
    private Handler handler;
    private WifiManager.MulticastLock multicastLock;
    private ConnectivityManager.NetworkCallback networkCallback;
    private String lastAddresses = "";
    private boolean serverRunning;

    static void start(Context context) {
        startService(context, new Intent(context, MirrorService.class));
    }

    /** Android 8+ requires a foreground service to be started as one; Android 7.1 has no such call. */
    private static void startService(Context context, Intent intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent);
        else context.startService(intent);
    }

    /** Whether a new device must type a code shown on the TV before it can mirror (on unless turned off). */
    static boolean requiresCode(Context context) {
        return context.getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(KEY_REQUIRE_CODE, true);
    }

    static void setRequiresCode(Context context, boolean on) {
        context.getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(KEY_REQUIRE_CODE, on).apply();
        restart(context);
    }

    /** Mirroring at up to 60 frames a second (on unless turned off); off caps it at 30, for slower TVs. */
    static boolean smoothMotion(Context context) {
        return context.getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(KEY_SMOOTH, true);
    }

    static void setSmoothMotion(Context context, boolean on) {
        context.getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(KEY_SMOOTH, on).apply();
        restart(context);
    }

    static int maxFps(Context context) {
        return smoothMotion(context) ? 60 : 30;
    }

    /**
     * Whether apps such as YouTube may send a video link for the TV to stream itself, rather than mirroring the
     * phone's screen (on unless turned off). The TV then fetches the video from the app's servers.
     */
    static boolean videoLinks(Context context) {
        return context.getSharedPreferences(PREFS, MODE_PRIVATE).getBoolean(KEY_VIDEO_LINKS, true);
    }

    static void setVideoLinks(Context context, boolean on) {
        context.getSharedPreferences(PREFS, MODE_PRIVATE).edit().putBoolean(KEY_VIDEO_LINKS, on).apply();
        restart(context);
    }

    /** Devices that typed the code are asked again next time. */
    static void forgetAllowedDevices(Context context) {
        if (!new File(context.getFilesDir(), ALLOWED_DEVICES).delete()) {
            Log.i(TAG, "no allowed devices to forget");
        }
        restart(context);
    }

    /** Restart the receiver so a changed setting takes effect. Any mirroring in progress ends. */
    private static void restart(Context context) {
        startService(context, new Intent(context, MirrorService.class).setAction(ACTION_RESTART));
    }

    /** 0 when the receiver is running, a negative code when it failed to start, MIN_VALUE before the first start. */
    static int lastStartResult() {
        return lastStartResult;
    }

    static String receiverName(Context context) {
        String name = Settings.Global.getString(context.getContentResolver(), Settings.Global.DEVICE_NAME);
        if (name == null || name.trim().isEmpty()) name = "Android TV";
        return name.trim();
    }

    @Override
    public void onCreate() {
        super.onCreate();
        Notification.Builder builder;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, getString(R.string.channel_name),
                    NotificationManager.IMPORTANCE_MIN));
            builder = new Notification.Builder(this, CHANNEL);
        } else {
            builder = new Notification.Builder(this).setPriority(Notification.PRIORITY_MIN);
        }
        Notification n = builder
                .setSmallIcon(R.drawable.ic_mirror)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(getString(R.string.notification_text))
                .setOngoing(true)
                .build();
        startForeground(1, n);

        // Wi-Fi drops multicast packets unless an app holds this; the device announcement needs them.
        WifiManager wifi = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        multicastLock = wifi.createMulticastLock("tvmirror-mdns");
        multicastLock.setReferenceCounted(false);
        multicastLock.acquire();

        MirrorEngine.get(this);
        worker = new HandlerThread("TVMirror-server");
        worker.start();
        handler = new Handler(worker.getLooper());
        handler.post(this::startServer);

        // The announcement is bound to the TV's address: restart it when the network changes.
        ConnectivityManager cm = getSystemService(ConnectivityManager.class);
        networkCallback = new ConnectivityManager.NetworkCallback() {
            @Override
            public void onLinkPropertiesChanged(Network network, LinkProperties lp) {
                handler.post(() -> linkChanged(lp));
            }
        };
        // registerDefaultNetworkCallback(callback, handler) needs Android 8: post to the worker thread instead.
        cm.registerDefaultNetworkCallback(networkCallback);
    }

    /** Worker thread: the TV's addresses changed (a new Wi-Fi network, a new IP address). */
    private void linkChanged(LinkProperties lp) {
        List<String> list = new ArrayList<>();
        for (LinkAddress a : lp.getLinkAddresses()) list.add(a.getAddress().getHostAddress());
        String addresses = TextUtils.join(",", list);
        if (addresses.equals(lastAddresses)) return;
        boolean first = lastAddresses.isEmpty();
        lastAddresses = addresses;
        if (!first) {
            Log.i(TAG, "network changed (" + addresses + "): restarting the receiver");
            handler.removeCallbacksAndMessages(null);
            handler.postDelayed(this::restartServer, 2000);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && ACTION_RESTART.equals(intent.getAction())) {
            Log.i(TAG, "settings changed: restarting the receiver");
            handler.removeCallbacksAndMessages(null);
            handler.post(this::restartServer);
        }
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        getSystemService(ConnectivityManager.class).unregisterNetworkCallback(networkCallback);
        handler.removeCallbacksAndMessages(null);
        handler.post(this::stopServer);
        worker.quitSafely();
        try {
            worker.join(3000);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
        if (multicastLock.isHeld()) multicastLock.release();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void startServer() {
        if (serverRunning) return;
        String name = receiverName(this);
        String key = new File(getFilesDir(), "airplay-key.pem").getPath();
        String allowed = new File(getFilesDir(), ALLOWED_DEVICES).getPath();
        int result = NativeBridge.nativeStart(name, deviceId(), key, WIDTH, HEIGHT, maxFps(this), requiresCode(this),
                allowed, videoLinks(this), Locale.getDefault().getLanguage());
        lastStartResult = result;
        serverRunning = result == 0;
        if (serverRunning) {
            Log.i(TAG, "receiver \"" + name + "\" is ready");
        } else {
            Log.e(TAG, "receiver failed to start: " + result + "; retrying in 30 s");
            handler.postDelayed(this::startServer, 30_000);
        }
    }

    private void stopServer() {
        if (!serverRunning) return;
        NativeBridge.nativeStop();
        serverRunning = false;
    }

    private void restartServer() {
        stopServer();
        startServer();
    }

    /**
     * AirPlay identifies a receiver by a MAC-style device id. Android apps can't read the real MAC address,
     * so the app makes a random locally administered one once and keeps it: senders then recognise the TV
     * across restarts.
     */
    private String deviceId() {
        SharedPreferences p = getSharedPreferences(PREFS, MODE_PRIVATE);
        String id = p.getString("device_id", null);
        if (id == null) {
            byte[] b = new byte[6];
            new SecureRandom().nextBytes(b);
            id = deviceIdFrom(b);
            p.edit().putString("device_id", id).apply();
        }
        return id;
    }

    /** A MAC-style id from 6 random bytes, marked locally administered and unicast so it can't be a real one. */
    static String deviceIdFrom(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < 6; i++) {
            int v = b[i] & 0xff;
            if (i == 0) v = (v & 0xfc) | 0x02;
            if (i > 0) s.append(':');
            s.append(String.format(Locale.ROOT, "%02x", v));
        }
        return s.toString();
    }
}
