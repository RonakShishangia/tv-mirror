package local.tvmirror;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

/**
 * The player screen. Opened by MirrorEngine when a sender starts mirroring (full-screen picture), plays music
 * (now playing: cover art, track and progress), sends a video link (full-screen video with a progress bar on
 * demand), or a new device must type a code; or from Home by the user (how to connect, and the settings).
 * Back ends what's playing; Home ends mirroring and video, while music plays on.
 */
public final class MirrorActivity extends Activity implements SurfaceHolder.Callback, MirrorEngine.Ui {
    static final String EXTRA_SESSION = "session";
    private static final int TICK_MS = 500;
    private static final int SEEK_STEP_S = 10;
    private static final long OVERLAY_MS = 3000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private MirrorEngine engine;
    private FrameLayout root;
    private SurfaceView surfaceView;
    // home and pairing
    private LinearLayout panel;
    private TextView status;
    private TextView codeView;
    private LinearLayout buttons;
    private TextView codeButton, forgetButton, smoothButton, linksButton, overlayButton, allowButton;
    private TextView credit;
    // music
    private LinearLayout nowPlaying;
    private ImageView coverView;
    private TextView titleView, artistView, albumView, elapsedView, remainingView, hintView;
    private ProgressBar trackBar;
    private Bitmap shownCover;
    // video link
    private LinearLayout linkBar;
    private ProgressBar linkProgress;
    private TextView linkTime;
    private long linkBarUntil;

    private int videoW, videoH;
    private boolean leaving;
    private boolean overlaySettingMissing;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        MirrorService.start(this);
        engine = MirrorEngine.get(this);

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        surfaceView = new SurfaceView(this);
        surfaceView.getHolder().addCallback(this);
        root.addView(surfaceView, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER));

        buildPanel();
        buildNowPlaying();
        buildLinkBar();

        credit = text(14, 0x99FFFFFF);
        credit.setText(getString(R.string.credit, versionName()));
        FrameLayout.LayoutParams creditLp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        creditLp.bottomMargin = dp(24);
        root.addView(credit, creditLp);

        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> fitVideo());
        setContentView(root);
        root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    private void buildPanel() {
        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        status = text(22, Color.WHITE);
        panel.addView(status);
        codeView = text(96, Color.WHITE);
        codeView.setLetterSpacing(0.3f);
        codeView.setPadding(0, dp(16), 0, 0);
        panel.addView(codeView);

        codeButton = button(v -> MirrorService.setRequiresCode(this, !MirrorService.requiresCode(this)));
        forgetButton = button(v -> {
            MirrorService.forgetAllowedDevices(this);
            Toast.makeText(this, R.string.devices_forgotten, Toast.LENGTH_LONG).show();
        });
        smoothButton = button(v -> MirrorService.setSmoothMotion(this, !MirrorService.smoothMotion(this)));
        linksButton = button(v -> MirrorService.setVideoLinks(this, !MirrorService.videoLinks(this)));
        overlayButton = button(v -> openOverlaySetting());
        // Only someone holding the remote can press this, which is the point (see MirrorEngine.onPairingPaused).
        allowButton = button(v -> engine.allowPairing());

        buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.VERTICAL);
        buttons.setGravity(Gravity.CENTER_HORIZONTAL);
        buttons.setPadding(0, dp(28), 0, 0);
        buttons.addView(row(allowButton, overlayButton));
        buttons.addView(row(codeButton, forgetButton));
        buttons.addView(row(smoothButton, linksButton));
        panel.addView(buttons);
        root.addView(panel, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
    }

    private void buildNowPlaying() {
        nowPlaying = new LinearLayout(this);
        nowPlaying.setOrientation(LinearLayout.HORIZONTAL);
        nowPlaying.setGravity(Gravity.CENTER_VERTICAL);

        coverView = new ImageView(this);
        coverView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        coverView.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, android.graphics.Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(12));
            }
        });
        coverView.setClipToOutline(true);
        coverView.setElevation(dp(8));
        nowPlaying.addView(coverView, new LinearLayout.LayoutParams(dp(260), dp(260)));

        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(dp(40), 0, 0, 0);
        titleView = left(text(30, Color.WHITE));
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setMaxLines(2);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        artistView = left(text(21, 0xE6FFFFFF));
        artistView.setSingleLine(true);
        artistView.setEllipsize(TextUtils.TruncateAt.END);
        albumView = left(text(17, 0x99FFFFFF));
        albumView.setSingleLine(true);
        albumView.setEllipsize(TextUtils.TruncateAt.END);
        info.addView(titleView);
        info.addView(artistView);
        info.addView(albumView);

        trackBar = bar();
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(4));
        barLp.topMargin = dp(28);
        info.addView(trackBar, barLp);
        FrameLayout times = new FrameLayout(this);
        elapsedView = text(14, 0x99FFFFFF);
        remainingView = text(14, 0x99FFFFFF);
        times.addView(elapsedView, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.START));
        times.addView(remainingView, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.END));
        info.addView(times);
        hintView = left(text(14, 0x80FFFFFF));
        hintView.setText(R.string.music_hint);
        hintView.setPadding(0, dp(24), 0, 0);
        info.addView(hintView);
        nowPlaying.addView(info, new LinearLayout.LayoutParams(dp(440), LinearLayout.LayoutParams.WRAP_CONTENT));

        root.addView(nowPlaying, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        nowPlaying.setVisibility(View.GONE);
    }

    private void buildLinkBar() {
        linkBar = new LinearLayout(this);
        linkBar.setOrientation(LinearLayout.VERTICAL);
        linkBar.setPadding(dp(48), dp(48), dp(48), dp(28));
        GradientDrawable shade = new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                new int[] {0xCC000000, 0x00000000});
        linkBar.setBackground(shade);
        linkProgress = bar();
        linkBar.addView(linkProgress, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(4)));
        linkTime = left(text(16, Color.WHITE));
        linkTime.setPadding(0, dp(10), 0, 0);
        linkBar.addView(linkTime);
        root.addView(linkBar, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        linkBar.setVisibility(View.GONE);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        refresh();
    }

    @Override
    protected void onStart() {
        super.onStart();
        leaving = false;
        engine.setUi(this);
        refresh();   // also after returning from the "display over other apps" setting
        handler.post(tick);
    }

    @Override
    protected void onStop() {
        handler.removeCallbacks(tick);
        engine.setUi(null);
        // Home pressed (or another app opened): end mirroring or a video, as Back does. Music plays on, as on an
        // Apple TV; Back on the now-playing screen stops it.
        if (!leaving && !isChangingConfigurations() && engine.isSessionActive()
                && engine.mode() != MirrorEngine.Mode.MUSIC) {
            engine.disconnect();
        }
        super.onStop();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            leaving = true;
            if (engine.isSessionActive()) engine.disconnect();
            finish();
            return true;
        }
        MirrorEngine.Mode mode = engine.mode();
        if (mode == MirrorEngine.Mode.MUSIC) {
            String command = musicCommand(keyCode);
            if (command != null) {
                if (engine.remoteReady()) engine.musicCommand(command);
                else Toast.makeText(this, R.string.toast_no_remote, Toast.LENGTH_SHORT).show();
                return true;
            }
        } else if (mode == MirrorEngine.Mode.VIDEO && engine.link() != null) {
            VideoLinkPlayer link = engine.link();
            boolean handled = true;
            switch (keyCode) {
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER:
                case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                case KeyEvent.KEYCODE_MEDIA_PLAY:
                case KeyEvent.KEYCODE_MEDIA_PAUSE:
                    link.togglePause();
                    break;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                    link.seekBy(SEEK_STEP_S);
                    break;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                case KeyEvent.KEYCODE_MEDIA_REWIND:
                    link.seekBy(-SEEK_STEP_S);
                    break;
                case KeyEvent.KEYCODE_DPAD_UP:
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    break;   // just show where the video is
                default:
                    handled = false;
            }
            if (handled) {
                linkBarUntil = System.currentTimeMillis() + OVERLAY_MS;
                updateLinkBar();
                return true;
            }
        }
        return super.onKeyDown(keyCode, event);
    }

    private static String musicCommand(int keyCode) {
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_MEDIA_PLAY:
            case KeyEvent.KEYCODE_MEDIA_PAUSE:
                return DacpClient.PLAY_PAUSE;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_MEDIA_NEXT:
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
                return DacpClient.NEXT;
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
            case KeyEvent.KEYCODE_MEDIA_REWIND:
                return DacpClient.PREVIOUS;
            default:
                return null;
        }
    }

    // ---- MirrorEngine.Ui -------------------------------------------------------------------------------------

    @Override
    public void onVideoSize(int width, int height) {
        videoW = width;
        videoH = height;
        panel.setVisibility(View.GONE);
        credit.setVisibility(View.GONE);
        nowPlaying.setVisibility(View.GONE);
        root.setBackgroundColor(Color.BLACK);
        fitVideo();
    }

    @Override
    public void onSessionEnded() {
        leaving = true;
        finish();
    }

    @Override
    public void onCodeChanged() {
        refresh();
    }

    @Override
    public void onModeChanged() {
        refresh();
    }

    // ---- surface -------------------------------------------------------------------------------------------

    @Override
    public void surfaceCreated(SurfaceHolder holder) {
        engine.attachSurface(holder.getSurface());
    }

    @Override
    public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
    }

    @Override
    public void surfaceDestroyed(SurfaceHolder holder) {
        engine.detachSurface();
    }

    // ---- what to show --------------------------------------------------------------------------------------

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            MirrorEngine.Mode mode = engine.mode();
            if (mode == MirrorEngine.Mode.MUSIC) updateProgress();
            else if (mode == MirrorEngine.Mode.VIDEO) updateLinkBar();
            handler.postDelayed(this, TICK_MS);
        }
    };

    private void refresh() {
        MirrorEngine.Mode mode = engine.mode();
        boolean music = mode == MirrorEngine.Mode.MUSIC && engine.pendingCode() == null;
        // The video surface would hide the now-playing backdrop; it comes back (and with it the decoder) when
        // music turns into mirroring or a video.
        surfaceView.setVisibility(music ? View.GONE : View.VISIBLE);
        if (music) {
            showMusic();
        } else if (mode == MirrorEngine.Mode.VIDEO && videoW == 0 && engine.pendingCode() == null) {
            nowPlaying.setVisibility(View.GONE);
            showPanelText(getString(R.string.status_loading_video));
        } else {
            nowPlaying.setVisibility(View.GONE);
            if (mode != MirrorEngine.Mode.VIDEO) linkBar.setVisibility(View.GONE);
            showStatus();
        }
    }

    private void showMusic() {
        panel.setVisibility(View.GONE);
        credit.setVisibility(View.GONE);
        linkBar.setVisibility(View.GONE);
        nowPlaying.setVisibility(View.VISIBLE);
        Dmap.Track t = engine.track();
        String who = engine.clientName();
        boolean named = t != null && !t.title.isEmpty();
        titleView.setText(named ? t.title
                : who.isEmpty() ? getString(R.string.music_untitled) : getString(R.string.music_from, who));
        artistView.setText(t != null ? t.artist : "");
        albumView.setText(t != null ? t.album : "");
        artistView.setVisibility(t != null && !t.artist.isEmpty() ? View.VISIBLE : View.GONE);
        albumView.setVisibility(t != null && !t.album.isEmpty() ? View.VISIBLE : View.GONE);

        Bitmap c = engine.cover();
        if (c != shownCover) {
            shownCover = c;
            if (c != null) {
                coverView.setImageBitmap(c);
                root.setBackground(backdrop(c));
            } else {
                coverView.setImageDrawable(placeholderCover());
                root.setBackgroundColor(0xFF101014);
            }
        } else if (c == null && coverView.getDrawable() == null) {
            coverView.setImageDrawable(placeholderCover());
            root.setBackgroundColor(0xFF101014);
        }
        updateProgress();
    }

    private void updateProgress() {
        long[] p = engine.trackProgress();
        boolean show = p != null && p[1] > 0;
        trackBar.setVisibility(show ? View.VISIBLE : View.INVISIBLE);
        elapsedView.setText(show ? NowPlaying.clock(p[0]) : "");
        remainingView.setText(show ? "-" + NowPlaying.clock(p[1] - p[0]) : "");
        if (show) {
            trackBar.setMax(1000);
            trackBar.setProgress((int) (1000 * p[0] / p[1]));
        }
        hintView.setVisibility(engine.remoteReady() ? View.VISIBLE : View.INVISIBLE);
    }

    private void updateLinkBar() {
        VideoLinkPlayer link = engine.link();
        boolean show = link != null && videoW > 0
                && (link.isPaused() || System.currentTimeMillis() < linkBarUntil);
        linkBar.setVisibility(show ? View.VISIBLE : View.GONE);
        if (!show) return;
        float d = link.durationSeconds(), p = link.position();
        linkProgress.setMax(1000);
        linkProgress.setProgress(d > 0 ? (int) (1000 * p / d) : 0);
        String time = NowPlaying.clock((long) (p * 1000)) + " / " + NowPlaying.clock((long) (d * 1000));
        linkTime.setText(link.isPaused() ? getString(R.string.link_paused, time) : time);
    }

    /** Keeps the picture's shape: as large as the screen allows, black bars on the sides or top and bottom. */
    private void fitVideo() {
        int rw = root.getWidth(), rh = root.getHeight();
        if (videoW <= 0 || videoH <= 0 || rw <= 0 || rh <= 0) return;
        int w = rw, h = (int) ((long) rw * videoH / videoW);
        if (h > rh) {
            h = rh;
            w = (int) ((long) rh * videoW / videoH);
        }
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) surfaceView.getLayoutParams();
        if (lp.width != w || lp.height != h) {
            lp.width = w;
            lp.height = h;
            lp.gravity = Gravity.CENTER;
            surfaceView.setLayoutParams(lp);
        }
    }

    /** A message with no buttons (loading a video). */
    private void showPanelText(String text) {
        status.setText(text);
        codeView.setVisibility(View.GONE);
        buttons.setVisibility(View.GONE);
        panel.setVisibility(View.VISIBLE);
        credit.setVisibility(View.GONE);
    }

    private void showStatus() {
        if (videoW > 0) return;
        root.setBackgroundColor(Color.BLACK);
        shownCover = null;
        String code = engine.pendingCode();
        int result = MirrorService.lastStartResult();
        boolean settings = false;
        int pausedMinutes = code == null ? engine.pairingPauseMinutes() : 0;
        if (code != null) {
            status.setText(R.string.status_code);
            codeView.setText(code);
        } else if (pausedMinutes > 0) {
            status.setText(getResources().getQuantityString(R.plurals.status_paused, pausedMinutes, pausedMinutes));
        } else if (engine.isSessionActive()) {
            String who = engine.clientName();
            status.setText(getString(R.string.status_connecting, who.isEmpty() ? "" : " " + who));
        } else if (result < 0 && result != Integer.MIN_VALUE) {
            status.setText(getString(R.string.status_failed, result));
        } else {
            String text = getString(R.string.status_ready, MirrorService.receiverName(this)) + "\n\n";
            if (MirrorEngine.canOpenByItself(this)) {
                text += getString(R.string.status_background);
            } else {
                text += getString(overlaySettingMissing ? R.string.status_open_first_no_setting
                        : R.string.status_open_first);
            }
            status.setText(text);
            settings = true;
        }
        codeView.setVisibility(code != null ? View.VISIBLE : View.GONE);
        buttons.setVisibility(settings || pausedMinutes > 0 ? View.VISIBLE : View.GONE);
        allowButton.setVisibility(pausedMinutes > 0 ? View.VISIBLE : View.GONE);
        if (pausedMinutes > 0) {
            allowButton.setText(R.string.button_allow_pairing);
            for (View b : new View[] {codeButton, forgetButton, smoothButton, linksButton, overlayButton}) {
                b.setVisibility(View.GONE);
            }
            if (!allowButton.hasFocus()) allowButton.requestFocus();
        }
        if (settings) {
            boolean requires = MirrorService.requiresCode(this);
            codeButton.setVisibility(View.VISIBLE);
            codeButton.setText(requires ? R.string.button_code_on : R.string.button_code_off);
            forgetButton.setText(R.string.button_forget);
            forgetButton.setVisibility(requires ? View.VISIBLE : View.GONE);
            smoothButton.setVisibility(View.VISIBLE);
            smoothButton.setText(MirrorService.smoothMotion(this) ? R.string.button_smooth_on
                    : R.string.button_smooth_off);
            linksButton.setVisibility(View.VISIBLE);
            linksButton.setText(MirrorService.videoLinks(this) ? R.string.button_links_on : R.string.button_links_off);
            overlayButton.setText(R.string.button_open_by_itself);
            overlayButton.setVisibility(!MirrorEngine.canOpenByItself(this) && !overlaySettingMissing
                    ? View.VISIBLE : View.GONE);
            if (!buttons.hasFocus()) {
                // On newer TVs the most useful button first: without it the player can't open by itself.
                (overlayButton.getVisibility() == View.VISIBLE ? overlayButton : codeButton).requestFocus();
            }
        }
        panel.setVisibility(View.VISIBLE);
        credit.setVisibility(View.VISIBLE);
    }

    /** Android 10+ lets an app open its screen from the background only if it may display over other apps. */
    private void openOverlaySetting() {
        Intent exact = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()));
        try {
            startActivity(exact);
            return;
        } catch (ActivityNotFoundException ignored) {
            // some TVs only have the list of apps, or no such screen at all
        }
        try {
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));
        } catch (ActivityNotFoundException e) {
            overlaySettingMissing = true;
            showStatus();
        }
    }

    // ---- small view helpers --------------------------------------------------------------------------------

    /** The cover art, blurred and darkened: the now-playing screen's backdrop. Blurring a 24x24 copy is cheap. */
    private Drawable backdrop(Bitmap cover) {
        int n = 24;
        Bitmap small = Bitmap.createScaledBitmap(cover, n, n, true).copy(Bitmap.Config.ARGB_8888, true);
        int[] px = new int[n * n];
        small.getPixels(px, 0, n, 0, 0, n, n);
        for (int pass = 0; pass < 3; pass++) px = boxBlur(px, n);
        small.setPixels(px, 0, n, 0, 0, n, n);
        BitmapDrawable blur = new BitmapDrawable(getResources(), small);
        blur.setFilterBitmap(true);
        return new LayerDrawable(new Drawable[] {blur, new ColorDrawable(0xB3000000)});
    }

    /** One pass of a 5x5 box blur over an n by n image, edges repeated. */
    private static int[] boxBlur(int[] in, int n) {
        int[] out = new int[in.length];
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                int r = 0, g = 0, b = 0;
                for (int dy = -2; dy <= 2; dy++) {
                    int row = Math.max(0, Math.min(n - 1, y + dy)) * n;
                    for (int dx = -2; dx <= 2; dx++) {
                        int c = in[row + Math.max(0, Math.min(n - 1, x + dx))];
                        r += (c >> 16) & 0xff;
                        g += (c >> 8) & 0xff;
                        b += c & 0xff;
                    }
                }
                out[y * n + x] = 0xff000000 | (r / 25) << 16 | (g / 25) << 8 | (b / 25);
            }
        }
        return out;
    }

    private Drawable placeholderCover() {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[] {0xFF2A2A33, 0xFF16161C});
        Drawable note = getDrawable(R.drawable.ic_music);
        return new LayerDrawable(new Drawable[] {d, note}) {{
            setLayerInset(1, dp(80), dp(80), dp(80), dp(80));
        }};
    }

    private TextView text(float sp, int color) {
        TextView t = new TextView(this);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setLineSpacing(0, 1.3f);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private static TextView left(TextView t) {
        t.setGravity(Gravity.START);
        return t;
    }

    private ProgressBar bar() {
        ProgressBar b = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        b.setIndeterminate(false);
        GradientDrawable track = new GradientDrawable();
        track.setColor(0x40FFFFFF);
        track.setCornerRadius(dp(2));
        GradientDrawable fill = new GradientDrawable();
        fill.setColor(Color.WHITE);
        fill.setCornerRadius(dp(2));
        LayerDrawable layers = new LayerDrawable(new Drawable[] {track,
                new android.graphics.drawable.ClipDrawable(fill, Gravity.START,
                        android.graphics.drawable.ClipDrawable.HORIZONTAL)});
        layers.setId(0, android.R.id.background);
        layers.setId(1, android.R.id.progress);
        b.setProgressDrawable(layers);
        return b;
    }

    private LinearLayout row(View... children) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER);
        for (View c : children) r.addView(c);
        return r;
    }

    /** A remote-friendly button: clearly highlighted when the D-pad focus is on it. */
    private TextView button(View.OnClickListener onClick) {
        TextView b = text(18, Color.WHITE);
        b.setPadding(dp(24), dp(10), dp(24), dp(10));
        b.setFocusable(true);
        b.setClickable(true);
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[] {android.R.attr.state_focused}, pill(0xFFFFFFFF));
        bg.addState(new int[] {}, pill(0x33FFFFFF));
        b.setBackground(bg);
        b.setOnFocusChangeListener((v, focused) -> b.setTextColor(focused ? Color.BLACK : Color.WHITE));
        b.setOnClickListener(v -> {
            onClick.onClick(v);
            showStatus();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(10), dp(6), dp(10), dp(6));
        b.setLayoutParams(lp);
        return b;
    }

    private GradientDrawable pill(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(24));
        return d;
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
    }
}
