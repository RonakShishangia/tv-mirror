package local.tvmirror;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Debug builds only: test triggers for the emulator, where no iPhone can reach the app. Each acts as the native
 * AirPlay server would. `am broadcast -a <action> -n <app id>/local.tvmirror.DebugReceiver [extras]`, where action is
 * <ul>
 * <li>local.tvmirror.debug.SHOW_CODE [--es code 4827]: a new device asks to pair;</li>
 * <li>local.tvmirror.debug.MUSIC [--es title T --es artist A --es album B]: music starts, with details, a cover and
 *     progress (1:05 of 3:30);</li>
 * <li>local.tvmirror.debug.LINK --es url URL: a video link (an HLS playlist) starts;</li>
 * <li>local.tvmirror.debug.END: the music or the video link ends.</li>
 * </ul>
 */
public final class DebugReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        MirrorEngine engine = MirrorEngine.get(context);
        String action = intent.getAction() == null ? "" : intent.getAction();
        switch (action) {
            case "local.tvmirror.debug.MUSIC":
                engine.onClient("Test iPhone");
                engine.onAudioFormat(AudioPlayer.CT_PCM_FROM_ALAC, false);
                engine.onMetadata(dmap(extra(intent, "title", "Midnight Ferry"), extra(intent, "artist", "Harbour Lights"),
                        extra(intent, "album", "Tide Tables")));
                engine.onCoverArt(cover());
                engine.onProgress(0, 65L * 44100, 210L * 44100);
                break;
            case "local.tvmirror.debug.LINK":
                engine.onClient("Test iPhone");
                engine.onVideoPlay(intent.getStringExtra("url"), 0f);
                break;
            case "local.tvmirror.debug.END":
                if (engine.mode() == MirrorEngine.Mode.MUSIC) engine.onAudioEnded();
                else engine.onVideoReset(0);
                break;
            default:
                String code = intent.getStringExtra("code");
                engine.onCode(code != null && code.matches("\\d{4}") ? code : "1234");
        }
    }

    private static String extra(Intent intent, String key, String fallback) {
        String v = intent.getStringExtra(key);
        return v != null ? v : fallback;
    }

    private static byte[] dmap(String title, String artist, String album) {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        item(body, "minm", title);
        item(body, "asar", artist);
        item(body, "asal", album);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        item(out, "mlit", body.toByteArray());
        return out.toByteArray();
    }

    private static void item(ByteArrayOutputStream out, String tag, String value) {
        item(out, tag, value.getBytes(StandardCharsets.UTF_8));
    }

    private static void item(ByteArrayOutputStream out, String tag, byte[] value) {
        out.write(tag.getBytes(StandardCharsets.US_ASCII), 0, 4);
        int n = value.length;
        out.write(n >>> 24);
        out.write(n >>> 16);
        out.write(n >>> 8);
        out.write(n);
        out.write(value, 0, n);
    }

    /** A made-up album cover: a dusk gradient with a sun. */
    private static byte[] cover() {
        Bitmap b = Bitmap.createBitmap(600, 600, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new LinearGradient(0, 0, 0, 600, 0xFF1D2B64, 0xFFF8A170, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, 600, 600, p);
        p.setShader(null);
        p.setColor(0xFFFFE3B3);
        c.drawCircle(300, 400, 110, p);
        p.setColor(0xFF14203F);
        c.drawRect(0, 430, 600, 600, p);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.JPEG, 90, out);
        return out.toByteArray();
    }
}
