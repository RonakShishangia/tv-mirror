package local.tvmirror;

/**
 * The JNI boundary with UxPlay's AirPlay library (app/src/main/cpp/tvmirror_jni.c).
 * The static on* methods are called from native threads; they forward to the one {@link MirrorEngine}.
 */
final class NativeBridge {
    static {
        System.loadLibrary("tvmirror");
    }

    private NativeBridge() {}

    /**
     * Announce the TV and start listening. Returns 0 on success, a negative code on failure. With requireCode, a
     * new device must type the code the TV shows (onCode) once; devices that did are kept in registerFile. With
     * videoLinks, apps such as YouTube may send a video for the TV to stream itself (onVideoPlay); language is the
     * TV's (for the video's audio track and subtitles). maxFps caps mirroring's frame rate (30 or 60).
     */
    static native int nativeStart(String name, String deviceId, String keyFile, int width, int height, int maxFps,
                                  boolean requireCode, String registerFile, boolean videoLinks, String language);

    static native void nativeStop();

    /** Drop the current sender (its mirroring, music or video ends) and keep listening. */
    static native void nativeDisconnect();

    /** "Allow new devices now" was pressed on the TV: new devices may ask for codes again (see onPairingPaused). */
    static native void nativeAllowPairing();

    private static volatile MirrorEngine engine;

    static void setEngine(MirrorEngine e) {
        engine = e;
    }

    // ---- called from native code: mirroring ------------------------------------------------------------------

    static void onVideo(byte[] accessUnit, long ntpTime, boolean h265) {
        MirrorEngine e = engine;
        if (e != null) e.onVideo(accessUnit, h265);
    }

    /** ct 4 or 8: AAC packets. ct 2: Apple Lossless, already decoded to 16-bit stereo PCM. */
    static void onAudio(byte[] packet, int ct, long ntpTime) {
        MirrorEngine e = engine;
        if (e != null) e.onAudio(packet, ct);
    }

    static void onAudioFormat(int ct, int samplesPerFrame, boolean usingScreen) {
        MirrorEngine e = engine;
        if (e != null) e.onAudioFormat(ct, usingScreen);
    }

    static void onVideoSize(int codec, int widthSource, int heightSource, int width, int height) {
        MirrorEngine e = engine;
        if (e != null) e.onVideoSize(widthSource, heightSource);
    }

    static void onConnections(int open) {
        MirrorEngine e = engine;
        if (e != null) e.onConnections(open);
    }

    static void onVideoReset(int type) {
        MirrorEngine e = engine;
        if (e != null) e.onVideoReset(type);
    }

    static void onVolume(float db) {
        MirrorEngine e = engine;
        if (e != null) e.onVolume(db);
    }

    static void onFlush(int kind) {
        MirrorEngine e = engine;
        if (e != null) e.onFlush(kind);
    }

    static void onClient(String name) {
        MirrorEngine e = engine;
        if (e != null) e.onClient(name);
    }

    // ---- pairing ---------------------------------------------------------------------------------------------

    static void onCode(String code) {
        MirrorEngine e = engine;
        if (e != null) e.onCode(code);
    }

    /** Too many codes went unused: new devices can't pair for this many seconds (said once per pause). */
    static void onPairingPaused(int seconds) {
        MirrorEngine e = engine;
        if (e != null) e.onPairingPaused(seconds);
    }

    // ---- music -----------------------------------------------------------------------------------------------

    /** Track details: a DMAP listing item (see {@link Dmap}). */
    static void onMetadata(byte[] dmap) {
        MirrorEngine e = engine;
        if (e != null) e.onMetadata(dmap);
    }

    /** Cover art, JPEG or PNG. */
    static void onCoverArt(byte[] image) {
        MirrorEngine e = engine;
        if (e != null) e.onCoverArt(image);
    }

    /** Track progress as 44.1 kHz RTP timestamps (unsigned 32-bit values). */
    static void onProgress(long start, long current, long end) {
        MirrorEngine e = engine;
        if (e != null) e.onProgress(start, current, end);
    }

    /** The sender stopped sending music. */
    static void onAudioEnded() {
        MirrorEngine e = engine;
        if (e != null) e.onAudioEnded();
    }

    /** Where the TV remote's play/pause, next and previous can be sent (see {@link DacpClient}). */
    static void onRemote(String dacpId, String activeRemote) {
        MirrorEngine e = engine;
        if (e != null) e.onRemote(dacpId, activeRemote);
    }

    // ---- video links -----------------------------------------------------------------------------------------

    static void onVideoPlay(String url, float startSeconds) {
        MirrorEngine e = engine;
        if (e != null) e.onVideoPlay(url, startSeconds);
    }

    static void onVideoScrub(float seconds) {
        MirrorEngine e = engine;
        if (e != null) e.onVideoScrub(seconds);
    }

    /** 1 plays, 0 pauses. */
    static void onVideoRate(float rate) {
        MirrorEngine e = engine;
        if (e != null) e.onVideoRate(rate);
    }

    static void onVideoStop() {
        MirrorEngine e = engine;
        if (e != null) e.onVideoStop();
    }

    /** The sender replaces the video: pause it and return where it was, in seconds. */
    static float videoPlaylistRemove() {
        MirrorEngine e = engine;
        return e != null ? e.videoPlaylistRemove() : 0f;
    }

    /** {duration, position, rate, seekable start, seekable length, still playing (1/0)}: see VideoLinkPlayer.info. */
    static float[] playbackInfo() {
        MirrorEngine e = engine;
        return e != null ? e.playbackInfo() : new float[] {0f, 0f, 0f, 0f, 0f, 0f};
    }
}
