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
     * new device must type the code the TV shows (onCode) once; devices that did are kept in registerFile.
     */
    static native int nativeStart(String name, String deviceId, String keyFile, int width, int height, int maxFps,
                                  boolean requireCode, String registerFile);

    static native void nativeStop();

    /** Drop the current sender (its mirroring ends) and keep listening. */
    static native void nativeDisconnect();

    /** "Allow new devices now" was pressed on the TV: new devices may ask for codes again (see onPairingPaused). */
    static native void nativeAllowPairing();

    private static volatile MirrorEngine engine;

    static void setEngine(MirrorEngine e) {
        engine = e;
    }

    // ---- called from native code ---------------------------------------------------------------------------

    static void onVideo(byte[] accessUnit, long ntpTime, boolean h265) {
        MirrorEngine e = engine;
        if (e != null) e.onVideo(accessUnit, h265);
    }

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

    static void onCode(String code) {
        MirrorEngine e = engine;
        if (e != null) e.onCode(code);
    }

    /** Too many codes went unused: new devices can't pair for this many seconds (said once per pause). */
    static void onPairingPaused(int seconds) {
        MirrorEngine e = engine;
        if (e != null) e.onPairingPaused(seconds);
    }
}
