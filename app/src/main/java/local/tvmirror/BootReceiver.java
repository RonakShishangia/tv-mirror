package local.tvmirror;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/** Starts the receiver when the TV starts, and again after the app is updated. */
public final class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        Log.i("TVMirror", "starting the receiver after " + intent.getAction());
        MirrorService.start(context);
    }
}
