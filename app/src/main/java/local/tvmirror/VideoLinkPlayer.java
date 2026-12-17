package local.tvmirror;

import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Surface;

/**
 * Plays a video link: instead of mirroring its screen, an app such as YouTube tells the TV what to play (AirPlay
 * video), and the TV streams it itself. UxPlay fetches the playlist from the sender and serves it at a localhost
 * address (UxPlay's HLS mode); Android's media player plays it from there, and the video itself comes from the
 * app's servers (for YouTube, Google's). The sender controls it (pause, seek, stop) and asks where it is about once a
 * second ({@link #info}). Main thread only, except {@link #info} and {@link #position}.
 */
final class VideoLinkPlayer {
    private static final String TAG = "TVMirror/link";
    private static final int TICK_MS = 500;

    interface Listener {
        void onVideoSize(int width, int height);
        /** The video played to its end, or couldn't play (error true). */
        void onFinished(boolean error);
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final MediaPlayer player = new MediaPlayer();
    private final Listener listener;
    private final float startSeconds;
    private boolean prepared, released;
    private boolean pausedBySender, pausedOnTv;

    // What the sender sees, refreshed every TICK_MS on the main thread and read from UxPlay's thread.
    private volatile float duration, position, rate;
    private volatile boolean finished;

    VideoLinkPlayer(Surface surface, String url, float startSeconds, Listener listener) {
        this.listener = listener;
        this.startSeconds = Math.max(startSeconds, 0f);
        position = this.startSeconds;
        player.setAudioAttributes(new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                .build());
        player.setSurface(surface);
        player.setScreenOnWhilePlaying(true);
        player.setOnPreparedListener(mp -> {
            prepared = true;
            if (this.startSeconds > 0) mp.seekTo((int) (this.startSeconds * 1000));
            if (!pausedBySender && !pausedOnTv) mp.start();
            Log.i(TAG, "video link playing, " + Math.round(mp.getDuration() / 1000f) + " s long");
            tick.run();
        });
        player.setOnVideoSizeChangedListener((mp, w, h) -> {
            if (w > 0 && h > 0) listener.onVideoSize(w, h);
        });
        player.setOnCompletionListener(mp -> finish(false));
        player.setOnErrorListener((mp, what, extra) -> {
            Log.e(TAG, "video link can't play: " + what + "/" + extra);
            finish(true);
            return true;
        });
        try {
            player.setDataSource(url);
            player.prepareAsync();
        } catch (Exception e) {
            Log.e(TAG, "video link can't open", e);
            main.post(() -> finish(true));
        }
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (released || !prepared) return;
            try {
                duration = player.getDuration() / 1000f;
                position = player.getCurrentPosition() / 1000f;
                rate = player.isPlaying() ? 1f : 0f;
            } catch (IllegalStateException ignored) {
                // between states
            }
            main.postDelayed(this, TICK_MS);
        }
    };

    private void finish(boolean error) {
        if (finished) return;
        finished = true;
        rate = 0f;
        main.removeCallbacks(tick);
        listener.onFinished(error);
    }

    /** From the sender: rate 1 plays, 0 pauses. */
    void setRate(float r) {
        pausedBySender = r == 0f;
        if (!pausedBySender) pausedOnTv = false;
        apply();
    }

    /** OK or Play/Pause on the TV remote. The sender sees the change in its next {@link #info}. */
    void togglePause() {
        pausedOnTv = !(pausedOnTv || pausedBySender);
        if (!pausedOnTv) pausedBySender = false;
        apply();
    }

    boolean isPaused() {
        return pausedOnTv || pausedBySender;
    }

    private void apply() {
        if (!prepared || released) return;
        try {
            if (isPaused() && player.isPlaying()) player.pause();
            else if (!isPaused() && !player.isPlaying()) player.start();
            rate = player.isPlaying() ? 1f : 0f;
        } catch (IllegalStateException e) {
            Log.w(TAG, "pause/play ignored: " + e);
        }
    }

    /** From the sender, or left/right on the remote. */
    void seekTo(float seconds) {
        if (!prepared || released) return;
        float d = player.getDuration() / 1000f;
        float s = Math.max(0f, d > 0 ? Math.min(seconds, d - 1f) : seconds);
        player.seekTo((int) (s * 1000));
        position = s;
    }

    void seekBy(float seconds) {
        seekTo(position + seconds);
    }

    float durationSeconds() {
        return duration;
    }

    /** Any thread. */
    float position() {
        return position;
    }

    /**
     * Any thread: {duration, position, rate, seekable start, seekable length, still playing (1) or finished (0)},
     * as tvmirror_jni.c's on_video_acquire_playback_info hands them to UxPlay.
     */
    float[] info() {
        float d = duration;
        return new float[] {d, position, rate, 0f, d, finished ? 0f : 1f};
    }

    void release() {
        if (released) return;
        released = true;
        main.removeCallbacks(tick);
        try {
            player.stop();
        } catch (IllegalStateException ignored) {
            // never started
        }
        player.release();
    }
}
