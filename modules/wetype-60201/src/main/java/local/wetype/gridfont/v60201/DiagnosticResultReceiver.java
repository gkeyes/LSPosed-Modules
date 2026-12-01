package local.wetype.gridfont.v60201;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Non-exported, explicit PendingIntent destination in the module app's own process. */
public final class DiagnosticResultReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        DiagnosticRun.receive(context, intent);
    }
}
