/*
 * TV Mirror: the bridge between UxPlay's AirPlay library (third_party/uxplay/lib) and the Android app.
 *
 * Native code only runs the AirPlay protocol: the device announcement (UxPlay's built-in mDNS), pairing,
 * FairPlay, and receiving and decrypting the streams. Decrypted H.264 video and AAC audio are handed to Java
 * (NativeBridge), which decodes them with Android's MediaCodec. This replaces UxPlay's GStreamer renderers
 * and its GLib main loop (uxplay.cpp), whose start-up order and reset handling this file follows.
 *
 * GPL-3.0, like UxPlay.
 */
#include <jni.h>
#include <android/log.h>
#include <pthread.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include <unistd.h>

#include "raop.h"
#include "dnssd.h"
#include "logger.h"
#include "stream.h"

#define TAG "TVMirror"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

#define MISSED_FEEDBACK_LIMIT 15   /* seconds without a client heartbeat before the server resets (uxplay default) */

/* ---- JNI plumbing --------------------------------------------------------------------------------------- */

static JavaVM *g_vm;
static jclass g_bridge;            /* local.tvmirror.NativeBridge (global ref) */
static jmethodID m_on_video, m_on_audio, m_on_audio_format, m_on_video_size, m_on_connections,
                 m_on_video_reset, m_on_volume, m_on_flush, m_on_client, m_on_code, m_on_pairing_paused;
static pthread_key_t g_env_key;

static void detach_thread(void *unused) {
    (void) unused;
    (*g_vm)->DetachCurrentThread(g_vm);
}

/* Callbacks arrive on UxPlay's own threads: attach each one once, detach when it exits. */
static JNIEnv *env_for_thread(void) {
    JNIEnv *env = NULL;
    if ((*g_vm)->GetEnv(g_vm, (void **) &env, JNI_VERSION_1_6) == JNI_OK) {
        return env;
    }
    if ((*g_vm)->AttachCurrentThread(g_vm, &env, NULL) != JNI_OK) {
        return NULL;
    }
    pthread_setspecific(g_env_key, env);
    return env;
}

static void clear_exception(JNIEnv *env) {
    if ((*env)->ExceptionCheck(env)) {
        (*env)->ExceptionDescribe(env);
        (*env)->ExceptionClear(env);
    }
}

/* ---- server state ----------------------------------------------------------------------------------------- */

static raop_t *raop;
static dnssd_t *dnssd;
static pthread_t control_thread;
static pthread_mutex_t state_lock = PTHREAD_MUTEX_INITIALIZER;
static volatile bool running;
static volatile bool reset_requested;
static volatile int open_connections;
static volatile int missed_feedback;
static volatile bool feedback_seen;      /* the sender has started sending heartbeats on this connection */
static double current_volume_db = 0.0;   /* AirPlay volume, -30..0 dB, -144 = mute */
static char host_label[64] = "TV-Mirror";

/* ---- devices allowed in (when a code is required) ----------------------------------------------------------
 * With "require a code" on, a new iPhone, iPad or Mac must type the 4-digit code the TV shows once. Its pairing
 * key (Ed25519 public key, base64, 44 characters) is then kept in a file, so it isn't asked again. Keys not in the
 * list are refused, so a sender that skips the code can't get in. */
#define KEY_B64_LEN 44
static volatile bool require_code;
static char register_path[512];
static char (*known_keys)[KEY_B64_LEN + 1];
static int known_count, known_capacity;
static pthread_mutex_t register_lock = PTHREAD_MUTEX_INITIALIZER;

static void remember_key_locked(const char *pk) {
    if (strlen(pk) != KEY_B64_LEN) return;
    for (int i = 0; i < known_count; i++) {
        if (!strcmp(known_keys[i], pk)) return;
    }
    if (known_count == known_capacity) {
        int cap = known_capacity ? known_capacity * 2 : 8;
        void *grown = realloc(known_keys, (size_t) cap * sizeof(*known_keys));
        if (!grown) return;
        known_keys = grown;
        known_capacity = cap;
    }
    memcpy(known_keys[known_count], pk, KEY_B64_LEN);
    known_keys[known_count][KEY_B64_LEN] = '\0';
    known_count++;
}

/* ---- limit on pairing codes nobody typed ------------------------------------------------------------------
 * Each pairing attempt gets a new random code and up to 3 guesses at it (patches/uxplay-pin-tries.patch), but a
 * script on the home network could keep asking for codes until a guess lands. So after FREE_CODES codes in a row
 * with no device pairing, new codes are refused for a while: 1 minute, doubling with each further code, up to an
 * hour. A device pairing, or the "Allow new devices now" button on the TV, clears the count. Devices already
 * allowed in never need a code, so they connect as usual. */
#define FREE_CODES 5
#define FIRST_PAUSE_S 60
#define LONGEST_PAUSE_S 3600
static pthread_mutex_t pairing_lock = PTHREAD_MUTEX_INITIALIZER;
static int unused_codes;          /* codes shown since a device last paired */
static double paused_until;       /* CLOCK_MONOTONIC seconds: no new codes before this */
static bool pause_reported;       /* the TV already said pairing is paused, for this pause */

static double monotonic_s(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (double) ts.tv_sec + (double) ts.tv_nsec / 1e9;
}

static void allow_pairing(void) {
    pthread_mutex_lock(&pairing_lock);
    unused_codes = 0;
    paused_until = 0;
    pause_reported = false;
    pthread_mutex_unlock(&pairing_lock);
}

/* Called for each code UxPlay makes. Returns 0 if the code may be shown, else the seconds left in the pause
 * (and *tell is set the first time in a pause, so the TV says it once rather than at every attempt). */
static int pairing_pause_left(bool *tell) {
    int left = 0;
    *tell = false;
    pthread_mutex_lock(&pairing_lock);
    double now = monotonic_s();
    if (now < paused_until) {
        left = (int) (paused_until - now) + 1;
        *tell = !pause_reported;
        pause_reported = true;
    } else if (++unused_codes >= FREE_CODES) {
        int doublings = unused_codes - FREE_CODES;
        int pause = doublings >= 6 ? LONGEST_PAUSE_S : FIRST_PAUSE_S << doublings;
        if (pause > LONGEST_PAUSE_S) pause = LONGEST_PAUSE_S;
        paused_until = now + pause;
        pause_reported = false;
    }
    pthread_mutex_unlock(&pairing_lock);
    return left;
}

static void load_known_keys(void) {
    pthread_mutex_lock(&register_lock);
    known_count = 0;
    FILE *f = register_path[0] ? fopen(register_path, "r") : NULL;
    if (f) {
        char line[512];
        while (fgets(line, sizeof(line), f)) {
            if (strlen(line) > KEY_B64_LEN && line[KEY_B64_LEN] == ',') {
                line[KEY_B64_LEN] = '\0';
                remember_key_locked(line);
            }
        }
        fclose(f);
    }
    int n = known_count;
    pthread_mutex_unlock(&register_lock);
    __android_log_print(ANDROID_LOG_INFO, "TVMirror", "%d device(s) already allowed in", n);
}

/* UxPlay's mDNS names the host after gethostname(), which is "localhost" on Android: CMakeLists.txt renames
 * the call in dnssd_mdnsd.c to this function, so the TV announces itself under a host name of its own. */
int tvmirror_gethostname(char *name, size_t len) {
    if (!name || len == 0) {
        return -1;
    }
    strncpy(name, host_label, len - 1);
    name[len - 1] = '\0';
    return 0;
}

/* ---- UxPlay callbacks ------------------------------------------------------------------------------------- */

static void log_callback(void *cls, int level, const char *msg) {
    (void) cls;
    int prio = level <= LOGGER_ERR ? ANDROID_LOG_ERROR
             : level == LOGGER_WARNING ? ANDROID_LOG_WARN
             : level >= LOGGER_DEBUG ? ANDROID_LOG_DEBUG : ANDROID_LOG_INFO;
    __android_log_print(prio, TAG "/uxplay", "%s", msg);
}

static void notify_connections(void) {
    JNIEnv *env = env_for_thread();
    if (!env) return;
    (*env)->CallStaticVoidMethod(env, g_bridge, m_on_connections, (jint) open_connections);
    clear_exception(env);
}

static void conn_init(void *cls) {
    (void) cls;
    if (open_connections == 0) feedback_seen = false;
    open_connections++;
    LOGI("connections open: %d", open_connections);
    notify_connections();
}

static void conn_destroy(void *cls) {
    (void) cls;
    if (open_connections > 0) open_connections--;
    LOGI("connections open: %d", open_connections);
    notify_connections();
}

static void conn_feedback(void *cls) {
    (void) cls;
    missed_feedback = 0;
    feedback_seen = true;
}

static void conn_reset(void *cls, int reason) {
    (void) cls;
    LOGI("conn_reset reason %d: the server restarts its listener", reason);
    reset_requested = true;
}

static void video_reset(void *cls, reset_type_t type) {
    (void) cls;
    LOGI("video_reset type %d", (int) type);
    JNIEnv *env = env_for_thread();
    if (!env) return;
    (*env)->CallStaticVoidMethod(env, g_bridge, m_on_video_reset, (jint) type);
    clear_exception(env);
}

static int video_set_codec_and_size(void *cls, video_codec_t codec, unsigned short width_source,
                                    unsigned short height_source, unsigned short x_offset,
                                    unsigned short y_offset, unsigned short width, unsigned short height) {
    (void) cls; (void) x_offset; (void) y_offset;
    LOGI("video codec %d, source %ux%u, shown %ux%u", (int) codec, width_source, height_source, width, height);
    JNIEnv *env = env_for_thread();
    if (!env) return 0;
    (*env)->CallStaticVoidMethod(env, g_bridge, m_on_video_size, (jint) codec, (jint) width_source,
                                 (jint) height_source, (jint) width, (jint) height);
    clear_exception(env);
    return 0;
}

static void video_process(void *cls, raop_ntp_t *ntp, video_decode_struct *data) {
    (void) cls; (void) ntp;
    if (!data || !data->data || data->data_len <= 0) return;
    JNIEnv *env = env_for_thread();
    if (!env) return;
    jbyteArray buf = (*env)->NewByteArray(env, data->data_len);
    if (!buf) { clear_exception(env); return; }
    (*env)->SetByteArrayRegion(env, buf, 0, data->data_len, (const jbyte *) data->data);
    (*env)->CallStaticVoidMethod(env, g_bridge, m_on_video, buf, (jlong) data->ntp_time_remote,
                                 (jboolean) data->is_h265);
    clear_exception(env);
    (*env)->DeleteLocalRef(env, buf);
}

static void audio_process(void *cls, raop_ntp_t *ntp, audio_decode_struct *data) {
    (void) cls; (void) ntp;
    if (!data || !data->data || data->data_len <= 0) return;
    JNIEnv *env = env_for_thread();
    if (!env) return;
    jbyteArray buf = (*env)->NewByteArray(env, data->data_len);
    if (!buf) { clear_exception(env); return; }
    (*env)->SetByteArrayRegion(env, buf, 0, data->data_len, (const jbyte *) data->data);
    (*env)->CallStaticVoidMethod(env, g_bridge, m_on_audio, buf, (jint) data->ct, (jlong) data->ntp_time_remote);
    clear_exception(env);
    (*env)->DeleteLocalRef(env, buf);
}

static void audio_get_format(void *cls, unsigned char *ct, unsigned short *spf, bool *using_screen,
                             bool *is_media, uint64_t *audio_format) {
    (void) cls; (void) audio_format;
    LOGI("audio format ct=%d spf=%d usingScreen=%d isMedia=%d", *ct, *spf, *using_screen, *is_media);
    JNIEnv *env = env_for_thread();
    if (!env) return;
    (*env)->CallStaticVoidMethod(env, g_bridge, m_on_audio_format, (jint) *ct, (jint) *spf,
                                 (jboolean) *using_screen);
    clear_exception(env);
}

static void audio_set_volume(void *cls, float volume) {
    (void) cls;
    current_volume_db = volume;
    JNIEnv *env = env_for_thread();
    if (!env) return;
    (*env)->CallStaticVoidMethod(env, g_bridge, m_on_volume, (jfloat) volume);
    clear_exception(env);
}

static double audio_set_client_volume(void *cls) {
    (void) cls;
    return current_volume_db;
}

static void flush(int kind) {
    JNIEnv *env = env_for_thread();
    if (!env) return;
    (*env)->CallStaticVoidMethod(env, g_bridge, m_on_flush, (jint) kind);
    clear_exception(env);
}
static void audio_flush(void *cls) { (void) cls; flush(0); }
static void video_flush(void *cls) { (void) cls; flush(1); }

static void report_client_request(void *cls, char *deviceid, char *model, char *name, bool *admit) {
    (void) cls; (void) deviceid;
    *admit = true;   /* anyone on the home network may mirror, like an Apple TV with no access control */
    LOGI("connection request from %s (%s)", name ? name : "?", model ? model : "?");
    JNIEnv *env = env_for_thread();
    if (!env) return;
    jstring jname = (*env)->NewStringUTF(env, name ? name : "");
    (*env)->CallStaticVoidMethod(env, g_bridge, m_on_client, jname);
    clear_exception(env);
    (*env)->DeleteLocalRef(env, jname);
}

static const char *passwd(void *cls, int *len) {
    (void) cls;
    /* -2: access is controlled by the on-screen code (pairing), not a password; 0: anyone may connect */
    *len = require_code ? -2 : 0;
    return NULL;
}

/* A new device asked to pair: show the code it must type (UxPlay makes a new random one each time). */
static void display_pin(void *cls, char *pin) {
    (void) cls;
    bool tell;
    int left = pairing_pause_left(&tell);
    if (left > 0) {
        /* Withdraw the code UxPlay just made, unseen. The sender's next step (pair-setup-pin) then finds no
         * code and is refused, so it gets no guess at all. This runs on UxPlay's request thread, before that step. */
        if (raop) raop_set_plist(raop, "pin", 0);
        LOGI("refused a new pairing: too many unused codes, paused for %d more seconds", left);
        JNIEnv *penv = tell ? env_for_thread() : NULL;
        if (penv) {
            (*penv)->CallStaticVoidMethod(penv, g_bridge, m_on_pairing_paused, (jint) left);
            clear_exception(penv);
        }
        return;
    }
    LOGI("showing the pairing code on the TV");
    JNIEnv *env = env_for_thread();
    if (!env) return;
    jstring jcode = (*env)->NewStringUTF(env, pin ? pin : "");
    (*env)->CallStaticVoidMethod(env, g_bridge, m_on_code, jcode);
    clear_exception(env);
    (*env)->DeleteLocalRef(env, jcode);
}

/* The device typed the right code: remember its key so it isn't asked again. */
static void register_client(void *cls, const char *device_id, const char *pk, const char *name) {
    (void) cls;
    if (!require_code || !pk || strlen(pk) != KEY_B64_LEN) return;
    pthread_mutex_lock(&register_lock);
    remember_key_locked(pk);
    FILE *f = register_path[0] ? fopen(register_path, "a") : NULL;
    if (f) {
        char clean[128];
        int j = 0;
        for (const char *c = name ? name : ""; *c && j < (int) sizeof(clean) - 1; c++) {
            if (*c != '\n' && *c != '\r' && *c != ',') clean[j++] = *c;
        }
        clean[j] = '\0';
        fprintf(f, "%s,%s,%s\n", pk, device_id ? device_id : "", clean);
        fclose(f);
    }
    pthread_mutex_unlock(&register_lock);
    allow_pairing();   /* someone typed a code: start counting unused codes again from zero */
    LOGI("new device allowed in: %s", name ? name : "?");
}

/* A device that paired before comes back: let it in only if its key is on the list. */
static bool check_register(void *cls, const char *pk) {
    (void) cls;
    if (!require_code) return true;
    bool found = false;
    pthread_mutex_lock(&register_lock);
    for (int i = 0; pk && i < known_count; i++) {
        if (!strcmp(known_keys[i], pk)) { found = true; break; }
    }
    pthread_mutex_unlock(&register_lock);
    if (!found) LOGI("refused a device that has not typed the code on this TV");
    return found;
}

/* Callbacks this app has no use for: kept as no-ops so the library never calls a NULL pointer. */
static void video_pause(void *cls) { (void) cls; }
static void video_resume(void *cls) { (void) cls; }
static void export_dacp(void *cls, const char *a, const char *d) { (void) cls; (void) a; (void) d; }
static void audio_set_metadata(void *cls, const void *b, int l) { (void) cls; (void) b; (void) l; }
static void audio_set_coverart(void *cls, const void *b, int l) { (void) cls; (void) b; (void) l; }
static void audio_stop_coverart_rendering(void *cls) { (void) cls; }
static void audio_set_progress(void *cls, uint32_t *s, uint32_t *c, uint32_t *e) { (void) cls; (void) s; (void) c; (void) e; }
static void get_custom_profile(void *cls, const char **profile) { (void) cls; *profile = NULL; }
static void on_video_play(void *cls, const char *l, const float p) { (void) cls; (void) l; (void) p; }
static void on_video_scrub(void *cls, const float p) { (void) cls; (void) p; }
static void on_video_rate(void *cls, const float r) { (void) cls; (void) r; }
static void on_video_stop(void *cls) { (void) cls; }
static float on_video_playlist_remove(void *cls) { (void) cls; return 0.0f; }
static void on_video_acquire_playback_info(void *cls, playback_info_t *p) { (void) cls; (void) p; }

/* ---- control thread: what uxplay.cpp's GLib main loop did ------------------------------------------------- */

static void restart_listener(void) {
    unsigned short port = raop_get_port(raop);
    raop_stop_httpd(raop);
    raop_remove_known_connections(raop);
    open_connections = 0;
    missed_feedback = 0;
    feedback_seen = false;
    raop_start_httpd(raop, &port);
    raop_set_port(raop, port);
    LOGI("listener restarted on port %u", port);
    notify_connections();
}

static void *control_loop(void *arg) {
    (void) arg;
    while (running) {
        sleep(1);
        if (!running) break;
        pthread_mutex_lock(&state_lock);
        /* Only once heartbeats have started: while someone types the pairing code there are none yet. */
        if (open_connections > 0 && feedback_seen) {
            if (++missed_feedback > MISSED_FEEDBACK_LIMIT) {
                LOGI("no heartbeat from the client for %d s: resetting", MISSED_FEEDBACK_LIMIT);
                reset_requested = true;
            }
        } else {
            missed_feedback = 0;
        }
        if (reset_requested && raop) {
            reset_requested = false;
            restart_listener();
        }
        pthread_mutex_unlock(&state_lock);
    }
    return NULL;
}

/* ---- start / stop ----------------------------------------------------------------------------------------- */

static void set_features(dnssd_t *d) {
    /* uxplay.cpp start_dnssd(), with HLS video off and H.265 off. Bit 27 (legacy pairing) is what makes Apple
     * devices ask for the on-screen code, so it's on only when a code is required. */
    static const signed char bits[32] = {
        0, 1, 1, 0,   0, 1, 1, 1,   0, 1, 1, 1,   1, 1, 1, 1,
        1, 1, 1, 1,   1, 1, 1, 0,   0, 1, 0, 0,   1, 0, 1, 0 };
    for (int i = 0; i < 32; i++) {
        dnssd_set_airplay_features(d, i, bits[i]);
    }
    dnssd_set_airplay_features(d, 27, require_code ? 1 : 0);
    dnssd_set_airplay_features(d, 42, 0);   /* no H.265 */
}

static int parse_mac(const char *mac, char out[6]) {
    unsigned int b[6];
    if (sscanf(mac, "%x:%x:%x:%x:%x:%x", &b[0], &b[1], &b[2], &b[3], &b[4], &b[5]) != 6) return -1;
    for (int i = 0; i < 6; i++) out[i] = (char) b[i];
    return 0;
}

static void stop_locked(void) {
    if (dnssd) {
        dnssd_unregister_raop(dnssd);
        dnssd_unregister_airplay(dnssd);
    }
    if (raop) {
        raop_destroy(raop);
        raop = NULL;
    }
    if (dnssd) {
        dnssd_destroy(dnssd);
        dnssd = NULL;
    }
    open_connections = 0;
}

JNIEXPORT jint JNICALL
Java_local_tvmirror_NativeBridge_nativeStart(JNIEnv *env, jclass clazz, jstring jname, jstring jmac,
                                             jstring jkeyfile, jint width, jint height, jint max_fps,
                                             jboolean jrequire_code, jstring jregister_file) {
    (void) clazz;
    pthread_mutex_lock(&state_lock);
    if (raop) {
        pthread_mutex_unlock(&state_lock);
        return 0;   /* already running */
    }
    const char *name = (*env)->GetStringUTFChars(env, jname, NULL);
    const char *mac = (*env)->GetStringUTFChars(env, jmac, NULL);
    const char *keyfile = (*env)->GetStringUTFChars(env, jkeyfile, NULL);
    const char *register_file = (*env)->GetStringUTFChars(env, jregister_file, NULL);
    int result = 0;
    char hw[6];

    if (parse_mac(mac, hw)) {
        LOGE("bad device id %s", mac);
        result = -1;
        goto done;
    }
    /* host name: TV-Mirror-<last three bytes of the device id> */
    snprintf(host_label, sizeof(host_label), "TV-Mirror-%02x%02x%02x",
             (unsigned char) hw[3], (unsigned char) hw[4], (unsigned char) hw[5]);

    ntp_global_init();

    require_code = jrequire_code;
    snprintf(register_path, sizeof(register_path), "%s", register_file ? register_file : "");
    if (require_code) load_known_keys();

    int err = 0;
    /* pin_pw 1: the TXT record tells senders the receiver uses an on-screen code */
    dnssd = dnssd_init(name, (int) strlen(name), hw, 6, require_code ? 1 : 0, &err);
    if (err || !dnssd) {
        LOGE("dnssd_init failed: %d", err);
        dnssd = NULL;
        result = -2;
        goto done;
    }
    set_features(dnssd);

    raop_callbacks_t cbs;
    memset(&cbs, 0, sizeof(cbs));
    cbs.conn_init = conn_init;
    cbs.conn_destroy = conn_destroy;
    cbs.conn_reset = conn_reset;
    cbs.conn_feedback = conn_feedback;
    cbs.audio_process = audio_process;
    cbs.video_process = video_process;
    cbs.audio_flush = audio_flush;
    cbs.video_flush = video_flush;
    cbs.video_pause = video_pause;
    cbs.video_resume = video_resume;
    cbs.audio_set_client_volume = audio_set_client_volume;
    cbs.audio_set_volume = audio_set_volume;
    cbs.audio_get_format = audio_get_format;
    cbs.audio_set_metadata = audio_set_metadata;
    cbs.audio_set_coverart = audio_set_coverart;
    cbs.audio_stop_coverart_rendering = audio_stop_coverart_rendering;
    cbs.audio_set_progress = audio_set_progress;
    cbs.report_client_request = report_client_request;
    cbs.display_pin = display_pin;
    cbs.register_client = register_client;
    cbs.check_register = check_register;
    cbs.passwd = passwd;
    cbs.export_dacp = export_dacp;
    cbs.video_reset = video_reset;
    cbs.video_set_codec_and_size = video_set_codec_and_size;
    cbs.get_custom_profile = get_custom_profile;
    cbs.on_video_play = on_video_play;
    cbs.on_video_scrub = on_video_scrub;
    cbs.on_video_rate = on_video_rate;
    cbs.on_video_stop = on_video_stop;
    cbs.on_video_playlist_remove = on_video_playlist_remove;
    cbs.on_video_acquire_playback_info = on_video_acquire_playback_info;

    raop = raop_init(&cbs);
    if (!raop) {
        LOGE("raop_init failed");
        result = -3;
        goto fail;
    }
    raop_set_log_callback(raop, log_callback, NULL);
    raop_set_log_level(raop, LOGGER_INFO);
    /* nohold = 1: a second phone that starts mirroring takes over from the first */
    if (raop_init2(raop, 1, mac, keyfile)) {
        LOGE("raop_init2 failed");
        free(raop);
        raop = NULL;
        result = -4;
        goto fail;
    }
    raop_set_plist(raop, "width", width);
    raop_set_plist(raop, "height", height);
    raop_set_plist(raop, "refreshRate", 60);
    raop_set_plist(raop, "maxFPS", max_fps);
    raop_set_plist(raop, "overscanned", 0);
    if (require_code) raop_set_plist(raop, "pin", 0);   /* 0: a new random code for each pairing */

    unsigned short tcp[2] = {0, 0};
    unsigned short udp[3] = {0, 0, 0};
    raop_set_tcp_ports(raop, tcp);
    raop_set_udp_ports(raop, udp);
    unsigned short port = raop_get_port(raop);
    raop_start_httpd(raop, &port);
    raop_set_port(raop, port);
    raop_set_dnssd(raop, dnssd);

    if (dnssd_register_raop(dnssd, port) || dnssd_register_airplay(dnssd, port)) {
        LOGE("could not announce the TV on the network (mDNS, UDP 5353)");
        result = -5;
        goto fail;
    }
    LOGI("AirPlay receiver \"%s\" listening on port %u, host %s.local, code for new devices: %s",
         name, port, host_label, require_code ? "on" : "off");

    open_connections = 0;
    missed_feedback = 0;
    feedback_seen = false;
    reset_requested = false;
    running = true;
    pthread_create(&control_thread, NULL, control_loop, NULL);
    goto done;

fail:
    stop_locked();
done:
    pthread_mutex_unlock(&state_lock);
    (*env)->ReleaseStringUTFChars(env, jname, name);
    (*env)->ReleaseStringUTFChars(env, jmac, mac);
    (*env)->ReleaseStringUTFChars(env, jkeyfile, keyfile);
    (*env)->ReleaseStringUTFChars(env, jregister_file, register_file);
    return result;
}

JNIEXPORT void JNICALL
Java_local_tvmirror_NativeBridge_nativeStop(JNIEnv *env, jclass clazz) {
    (void) env; (void) clazz;
    bool was_running = running;
    running = false;
    if (was_running) {
        pthread_join(control_thread, NULL);
    }
    pthread_mutex_lock(&state_lock);
    stop_locked();
    pthread_mutex_unlock(&state_lock);
    LOGI("AirPlay receiver stopped");
}

/* "Allow new devices now", pressed on the TV: lift a pause on pairing codes (see pairing_pause_left). */
JNIEXPORT void JNICALL
Java_local_tvmirror_NativeBridge_nativeAllowPairing(JNIEnv *env, jclass clazz) {
    (void) env; (void) clazz;
    allow_pairing();
}

/* Back on the remote: drop the sender's connection (its mirroring ends) and keep listening for the next one. */
JNIEXPORT void JNICALL
Java_local_tvmirror_NativeBridge_nativeDisconnect(JNIEnv *env, jclass clazz) {
    (void) env; (void) clazz;
    reset_requested = true;
}

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *reserved) {
    (void) reserved;
    g_vm = vm;
    JNIEnv *env;
    if ((*vm)->GetEnv(vm, (void **) &env, JNI_VERSION_1_6) != JNI_OK) return JNI_ERR;
    jclass local = (*env)->FindClass(env, "local/tvmirror/NativeBridge");
    if (!local) return JNI_ERR;
    g_bridge = (jclass) (*env)->NewGlobalRef(env, local);
    (*env)->DeleteLocalRef(env, local);
    m_on_video = (*env)->GetStaticMethodID(env, g_bridge, "onVideo", "([BJZ)V");
    m_on_audio = (*env)->GetStaticMethodID(env, g_bridge, "onAudio", "([BIJ)V");
    m_on_audio_format = (*env)->GetStaticMethodID(env, g_bridge, "onAudioFormat", "(IIZ)V");
    m_on_video_size = (*env)->GetStaticMethodID(env, g_bridge, "onVideoSize", "(IIIII)V");
    m_on_connections = (*env)->GetStaticMethodID(env, g_bridge, "onConnections", "(I)V");
    m_on_video_reset = (*env)->GetStaticMethodID(env, g_bridge, "onVideoReset", "(I)V");
    m_on_volume = (*env)->GetStaticMethodID(env, g_bridge, "onVolume", "(F)V");
    m_on_flush = (*env)->GetStaticMethodID(env, g_bridge, "onFlush", "(I)V");
    m_on_client = (*env)->GetStaticMethodID(env, g_bridge, "onClient", "(Ljava/lang/String;)V");
    m_on_code = (*env)->GetStaticMethodID(env, g_bridge, "onCode", "(Ljava/lang/String;)V");
    m_on_pairing_paused = (*env)->GetStaticMethodID(env, g_bridge, "onPairingPaused", "(I)V");
    if (!m_on_video || !m_on_audio || !m_on_audio_format || !m_on_video_size || !m_on_connections ||
        !m_on_video_reset || !m_on_volume || !m_on_flush || !m_on_client || !m_on_code ||
        !m_on_pairing_paused) {
        return JNI_ERR;
    }
    pthread_key_create(&g_env_key, detach_thread);
    return JNI_VERSION_1_6;
}
