package io.github.gkeyes.wxnorerecall;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Receives status + intercepted-recall events from the hooked WeChat process.
 * Exported on purpose: WeChat runs under another uid, and the framework calls it via
 * {@code ContentResolver#call}.
 */
public final class StatusProvider extends ContentProvider {

    static final String PREFS = "status";
    static final String K_STATUS = "status";
    static final String K_EVENTS = "events";
    static final int MAX_EVENTS = 200;

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        Context ctx = getContext();
        if (ctx == null) return null;
        SharedPreferences p = prefs(ctx);
        Bundle out = new Bundle();
        try {
            if ("report".equals(method)) {
                String json = extras == null ? null : extras.getString("json");
                if (json != null) p.edit().putString(K_STATUS, json).apply();
            } else if ("event".equals(method)) {
                String json = extras == null ? null : extras.getString("json");
                if (json != null) append(p, json);
            } else if ("clear_events".equals(method)) {
                p.edit().putString(K_EVENTS, "[]").apply();
            } else if ("config".equals(method)) {
                SharedPreferences cfg = ctx.getSharedPreferences(Const.PREFS, Context.MODE_PRIVATE);
                for (String k : Const.BOOL_KEYS) {
                    out.putBoolean(k, cfg.getBoolean(k, true));
                }
            }
        } catch (Throwable ignored) {
        }
        out.putBoolean("ok", true);
        return out;
    }

    static synchronized void append(SharedPreferences p, String json) {
        try {
            JSONArray arr;
            try {
                arr = new JSONArray(p.getString(K_EVENTS, "[]"));
            } catch (Throwable t) {
                arr = new JSONArray();
            }
            JSONObject o = new JSONObject(json);
            arr.put(o);
            while (arr.length() > MAX_EVENTS) {
                arr.remove(0);
            }
            p.edit().putString(K_EVENTS, arr.toString()).apply();
        } catch (Throwable ignored) {
        }
    }

    static JSONObject status(Context c) {
        try {
            return new JSONObject(prefs(c).getString(K_STATUS, "{}"));
        } catch (Throwable t) {
            return new JSONObject();
        }
    }

    static JSONArray events(Context c) {
        try {
            return new JSONArray(prefs(c).getString(K_EVENTS, "[]"));
        } catch (Throwable t) {
            return new JSONArray();
        }
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
