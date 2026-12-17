package local.tvmirror;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Debug builds only. `am broadcast -a local.tvmirror.debug.SHOW_CODE -n <app id>/local.tvmirror.DebugReceiver`
 * acts as if a new device asked to pair: the app tries to open its screen from the background, as it does when a
 * phone connects. Used to test newer Android versions on the emulator. `--es code 4827` picks the code shown.
 */
public final class DebugReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        String code = intent.getStringExtra("code");
        MirrorEngine.get(context).onCode(code != null && code.matches("\\d{4}") ? code : "1234");
    }
}
