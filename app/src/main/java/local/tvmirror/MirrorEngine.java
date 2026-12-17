package local.tvmirror;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.view.Surface;
import android.widget.Toast;

import java.util.ArrayDeque;

/**
 * Glue between the native AirPlay server and the player screen: starts the player when a sender begins
 * mirroring, buffers video until the screen's Surface exists, runs the decoders, and closes the player when
 * the sender stops. One instance per process.
 */
final class MirrorEngine {
    private static final String TAG = "TVMirror";
    private static final int MAX_PENDING = 300;   // frames buffered while the player screen opens (about 10 s)

    // UxPlay reset_type_t
    private static final int RESET_RTP_SHUTDOWN = 1;
    private static final int RESET_RTP_TO_HLS_TEARDOWN = 5;

    interface Ui {
        void onVideoSize(int width, int height);
        void onSessionEnded();
        /** The pairing code to show appeared or went away. */
        void onCodeChanged();
    }

    private static MirrorEngine instance;

    static synchronized MirrorEngine get(Context context) {
        if (instance == null) {
            instance = new MirrorEngine(context.getApplicationContext());
            NativeBridge.setEngine(instance);
        }
        return instance;
    }

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());

    private Ui ui;
    private boolean sessionActive;
    // Set by Back or Home: the sender keeps sending for up to a second before the connection closes, and those
    // last frames must not reopen the player. Cleared when a sender starts a new session (onClient).
    private boolean stoppedFromTv;
    private final ArrayDeque<byte[]> pending = new ArrayDeque<>();
    private boolean pendingWaitsForKeyFrame = true;
    private VideoDecoder video;
    private AudioPlayer audio;
    private int audioCt;
    private float volumeDb;
    private String clientName = "";
    private String code;   // the pairing code a new device must type, while one is waiting
    private long pairingPausedUntil;   // SystemClock.elapsedRealtime(): no new pairing before this (see below)
    private Toast codeToast;   // main thread only: the last code shown in a toast, so a newer one replaces it
    private int lastWidth, lastHeight;

    private MirrorEngine(Context app) {
        this.app = app;
    }

    // ---- player screen -------------------------------------------------------------------------------------

    synchronized void setUi(Ui ui) {
        this.ui = ui;
        if (ui != null && lastWidth > 0) {
            int w = lastWidth, h = lastHeight;
            main.post(() -> ui.onVideoSize(w, h));
        }
    }

    synchronized boolean isSessionActive() {
        return sessionActive;
    }

    synchronized String clientName() {
        return clientName;
    }

    synchronized String pendingCode() {
        return code;
    }

    /** Minutes left, rounded up, in a pause on pairing new devices; 0 if there is none. */
    synchronized int pairingPauseMinutes() {
        long left = pairingPausedUntil - SystemClock.elapsedRealtime();
        return left > 0 ? (int) ((left + 59_999) / 60_000) : 0;
    }

    /**
     * Whether the player can come to the front by itself. Since Android 10 an app in the background may only open
     * a screen if it may "display over other apps"; Android 9 and older always allow it.
     */
    static boolean canOpenByItself(Context context) {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || Settings.canDrawOverlays(context);
    }

    synchronized void attachSurface(Surface surface) {
        if (video != null) video.release();
        video = new VideoDecoder(surface, this::reportSize);
        for (byte[] au : pending) video.queue(au);
        pending.clear();
        Log.i(TAG, "player screen ready");
    }

    synchronized void detachSurface() {
        if (video != null) {
            video.release();
            video = null;
        }
        pendingWaitsForKeyFrame = true;
    }

    /** Back or Home on the remote: end the sender's mirroring. */
    void disconnect() {
        Log.i(TAG, "mirroring stopped from the TV");
        synchronized (this) {
            stoppedFromTv = true;
        }
        NativeBridge.nativeDisconnect();
        endSession();
    }

    private void reportSize(int w, int h) {
        main.post(() -> {
            Ui u;
            synchronized (this) {
                lastWidth = w;
                lastHeight = h;
                u = ui;
            }
            if (u != null) u.onVideoSize(w, h);
        });
    }

    private void showPlayer() {
        if (!canOpenByItself(app)) {
            // Android may silently refuse to open the player: say so on screen, where the toast still shows.
            Toast.makeText(app, app.getString(R.string.toast_open_app), Toast.LENGTH_LONG).show();
        }
        Intent i = new Intent(app, MirrorActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(MirrorActivity.EXTRA_SESSION, true);
        try {
            app.startActivity(i);
        } catch (RuntimeException e) {
            Log.e(TAG, "could not open the player screen", e);
        }
    }

    private void endSession() {
        Ui u;
        synchronized (this) {
            if (!sessionActive) return;
            sessionActive = false;
            pending.clear();
            pendingWaitsForKeyFrame = true;
            lastWidth = lastHeight = 0;
            u = ui;
        }
        Log.i(TAG, "mirroring session ended");
        if (u != null) main.post(u::onSessionEnded);
    }

    // ---- from the native server (NativeBridge) -------------------------------------------------------------

    void onVideo(byte[] au, boolean h265) {
        if (h265) return;   // H.265 is not announced, so senders never send it
        boolean start = false;
        synchronized (this) {
            if (stoppedFromTv) return;
            if (!sessionActive) {
                sessionActive = true;
                start = true;
            }
            if (video != null) {
                video.queue(au);
            } else {
                boolean key = hasKeyFrame(au);
                if (key) {
                    pending.clear();
                    pendingWaitsForKeyFrame = false;
                }
                if (!pendingWaitsForKeyFrame) {
                    if (pending.size() >= MAX_PENDING) {
                        pending.clear();
                        pendingWaitsForKeyFrame = true;
                    } else {
                        pending.add(au);
                    }
                }
            }
        }
        if (start) {
            Log.i(TAG, "mirroring started" + (clientName.isEmpty() ? "" : " from " + clientName));
            clearCode();
            main.post(this::showPlayer);
        }
    }

    void onVideoSize(int widthSource, int heightSource) {
        Log.i(TAG, "sender screen " + widthSource + "x" + heightSource);
    }

    void onVideoReset(int type) {
        if (type == RESET_RTP_SHUTDOWN || type == RESET_RTP_TO_HLS_TEARDOWN) {
            endSession();
        }
    }

    void onConnections(int open) {
        if (open == 0) {
            endSession();
            synchronized (this) {
                if (audio != null) {
                    audio.release();
                    audio = null;
                }
            }
        }
    }

    synchronized void onAudioFormat(int ct, boolean usingScreen) {
        if (audio != null && audioCt == ct) return;
        if (audio != null) {
            audio.release();
            audio = null;
        }
        audioCt = ct;
        if (AudioPlayer.supports(ct)) {
            audio = new AudioPlayer(ct);
            audio.setVolumeDb(volumeDb);
        } else {
            Log.w(TAG, "audio type " + ct + " (Apple Lossless, audio-only AirPlay) is not supported yet");
        }
    }

    synchronized void onAudio(byte[] packet, int ct) {
        if (audio != null && ct == audioCt && !stoppedFromTv) audio.queue(packet);
    }

    synchronized void onVolume(float db) {
        volumeDb = db;
        if (audio != null) audio.setVolumeDb(db);
    }

    synchronized void onFlush(int kind) {
        if (kind == 0 && audio != null) audio.flush();
    }

    synchronized void onClient(String name) {
        clientName = name == null ? "" : name;
        stoppedFromTv = false;   // a new session from a sender
    }

    /** A new device asked to pair: show the code it must type, on the player screen and, as a fallback, a toast. */
    void onCode(String newCode) {
        Ui u;
        synchronized (this) {
            code = newCode;
            u = ui;
        }
        Log.i(TAG, "a new device is pairing: showing its code");
        main.post(() -> {
            if (!canOpenByItself(app)) {
                cancelCodeToast();
                codeToast = Toast.makeText(app, app.getString(R.string.toast_code, newCode), Toast.LENGTH_LONG);
                codeToast.show();
            }
            if (u != null) u.onCodeChanged();
            showPlayer();
        });
        // Stop showing it after two minutes if no mirroring follows (the code was never typed).
        main.removeCallbacks(expireCode);
        main.postDelayed(expireCode, 120_000);
    }

    private final Runnable expireCode = this::clearCode;

    /**
     * Too many codes in a row went unused, so new devices can't pair for a while (tvmirror_jni.c refuses them).
     * Said once per pause: the player shows it, with a button that lifts the pause. Pressing it takes the remote,
     * so someone on the network can't lift it. Devices already allowed in still connect.
     */
    void onPairingPaused(int seconds) {
        Ui u;
        synchronized (this) {
            pairingPausedUntil = SystemClock.elapsedRealtime() + seconds * 1000L;
            code = null;
            u = ui;
        }
        Log.i(TAG, "pairing paused for " + seconds + " s");
        main.removeCallbacks(expireCode);
        main.removeCallbacks(pauseOver);
        main.postDelayed(pauseOver, seconds * 1000L);
        main.post(() -> {
            cancelCodeToast();   // codes still waiting in the toast queue are no use now
            if (!canOpenByItself(app)) {
                Toast.makeText(app, R.string.toast_pairing_paused, Toast.LENGTH_LONG).show();
            }
            if (u != null) u.onCodeChanged();
            showPlayer();
        });
    }

    private void cancelCodeToast() {
        if (codeToast != null) codeToast.cancel();
        codeToast = null;
    }

    /** The "Allow new devices now" button. */
    void allowPairing() {
        NativeBridge.nativeAllowPairing();
        pauseOver.run();
    }

    // The pause ran out (the native side lifts its own) or was lifted: refresh the screen.
    private final Runnable pauseOver = () -> {
        Ui u;
        synchronized (this) {
            pairingPausedUntil = 0;
            u = ui;
        }
        main.removeCallbacks(this.pauseOver);
        if (u != null) main.post(u::onCodeChanged);
    };

    private void clearCode() {
        Ui u;
        synchronized (this) {
            if (code == null) return;
            code = null;
            u = ui;
        }
        if (u != null) main.post(u::onCodeChanged);
    }

    private static boolean hasKeyFrame(byte[] au) {
        for (int[] nal : Nals.find(au)) {
            if ((au[nal[0]] & 0x1f) == 5) return true;
        }
        return false;
    }
}
