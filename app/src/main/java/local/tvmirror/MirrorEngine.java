package local.tvmirror;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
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
 * Glue between the native AirPlay server and the player screen. A sender does one of three things:
 * <ul>
 * <li>mirrors its screen: H.264 video and AAC sound, decoded here ({@link VideoDecoder}, {@link AudioPlayer});</li>
 * <li>plays music (the AirPlay button in Music, Spotify...): Apple Lossless sound, with track details, cover art
 *     and progress for the now-playing screen, and a way back for the remote's buttons ({@link DacpClient});</li>
 * <li>sends a video link (the YouTube app): the TV streams the video itself ({@link VideoLinkPlayer}).</li>
 * </ul>
 * This starts the player screen when one begins, feeds it, and closes it when the sender stops. One per process.
 */
final class MirrorEngine {
    private static final String TAG = "TVMirror";
    private static final int MAX_PENDING = 300;   // frames buffered while the player screen opens (about 10 s)
    private static final long LINK_WAIT_MS = 15_000;   // after mirroring hands over to a video link, or between links
    private static final int MAX_COVER_PX = 720;
    private static final int MAX_COVER_BYTES = 8 << 20;                    // larger cover art is ignored
    private static final long MAX_COVER_SOURCE_PIXELS = 50_000_000L;       // about 7000 x 7000

    // UxPlay reset_type_t
    private static final int RESET_NOHOLD = 0;
    private static final int RESET_RTP_SHUTDOWN = 1;
    private static final int RESET_HLS_SHUTDOWN = 2;
    private static final int RESET_HLS_EOS = 3;
    private static final int RESET_RTP_TO_HLS_TEARDOWN = 5;

    enum Mode { IDLE, MIRROR, MUSIC, VIDEO }

    interface Ui {
        void onVideoSize(int width, int height);
        void onSessionEnded();
        /** The pairing code to show appeared or went away. */
        void onCodeChanged();
        /** Music or a video link started, or the track details or cover art changed. */
        void onModeChanged();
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
    private Mode mode = Mode.IDLE;
    // Set by Back or Home: the sender keeps sending for up to a second before the connection closes, and those
    // last frames must not reopen the player. Cleared when a sender starts a new session (onClient).
    private boolean stoppedFromTv;
    private String clientName = "";
    private int lastWidth, lastHeight;

    // mirroring
    private final ArrayDeque<byte[]> pending = new ArrayDeque<>();
    private boolean pendingWaitsForKeyFrame = true;
    private VideoDecoder video;
    private AudioPlayer audio;
    private int audioCt;
    private float volumeDb;

    // music
    private final NowPlaying progress = new NowPlaying();
    private final DacpClient remote;
    private Dmap.Track track;
    private Bitmap cover;

    // video links (main thread, except where noted)
    private Surface surface;
    private volatile VideoLinkPlayer link;   // read from UxPlay's thread (playbackInfo)
    private String linkUrl;
    private float linkStart;

    // pairing
    private String code;   // the pairing code a new device must type, while one is waiting
    private long pairingPausedUntil;   // SystemClock.elapsedRealtime(): no new pairing before this (see below)
    private Toast codeToast;   // main thread only: the last code shown in a toast, so a newer one replaces it

    private MirrorEngine(Context app) {
        this.app = app;
        remote = new DacpClient(app);
    }

    // ---- what the player screen reads ----------------------------------------------------------------------

    synchronized void setUi(Ui ui) {
        this.ui = ui;
        if (ui != null && lastWidth > 0) {
            int w = lastWidth, h = lastHeight;
            main.post(() -> ui.onVideoSize(w, h));
        }
    }

    synchronized Mode mode() {
        return mode;
    }

    synchronized boolean isSessionActive() {
        return mode != Mode.IDLE;
    }

    synchronized String clientName() {
        return clientName;
    }

    synchronized String pendingCode() {
        return code;
    }

    synchronized Dmap.Track track() {
        return track;
    }

    synchronized Bitmap cover() {
        return cover;
    }

    /** {position, duration} of the current track in ms, or null while the sender hasn't said. */
    synchronized long[] trackProgress() {
        if (!progress.known()) return null;
        return new long[] {progress.positionMs(SystemClock.elapsedRealtime()), progress.durationMs()};
    }

    /** Whether the remote's play/pause and skip buttons can reach the sender of the music. */
    boolean remoteReady() {
        return remote.ready();
    }

    /** A DacpClient command, from the TV remote while music plays. */
    void musicCommand(String command) {
        remote.send(command);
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

    // ---- video link controls from the TV remote (main thread) ----------------------------------------------

    VideoLinkPlayer link() {
        return link;
    }

    // ---- player screen -------------------------------------------------------------------------------------

    /** Main thread: the player screen's surface exists. */
    void attachSurface(Surface s) {
        surface = s;
        boolean startLink;
        synchronized (this) {
            if (video != null) video.release();
            video = null;
            startLink = mode == Mode.VIDEO && linkUrl != null;
            if (!startLink) {
                video = new VideoDecoder(s, this::reportSize);
                for (byte[] au : pending) video.queue(au);
                pending.clear();
            }
        }
        if (startLink) startLink();
        Log.i(TAG, "player screen ready");
    }

    /** Main thread. */
    void detachSurface() {
        surface = null;
        synchronized (this) {
            if (video != null) {
                video.release();
                video = null;
            }
            pendingWaitsForKeyFrame = true;
        }
        releaseLink();
    }

    /** Back on the remote (or Home, except during music): end the sender's mirroring, music or video. */
    void disconnect() {
        Log.i(TAG, "stopped from the TV");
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
        boolean onScreen;
        synchronized (this) {
            onScreen = ui != null;
        }
        if (!onScreen && !canOpenByItself(app)) {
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

    private void notifyMode() {
        Ui u;
        synchronized (this) {
            u = ui;
        }
        if (u != null) main.post(u::onModeChanged);
    }

    private void endSession() {
        Ui u;
        synchronized (this) {
            if (mode == Mode.IDLE) return;
            Log.i(TAG, mode.name().toLowerCase(java.util.Locale.ROOT) + " session ended");
            mode = Mode.IDLE;
            pending.clear();
            pendingWaitsForKeyFrame = true;
            lastWidth = lastHeight = 0;
            track = null;
            cover = null;
            progress.reset();
            linkUrl = null;
            u = ui;
        }
        remote.clear();
        main.removeCallbacks(linkTimeout);
        main.post(this::releaseLink);
        if (u != null) main.post(u::onSessionEnded);
    }

    // ---- from the native server: mirroring -----------------------------------------------------------------

    void onVideo(byte[] au, boolean h265) {
        if (h265) return;   // H.265 is not announced, so senders never send it
        boolean start = false;
        synchronized (this) {
            if (stoppedFromTv || mode == Mode.VIDEO) return;
            if (mode != Mode.MIRROR) {   // idle, or music turning into mirroring
                mode = Mode.MIRROR;
                track = null;
                cover = null;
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
            notifyMode();
        }
    }

    void onVideoSize(int widthSource, int heightSource) {
        Log.i(TAG, "sender screen " + widthSource + "x" + heightSource);
    }

    void onVideoReset(int type) {
        Mode m = mode();
        if ((type == RESET_RTP_SHUTDOWN && m == Mode.MIRROR)
                || ((type == RESET_NOHOLD || type == RESET_HLS_SHUTDOWN || type == RESET_HLS_EOS) && m == Mode.VIDEO)) {
            endSession();
        } else if (type == RESET_RTP_TO_HLS_TEARDOWN && m == Mode.MIRROR) {
            // The YouTube app, while mirroring, hands over to a video link: keep the screen, wait for the link.
            Log.i(TAG, "mirroring hands over to a video link");
            synchronized (this) {
                mode = Mode.VIDEO;
                linkUrl = null;
                if (video != null) {
                    video.release();
                    video = null;
                }
                pending.clear();
                lastWidth = lastHeight = 0;
            }
            main.removeCallbacks(linkTimeout);
            main.postDelayed(linkTimeout, LINK_WAIT_MS);
            notifyMode();
        }
    }

    void onConnections(int open) {
        if (open != 0) return;
        // A video link plays on without the sender's connection; it ends with the link (onVideoStop, HLS resets).
        if (mode() != Mode.VIDEO) endSession();
        synchronized (this) {
            if (audio != null) {
                audio.release();
                audio = null;
            }
        }
    }

    void onAudioFormat(int ct, boolean usingScreen) {
        boolean music;
        synchronized (this) {
            if (audio == null || audioCt != ct) {
                if (audio != null) audio.release();
                audio = null;
                audioCt = ct;
                if (AudioPlayer.supports(ct)) {
                    audio = new AudioPlayer(ct);
                    audio.setVolumeDb(volumeDb);
                } else {
                    Log.w(TAG, "audio type " + ct + " is not supported");
                }
            }
            // Sound without a screen: music, or a Mac using the TV as its speaker.
            music = !usingScreen && mode == Mode.IDLE && !stoppedFromTv;
            if (music) {
                mode = Mode.MUSIC;
                track = null;
                cover = null;
                progress.reset();
            }
        }
        if (music) {
            Log.i(TAG, "music started" + (clientName.isEmpty() ? "" : " from " + clientName));
            clearCode();
            main.post(this::showPlayer);
            notifyMode();
        }
    }

    synchronized void onAudio(byte[] packet, int ct) {
        if (audio != null && ct == audioCt && !stoppedFromTv) {
            audio.queue(packet);
            if (mode == Mode.MUSIC) progress.onSound(SystemClock.elapsedRealtime());
        }
    }

    synchronized void onVolume(float db) {
        volumeDb = db;
        if (audio != null) audio.setVolumeDb(db);
    }

    synchronized void onFlush(int kind) {
        if (kind != 0) return;
        if (audio != null) audio.flush();
        if (mode == Mode.MUSIC) progress.onPause(SystemClock.elapsedRealtime());
    }

    synchronized void onClient(String name) {
        clientName = name == null ? "" : name;
        stoppedFromTv = false;   // a new session from a sender
    }

    // ---- from the native server: music ---------------------------------------------------------------------

    void onMetadata(byte[] dmap) {
        Dmap.Track t = Dmap.parse(dmap);
        if (t == null) return;
        synchronized (this) {
            track = t;
        }
        notifyMode();
    }

    void onCoverArt(byte[] image) {
        Bitmap b = decodeCover(image);
        synchronized (this) {
            cover = b;
        }
        notifyMode();
    }

    void onProgress(long start, long current, long end) {
        synchronized (this) {
            progress.onProgress(start, current, end, SystemClock.elapsedRealtime());
        }
        notifyMode();
    }

    void onAudioEnded() {
        synchronized (this) {
            if (audio != null) {
                audio.release();
                audio = null;
            }
        }
        if (mode() == Mode.MUSIC) endSession();
    }

    void onRemote(String dacpId, String activeRemote) {
        remote.setRemote(dacpId, activeRemote);
    }

    /**
     * The cover the sender sent, shrunk while decoding (see sampleSize). The image
     * comes from the network: one claiming a huge size, or one that won't decode, gives no cover rather than
     * running the app out of memory.
     */
    static Bitmap decodeCover(byte[] image) {
        if (image == null || image.length == 0 || image.length > MAX_COVER_BYTES) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(image, 0, image.length, o);
        int scale = sampleSize(o.outWidth, o.outHeight);
        if (scale == 0) return null;
        o = new BitmapFactory.Options();
        o.inSampleSize = scale;
        try {
            return BitmapFactory.decodeByteArray(image, 0, image.length, o);
        } catch (OutOfMemoryError | IllegalArgumentException e) {
            Log.w(TAG, "cover art not shown: " + e);
            return null;
        }
    }

    /**
     * The power-of-two shrink that leaves the longer side under twice MAX_COVER_PX (sharp on the screen, at most
     * about 8 MB decoded); 0 for no or absurd sizes.
     */
    static int sampleSize(int width, int height) {
        if (width <= 0 || height <= 0 || (long) width * height > MAX_COVER_SOURCE_PIXELS) return 0;
        int scale = 1;
        while (Math.max(width, height) / (scale * 2) >= MAX_COVER_PX) scale *= 2;
        return scale;
    }

    // ---- from the native server: video links ---------------------------------------------------------------

    void onVideoPlay(String url, float startSeconds) {
        synchronized (this) {
            if (mode == Mode.MIRROR && video != null) {
                video.release();
                video = null;
            }
            mode = Mode.VIDEO;
            linkUrl = url;
            linkStart = startSeconds;
            stoppedFromTv = false;
            pending.clear();
            lastWidth = lastHeight = 0;
        }
        Log.i(TAG, "video link from " + (clientName.isEmpty() ? "a sender" : clientName));
        main.post(() -> {
            main.removeCallbacks(linkTimeout);
            clearCode();
            releaseLink();
            if (surface != null) startLink();
            showPlayer();
        });
        notifyMode();
    }

    void onVideoScrub(float seconds) {
        main.post(() -> {
            VideoLinkPlayer l = link;
            if (l != null) l.seekTo(seconds);
            else synchronized (this) {
                linkStart = seconds;
            }
        });
    }

    void onVideoRate(float rate) {
        main.post(() -> {
            VideoLinkPlayer l = link;
            if (l != null) l.setRate(rate);
        });
    }

    /** The video stopped; the sender may send another one (the next in its queue), so wait a little. */
    void onVideoStop() {
        if (mode() != Mode.VIDEO) return;
        main.post(() -> {
            releaseLink();
            main.removeCallbacks(linkTimeout);
            main.postDelayed(linkTimeout, LINK_WAIT_MS);
        });
    }

    float videoPlaylistRemove() {
        VideoLinkPlayer l = link;
        if (l == null) return 0f;
        main.post(() -> l.setRate(0f));
        return l.position();
    }

    float[] playbackInfo() {
        VideoLinkPlayer l = link;
        if (l != null) return l.info();
        float start;
        synchronized (this) {
            start = mode == Mode.VIDEO ? linkStart : 0f;
        }
        return new float[] {0f, start, 0f, 0f, 0f, 1f};   // loading
    }

    /** Main thread. */
    private void startLink() {
        String url;
        float start;
        synchronized (this) {
            url = linkUrl;
            start = linkStart;
        }
        if (url == null || surface == null) return;
        link = new VideoLinkPlayer(surface, url, start, new VideoLinkPlayer.Listener() {
            @Override
            public void onVideoSize(int width, int height) {
                reportSize(width, height);
            }

            @Override
            public void onFinished(boolean error) {
                if (error) Toast.makeText(app, R.string.toast_link_failed, Toast.LENGTH_LONG).show();
                // The sender learns it from playbackInfo and stops; close anyway if it doesn't say.
                main.removeCallbacks(linkTimeout);
                main.postDelayed(linkTimeout, error ? 3000 : LINK_WAIT_MS);
            }
        });
    }

    /** Main thread. */
    private void releaseLink() {
        VideoLinkPlayer l = link;
        link = null;
        if (l != null) l.release();
    }

    private final Runnable linkTimeout = () -> {
        if (mode() == Mode.VIDEO && (link == null || link.info()[5] == 0f)) {
            Log.i(TAG, "no video link followed");
            endSession();
        }
    };

    // ---- pairing -------------------------------------------------------------------------------------------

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
        // Stop showing it after two minutes if no mirroring follows (the code was never typed). UxPlay withdraws
        // the code at the same time (patches/uxplay-pin-tries.patch).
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

    static boolean hasKeyFrame(byte[] au) {
        for (int[] nal : Nals.find(au)) {
            if ((au[nal[0]] & 0x1f) == 5) return true;
        }
        return false;
    }
}
