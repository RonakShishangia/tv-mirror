package local.tvmirror;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * The player screen. Opened by MirrorEngine when a sender starts mirroring (full-screen picture) or a new device
 * must type a code, or from Home by the user (how to connect, and the settings). Back or Home ends the mirroring.
 */
public final class MirrorActivity extends Activity implements SurfaceHolder.Callback, MirrorEngine.Ui {
    static final String EXTRA_SESSION = "session";

    private MirrorEngine engine;
    private FrameLayout root;
    private SurfaceView surfaceView;
    private LinearLayout panel;
    private TextView status;
    private TextView codeView;
    private LinearLayout buttons;
    private TextView codeButton, forgetButton, overlayButton, allowButton;
    private TextView credit;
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

        panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        status = text(22, Color.WHITE);
        panel.addView(status);
        codeView = text(96, Color.WHITE);
        codeView.setLetterSpacing(0.3f);
        codeView.setPadding(0, dp(16), 0, 0);
        panel.addView(codeView);
        buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.CENTER);
        buttons.setPadding(0, dp(40), 0, 0);
        codeButton = button(v -> MirrorService.setRequiresCode(this, !MirrorService.requiresCode(this)));
        forgetButton = button(v -> {
            MirrorService.forgetAllowedDevices(this);
            Toast.makeText(this, R.string.devices_forgotten, Toast.LENGTH_LONG).show();
        });
        overlayButton = button(v -> openOverlaySetting());
        // Only someone holding the remote can press this, which is the point (see MirrorEngine.onPairingPaused).
        allowButton = button(v -> engine.allowPairing());
        buttons.addView(allowButton);
        buttons.addView(codeButton);
        buttons.addView(forgetButton);
        buttons.addView(overlayButton);
        panel.addView(buttons);
        root.addView(panel, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));

        credit = text(14, 0x99FFFFFF);
        credit.setText(getString(R.string.credit, versionName()));
        FrameLayout.LayoutParams creditLp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        creditLp.bottomMargin = dp(32);
        root.addView(credit, creditLp);

        root.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> fitVideo());
        setContentView(root);
        root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        showStatus();
    }

    @Override
    protected void onStart() {
        super.onStart();
        leaving = false;
        engine.setUi(this);
        showStatus();   // also after returning from the "display over other apps" setting
    }

    @Override
    protected void onStop() {
        engine.setUi(null);
        // Home pressed (or another app opened) while mirroring: end it, as Back does.
        if (!leaving && !isChangingConfigurations() && engine.isSessionActive()) {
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
        return super.onKeyDown(keyCode, event);
    }

    // ---- MirrorEngine.Ui -------------------------------------------------------------------------------------

    @Override
    public void onVideoSize(int width, int height) {
        videoW = width;
        videoH = height;
        panel.setVisibility(View.GONE);
        credit.setVisibility(View.GONE);
        fitVideo();
    }

    @Override
    public void onSessionEnded() {
        leaving = true;
        finish();
    }

    @Override
    public void onCodeChanged() {
        showStatus();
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

    // ---- layout --------------------------------------------------------------------------------------------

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

    private void showStatus() {
        if (videoW > 0) return;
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
            codeButton.setVisibility(View.GONE);
            forgetButton.setVisibility(View.GONE);
            overlayButton.setVisibility(View.GONE);
            if (!allowButton.hasFocus()) allowButton.requestFocus();
        }
        if (settings) {
            boolean requires = MirrorService.requiresCode(this);
            codeButton.setVisibility(View.VISIBLE);
            codeButton.setText(requires ? R.string.button_code_on : R.string.button_code_off);
            forgetButton.setText(R.string.button_forget);
            forgetButton.setVisibility(requires ? View.VISIBLE : View.GONE);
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

    private TextView text(float sp, int color) {
        TextView t = new TextView(this);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setLineSpacing(0, 1.3f);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    /** A remote-friendly button: clearly highlighted when the D-pad focus is on it. */
    private TextView button(View.OnClickListener onClick) {
        TextView b = text(18, Color.WHITE);
        b.setPadding(dp(24), dp(12), dp(24), dp(12));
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
        lp.setMargins(dp(12), 0, dp(12), 0);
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
