package io.github.gkeyes.wxnorerecall;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Locates hook targets inside WeChat's own dex files by string literal, then validates the
 * method shape. This replaces DexKit (which needs a native .so) with ~200 lines of DEX parsing,
 * so the module stays a single small APK and keeps working when WeChat renames its classes.
 */
final class DexScanner {

    static final class Hit {
        final String dex;
        final String owner;
        final String name;
        final String ret;
        final String[] params;
        final int access;
        final int methodIdx;
        final List<String> matched = new ArrayList<>();
        final List<String> strings = new ArrayList<>();

        Hit(String dex, String owner, String name, String ret, String[] params, int access, int methodIdx) {
            this.dex = dex;
            this.owner = owner;
            this.name = name;
            this.ret = ret;
            this.params = params;
            this.access = access;
            this.methodIdx = methodIdx;
        }

        String descriptor() {
            StringBuilder sb = new StringBuilder(owner).append("->").append(name).append('(');
            for (String p : params) sb.append(p);
            return sb.append(')').append(ret).toString();
        }
    }

    interface Progress {
        void onFile(String name, int hits);
    }

    private DexScanner() {
    }

    /** dex entries of an APK, in loading order. */
    static List<String> dexEntries(File apk) throws IOException {
        List<String> names = new ArrayList<>();
        try (ZipFile zf = new ZipFile(apk)) {
            Enumeration<? extends ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                String n = e.getName();
                if (n.endsWith(".dex") && n.indexOf('/') < 0) names.add(n);
            }
        }
        names.sort((a, b) -> a.length() != b.length() ? a.length() - b.length() : a.compareTo(b));
        return names;
    }

    static List<Hit> scan(File[] sources, String[] exactAnchors, String[] subAnchors, Progress progress)
            throws IOException {
        List<Hit> hits = new ArrayList<>();
        for (File source : sources) {
            if (source == null || !source.exists()) continue;
            if (source.isDirectory()) continue;
            String lower = source.getName().toLowerCase();
            if (lower.endsWith(".apk") || lower.endsWith(".zip")) {
                List<String> entries = dexEntries(source);
                for (String entry : entries) {
                    byte[] data;
                    try (ZipFile zf = new ZipFile(source);
                         InputStream in = zf.getInputStream(zf.getEntry(entry))) {
                        data = readAll(in, 64 * 1024 * 1024);
                    }
                    int before = hits.size();
                    scanImage(data, entry, exactAnchors, subAnchors, hits);
                    if (progress != null) progress.onFile(entry, hits.size() - before);
                }
            } else if (lower.endsWith(".dex")) {
                byte[] data;
                try (InputStream in = new FileInputStream(source)) {
                    data = readAll(in, 64 * 1024 * 1024);
                }
                int before = hits.size();
                scanImage(data, source.getName(), exactAnchors, subAnchors, hits);
                if (progress != null) progress.onFile(source.getName(), hits.size() - before);
            }
        }
        return hits;
    }

    private static byte[] readAll(InputStream in, int limit) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream(1 << 20);
        byte[] buf = new byte[1 << 16];
        int n;
        while ((n = in.read(buf)) > 0) {
            bos.write(buf, 0, n);
            if (bos.size() > limit) break;
        }
        return bos.toByteArray();
    }

    private static void scanImage(byte[] data, String dexName, String[] exact, String[] sub, List<Hit> hits) {
        // Cheap pre-filter: does this dex contain any anchor at all?
        boolean any = false;
        for (String a : exact) {
            if (DexImage.indexOf(data, a.getBytes(java.nio.charset.StandardCharsets.UTF_8), 0, data.length) >= 0) {
                any = true;
                break;
            }
        }
        if (!any) {
            for (String a : sub) {
                if (DexImage.indexOf(data, a.getBytes(java.nio.charset.StandardCharsets.UTF_8), 0, data.length) >= 0) {
                    any = true;
                    break;
                }
            }
        }
        if (!any) return;

        DexImage dex;
        try {
            dex = new DexImage(data, dexName);
        } catch (RuntimeException e) {
            return;
        }

        Set<Integer> targets = new HashSet<>();
        java.util.Map<Integer, List<String>> anchorByIndex = new java.util.HashMap<>();
        for (String a : exact) {
            for (int idx : dex.stringsMatching(a, true)) {
                targets.add(idx);
                anchorByIndex.computeIfAbsent(idx, k -> new ArrayList<>()).add(a);
            }
        }
        for (String a : sub) {
            for (int idx : dex.stringsMatching(a, false)) {
                targets.add(idx);
                anchorByIndex.computeIfAbsent(idx, k -> new ArrayList<>()).add(a);
            }
        }
        if (targets.isEmpty()) return;

        Set<Integer> small = new HashSet<>();
        Set<Integer> large = new HashSet<>();
        for (int t : targets) {
            if (t <= 0xFFFF) small.add(t);
            else large.add(t);
        }

        final DexImage fdex = dex;
        final List<Hit> out = hits;
        dex.walkMethods((methodIdx, flags, codeOff) -> {
            int start = fdex.insnsStart(codeOff);
            int end = fdex.insnsEnd(codeOff);
            if (start < 0 || end > data.length || start >= end) return;
            if (!mentions(data, start, end, small, large)) return;
            DexImage.MethodInfo mi;
            try {
                mi = fdex.method(methodIdx);
            } catch (RuntimeException e) {
                return;
            }
            Hit hit = new Hit(dexName, mi.owner, mi.name, mi.ret, mi.params, flags, methodIdx);
            try {
                for (int idx : fdex.constStrings(start, end)) {
                    String s = fdex.string(idx);
                    if (hit.strings.size() < 80) hit.strings.add(s);
                    List<String> anchors = anchorByIndex.get(idx);
                    if (anchors != null) {
                        for (String a : anchors) {
                            if (!hit.matched.contains(a)) hit.matched.add(a);
                        }
                    }
                }
            } catch (RuntimeException ignored) {
                // keep the hit; matched list may be partial
            }
            if (!hit.matched.isEmpty()) out.add(hit);
        });
    }

    private static boolean mentions(byte[] d, int start, int end, Set<Integer> small, Set<Integer> large) {
        for (int t : small) {
            int p = start;
            while (p < end - 1) {
                int q = indexOf2(d, (byte) (t & 0xFF), (byte) ((t >>> 8) & 0xFF), p, end);
                if (q < 0) break;
                if (q - 2 >= start && (d[q - 2] & 0xFF) == 0x1A) return true;
                p = q + 1;
            }
        }
        for (int t : large) {
            byte[] pat = new byte[]{(byte) (t & 0xFF), (byte) ((t >>> 8) & 0xFF),
                    (byte) ((t >>> 16) & 0xFF), (byte) ((t >>> 24) & 0xFF)};
            int p = DexImage.indexOf(d, pat, start, end);
            while (p >= 0) {
                if (p - 2 >= start && (d[p - 2] & 0xFF) == 0x1B) return true;
                p = DexImage.indexOf(d, pat, p + 1, end);
            }
        }
        return false;
    }

    private static int indexOf2(byte[] d, byte b0, byte b1, int from, int to) {
        for (int i = Math.max(0, from); i < to - 1; i++) {
            if (d[i] == b0 && d[i + 1] == b1) return i;
        }
        return -1;
    }

    /** Methods whose body invokes {@code target} — used to find the sysmsg consumer above it. */
    static List<Hit> callers(File[] sources, Hit target) {
        List<Hit> out = new ArrayList<>();
        if (target == null) return out;
        byte[] data = null;
        for (File f : sources) {
            if (f == null || !f.exists()) continue;
            data = readDexEntry(f, target.dex);
            if (data != null) break;
        }
        if (data == null) return out;
        DexImage dex;
        try {
            dex = new DexImage(data, target.dex);
        } catch (RuntimeException e) {
            return out;
        }
        final byte[] d = data;
        dex.walkMethods((methodIdx, flags, codeOff) -> {
            int start = dex.insnsStart(codeOff);
            int end = dex.insnsEnd(codeOff);
            if (start < 0 || end > d.length || start >= end) return;
            try {
                for (int t : dex.invokes(start, end)) {
                    if (t == target.methodIdx) {
                        DexImage.MethodInfo mi = dex.method(methodIdx);
                        out.add(new Hit(target.dex, mi.owner, mi.name, mi.ret, mi.params, flags, methodIdx));
                        return;
                    }
                }
            } catch (RuntimeException ignored) {
            }
        });
        return out;
    }

    static byte[] readDexEntry(File apk, String entry) {
        try (ZipFile zf = new ZipFile(apk)) {
            ZipEntry e = zf.getEntry(entry);
            if (e == null) return null;
            try (InputStream in = zf.getInputStream(e)) {
                return readAll(in, 64 * 1024 * 1024);
            }
        } catch (Throwable t) {
            return null;
        }
    }


    /**
     * Locates the ContentValues write primitive invoked by the message-storage update
     * ({@code g9.Sd -> gg5.k0.p(String, ContentValues, String, String[])}). Hooking that
     * primitive catches revokes that never touch a MessageInfo object.
     */
    static Hit findWriteMethod(File[] sources, Hit sd) {
        if (sd == null) return null;
        byte[] data = null;
        for (File f : sources) {
            if (f == null || !f.exists()) continue;
            data = readDexEntry(f, sd.dex);
            if (data != null) break;
        }
        if (data == null) return null;
        DexImage dex;
        try {
            dex = new DexImage(data, sd.dex);
        } catch (RuntimeException e) {
            return null;
        }
        final int[] found = {-1, 0};
        dex.walkMethods((methodIdx, flags, codeOff) -> {
            if (found[0] >= 0) return;
            try {
                if (dex.method(methodIdx).descriptor().equals(sd.descriptor())) {
                    found[0] = methodIdx;
                    found[1] = codeOff;
                }
            } catch (RuntimeException ignored) {
            }
        });
        if (found[0] < 0) return null;
        List<Integer> targets;
        try {
            targets = dex.invokes(dex.insnsStart(found[1]), dex.insnsEnd(found[1]));
        } catch (RuntimeException e) {
            return null;
        }
        for (int t : targets) {
            DexImage.MethodInfo mi;
            try {
                mi = dex.method(t);
            } catch (RuntimeException e) {
                continue;
            }
            if (!"I".equals(mi.ret) || mi.params.length < 3) continue;
            if (!"Ljava/lang/String;".equals(mi.params[0])) continue;
            boolean hasValues = false;
            for (String p : mi.params) {
                if ("Landroid/content/ContentValues;".equals(p)) hasValues = true;
            }
            if (hasValues) return new Hit(sd.dex, mi.owner, mi.name, mi.ret, mi.params, 0, t);
        }
        return null;
    }

    /** Find a method in the class (or its superclasses) matching the hit's shape. */
    static java.lang.reflect.Method resolve(ClassLoader cl, Hit hit) {
        try {
            String cn = hit.owner.substring(1, hit.owner.length() - 1).replace('/', '.');
            Class<?> c = Class.forName(cn, false, cl);
            Class<?>[] ps = new Class<?>[hit.params.length];
            for (int i = 0; i < ps.length; i++) ps[i] = typeOf(hit.params[i], cl);
            Class<?> cur = c;
            while (cur != null) {
                try {
                    java.lang.reflect.Method m = cur.getDeclaredMethod(hit.name, ps);
                    m.setAccessible(true);
                    return m;
                } catch (NoSuchMethodException e) {
                    cur = cur.getSuperclass();
                }
            }
            return null;
        } catch (Throwable t) {
            return null;
        }
    }

    static Class<?> typeOf(String desc, ClassLoader cl) throws ClassNotFoundException {
        switch (desc) {
            case "V": return void.class;
            case "Z": return boolean.class;
            case "B": return byte.class;
            case "C": return char.class;
            case "S": return short.class;
            case "I": return int.class;
            case "J": return long.class;
            case "F": return float.class;
            case "D": return double.class;
            case "[": throw new ClassNotFoundException(desc);
            default:
                break;
        }
        if (desc.startsWith("[")) {
            Class<?> comp = typeOf(desc.substring(1), cl);
            return java.lang.reflect.Array.newInstance(comp, 0).getClass();
        }
        if (desc.startsWith("L") && desc.endsWith(";")) {
            return Class.forName(desc.substring(1, desc.length() - 1).replace('/', '.'), false, cl);
        }
        throw new ClassNotFoundException(desc);
    }

    static String join(String[] arr) {
        return Arrays.toString(arr);
    }
}
