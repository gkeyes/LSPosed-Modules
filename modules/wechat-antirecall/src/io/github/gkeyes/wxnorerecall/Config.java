package io.github.gkeyes.wxnorerecall;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;

import io.github.libxposed.api.XposedModule;

/** Module settings, read from the framework's remote preferences (module app owns them). */
final class Config {

    private static final long RELOAD_MS = 2000L;

    volatile boolean blockPeer = true;
    volatile boolean blockSelf = true;
    volatile boolean toast = true;
    volatile boolean rewriteTip = true;
    volatile boolean dbNet = true;
    volatile boolean logEvents = true;

    private volatile long loadedAt;

    void reload(Context ctx, XposedModule api) {
        long now = System.currentTimeMillis();
        if (now - loadedAt < RELOAD_MS) return;
        loadedAt = now;
        try {
            SharedPreferences p = api.getRemotePreferences(Const.PREFS);
            if (p != null) {
                apply(p.getBoolean(Const.K_BLOCK_PEER, true),
                        p.getBoolean(Const.K_BLOCK_SELF, true),
                        p.getBoolean(Const.K_TOAST, true),
                        p.getBoolean(Const.K_REWRITE_TIP, true),
                        p.getBoolean(Const.K_DB_NET, true),
                        p.getBoolean(Const.K_LOG_EVENTS, true));
                return;
            }
        } catch (Throwable ignored) {
            // fall through to provider
        }
        if (ctx == null) return;
        try {
            Bundle b = ctx.getContentResolver().call(
                    Uri.parse("content://" + Const.AUTHORITY), "config", null, null);
            if (b != null) {
                apply(b.getBoolean(Const.K_BLOCK_PEER, true),
                        b.getBoolean(Const.K_BLOCK_SELF, true),
                        b.getBoolean(Const.K_TOAST, true),
                        b.getBoolean(Const.K_REWRITE_TIP, true),
                        b.getBoolean(Const.K_DB_NET, true),
                        b.getBoolean(Const.K_LOG_EVENTS, true));
            }
        } catch (Throwable ignored) {
            // keep previous values
        }
    }

    private void apply(boolean peer, boolean self, boolean toast, boolean rewrite, boolean db, boolean log) {
        blockPeer = peer;
        blockSelf = self;
        this.toast = toast;
        rewriteTip = rewrite;
        dbNet = db;
        logEvents = log;
    }
}
