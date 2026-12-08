package io.github.gkeyes.wxnorerecall;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Pushes status/events to the module app and shows the optional toast. */
final class Reporter {

    static volatile Context CONTEXT;

    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "wxnorerecall-io");
        t.setDaemon(true);
        return t;
    });

    private static final Map<String, Long> SEEN = new LinkedHashMap<String, Long>(32, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Long> e) {
            return size() > 128;
        }
    };

    private Reporter() {
    }

    static void setContext(Context c) {
        if (c != null) CONTEXT = c.getApplicationContext() != null ? c.getApplicationContext() : c;
    }

    /** true the first time this key is seen (dedupes sysmsg + doRevokeMsg for one recall). */
    static boolean firstSighting(String key) {
        synchronized (SEEN) {
            if (SEEN.containsKey(key)) return false;
            SEEN.put(key, System.currentTimeMillis());
            return true;
        }
    }

    static void status(JSONObject json) {
        push("report", json);
    }

    static void event(String kind, String talker, long svrId, String tip) {
        try {
            JSONObject o = new JSONObject();
            o.put("ts", System.currentTimeMillis());
            o.put("kind", kind);
            o.put("talker", talker == null ? "" : talker);
            o.put("svrId", svrId);
            o.put("tip", tip == null ? "" : tip);
            push("event", o);
        } catch (Throwable t) {
            Log.w(Const.TAG, "event build failed", t);
        }
    }

    static void push(String method, JSONObject json) {
        final String payload = json == null ? "{}" : json.toString();
        final Context ctx = CONTEXT;
        Log.i(Const.TAG, method + " " + payload);
        if (ctx == null) return;
        IO.execute(() -> {
            try {
                Intent i = new Intent(Const.ACTION_STATUS);
                i.setPackage(Const.MODULE_PKG);
                i.putExtra("method", method);
                i.putExtra("json", payload);
                ctx.sendBroadcast(i);
            } catch (Throwable t) {
                Log.w(Const.TAG, "broadcast report failed", t);
            }
            try {
                Bundle b = new Bundle();
                b.putString("json", payload);
                ctx.getContentResolver().call(
                        Uri.parse("content://" + Const.AUTHORITY), method, null, b);
            } catch (Throwable t) {
                Log.w(Const.TAG, "provider report failed: " + t);
            }
        });
    }

    static void toast(String text) {
        final Context ctx = CONTEXT;
        if (ctx == null) return;
        new Handler(Looper.getMainLooper()).post(() -> {
            try {
                Toast.makeText(ctx, text, Toast.LENGTH_SHORT).show();
            } catch (Throwable ignored) {
            }
        });
    }
}
