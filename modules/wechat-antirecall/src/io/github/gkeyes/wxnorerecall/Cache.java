package io.github.gkeyes.wxnorerecall;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Per-WeChat-build cache of the resolved hook targets, stored inside WeChat's own cache dir so
 * the hot path never has to re-dex the 180 MB APK. Invalidated by (schema, versionCode, APK
 * size, APK mtime) — a silent hot-fix that swaps dex content changes the mtime, so it rescans.
 */
final class Cache {

    static final class Entry {
        final DexScanner.Hit peer;
        final DexScanner.Hit self;
        final DexScanner.Hit xml;
        final DexScanner.Hit guard;
        final DexScanner.Hit bizchat;
        final DexScanner.Hit storage;

        Entry(DexScanner.Hit peer, DexScanner.Hit self, DexScanner.Hit xml,
              DexScanner.Hit guard, DexScanner.Hit bizchat, DexScanner.Hit storage) {
            this.peer = peer;
            this.self = self;
            this.xml = xml;
            this.guard = guard;
            this.bizchat = bizchat;
            this.storage = storage;
        }

        boolean empty() {
            return peer == null && self == null && xml == null && guard == null;
        }
    }

    private Cache() {
    }

    static Entry read(File f, String identity) {
        try {
            String s = readText(f);
            if (s == null || s.isEmpty()) return null;
            JSONObject o = new JSONObject(s);
            if (o.optInt("schema", -1) != Const.CACHE_SCHEMA) return null;
            if (!identity.equals(o.optString("identity", ""))) return null;
            Entry e = new Entry(hit(o.optJSONObject("peer")), hit(o.optJSONObject("self")),
                    hit(o.optJSONObject("xml")), hit(o.optJSONObject("guard")),
                    hit(o.optJSONObject("bizchat")), hit(o.optJSONObject("storage")));
            return e.empty() ? null : e;
        } catch (Throwable t) {
            return null;
        }
    }

    static void save(File f, String identity, Entry e) {
        try {
            JSONObject o = new JSONObject();
            o.put("schema", Const.CACHE_SCHEMA);
            o.put("identity", identity);
            o.put("peer", json(e.peer));
            o.put("self", json(e.self));
            o.put("xml", json(e.xml));
            o.put("guard", json(e.guard));
            o.put("bizchat", json(e.bizchat));
            o.put("storage", json(e.storage));
            writeText(f, o.toString());
        } catch (Throwable ignored) {
        }
    }

    private static JSONObject json(DexScanner.Hit h) throws Exception {
        if (h == null) return null;
        JSONObject o = new JSONObject();
        o.put("o", h.owner);
        o.put("n", h.name);
        o.put("r", h.ret);
        JSONArray p = new JSONArray();
        for (String s : h.params) p.put(s);
        o.put("p", p);
        return o;
    }

    private static DexScanner.Hit hit(JSONObject o) {
        if (o == null) return null;
        try {
            JSONArray p = o.getJSONArray("p");
            String[] params = new String[p.length()];
            for (int i = 0; i < params.length; i++) params[i] = p.getString(i);
            return new DexScanner.Hit("cache", o.getString("o"), o.getString("n"),
                    o.getString("r"), params, 0, -1);
        } catch (Throwable t) {
            return null;
        }
    }

    static String readText(File f) {
        try (FileInputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return null;
        }
    }

    static void writeText(File f, String text) {
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(text.getBytes(StandardCharsets.UTF_8));
            out.flush();
        } catch (Throwable ignored) {
        }
    }
}
