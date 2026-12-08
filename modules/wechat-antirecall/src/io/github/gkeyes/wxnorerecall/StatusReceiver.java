package io.github.gkeyes.wxnorerecall;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.util.Log;

/**
 * Alternate status channel. WeChat cannot resolve our ContentProvider (package visibility on a
 * targetSdk-34 app), but an explicit broadcast to our package is delivered — so the hooked
 * process reports through this receiver and the ContentProvider stays as the fallback.
 */
public final class StatusReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        String action = intent.getAction();
        if (!Const.ACTION_STATUS.equals(action)) return;
        String method = intent.getStringExtra("method");
        String json = intent.getStringExtra("json");
        if (json == null) return;
        SharedPreferences p = StatusProvider.prefs(context);
        try {
            if ("event".equals(method)) {
                StatusProvider.append(p, json);
            } else {
                p.edit().putString(StatusProvider.K_STATUS, json).apply();
            }
            Log.i(Const.TAG, "status received via broadcast: " + method);
        } catch (Throwable t) {
            Log.w(Const.TAG, "status broadcast failed", t);
        }
    }
}
