package local.tvmirror;

/**
 * Where the current track is. The sender says it now and then (start, current and end positions as 44.1 kHz RTP
 * timestamps); in between, the position moves on while sound arrives and stands still while it's paused. Times are
 * passed in (SystemClock.elapsedRealtime() in the app) so this can be tested. Not thread-safe: MirrorEngine locks.
 */
final class NowPlaying {
    private static final double RTP_PER_MS = 44.1;

    private long durationMs = -1;      // -1: not known yet
    private long baseMs;               // position at baseTime
    private long baseTime;
    private boolean moving;

    void reset() {
        durationMs = -1;
        baseMs = 0;
        moving = false;
    }

    /** The sender's progress report: RTP timestamps, which wrap around at 2^32. */
    void onProgress(long start, long current, long end, long now) {
        durationMs = Math.round(((end - start) & 0xffffffffL) / RTP_PER_MS);
        baseMs = Math.round(((current - start) & 0xffffffffL) / RTP_PER_MS);
        if (baseMs > durationMs) baseMs = durationMs;
        baseTime = now;
        moving = true;
    }

    /** Sound arrived: if paused, the position moves on again from where it stopped. */
    void onSound(long now) {
        if (!moving && durationMs >= 0) {
            baseTime = now;
            moving = true;
        }
    }

    /** The sender paused or skipped (an audio flush): hold the position until sound or a new report arrives. */
    void onPause(long now) {
        baseMs = positionMs(now);
        baseTime = now;
        moving = false;
    }

    boolean known() {
        return durationMs > 0;
    }

    long durationMs() {
        return Math.max(durationMs, 0);
    }

    long positionMs(long now) {
        long p = baseMs + (moving ? now - baseTime : 0);
        if (durationMs >= 0 && p > durationMs) p = durationMs;
        return Math.max(p, 0);
    }

    /** m:ss, or h:mm:ss from an hour. */
    static String clock(long ms) {
        long s = Math.max(ms, 0) / 1000;
        long h = s / 3600, m = (s / 60) % 60, sec = s % 60;
        return h > 0 ? String.format(java.util.Locale.ROOT, "%d:%02d:%02d", h, m, sec)
                : String.format(java.util.Locale.ROOT, "%d:%02d", m, sec);
    }
}
