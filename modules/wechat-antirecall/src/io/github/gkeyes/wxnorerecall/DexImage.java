package io.github.gkeyes.wxnorerecall;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Minimal read-only DEX reader. Enough to answer one question: which methods reference a
 * given string literal? WeChat's obfuscator renames classes/methods on every release, but the
 * log-format strings inside the revoke path are stable literals, so they are the anchor.
 */
final class DexImage {

    /** Dalvik instruction width in 16-bit code units, indexed by opcode. */
    private static final int[] WIDTH = new int[256];

    static {
        for (int i = 0; i < 256; i++) WIDTH[i] = 1;
        WIDTH[0x02] = 2; WIDTH[0x03] = 3; WIDTH[0x05] = 2; WIDTH[0x06] = 3; WIDTH[0x08] = 2; WIDTH[0x09] = 3;
        WIDTH[0x13] = 2; WIDTH[0x14] = 3; WIDTH[0x15] = 2; WIDTH[0x16] = 2; WIDTH[0x17] = 3;
        WIDTH[0x18] = 5; WIDTH[0x19] = 2; WIDTH[0x1A] = 2; WIDTH[0x1B] = 3; WIDTH[0x1C] = 2;
        WIDTH[0x1F] = 2; WIDTH[0x20] = 2; WIDTH[0x22] = 2; WIDTH[0x23] = 2;
        WIDTH[0x24] = 3; WIDTH[0x25] = 3; WIDTH[0x26] = 3; WIDTH[0x29] = 2; WIDTH[0x2A] = 3;
        WIDTH[0x2B] = 3; WIDTH[0x2C] = 3;
        for (int op = 0x2D; op <= 0x3D; op++) WIDTH[op] = 2;
        for (int op = 0x44; op <= 0x6D; op++) WIDTH[op] = 2;
        for (int op = 0x6E; op <= 0x72; op++) WIDTH[op] = 3;
        for (int op = 0x74; op <= 0x78; op++) WIDTH[op] = 3;
        for (int op = 0x90; op <= 0xAF; op++) WIDTH[op] = 2;
        for (int op = 0xD0; op <= 0xE2; op++) WIDTH[op] = 2;
        WIDTH[0xFA] = 4; WIDTH[0xFB] = 4; WIDTH[0xFC] = 3; WIDTH[0xFD] = 3; WIDTH[0xFE] = 2; WIDTH[0xFF] = 2;
    }

    static final class MethodInfo {
        String owner;
        String name;
        String ret;
        String[] params;
        int access;

        String descriptor() {
            StringBuilder sb = new StringBuilder();
            sb.append(owner).append("->").append(name).append('(');
            for (String p : params) sb.append(p);
            sb.append(')').append(ret);
            return sb.toString();
        }
    }

    interface MethodSink {
        void visit(int methodIdx, int flags, int codeOff);
    }

    final String name;
    private final byte[] d;
    private final int stringIdsSize;
    private final int stringIdsOff;
    private final int typeIdsOff;
    private final int protoIdsOff;
    private final int methodIdsOff;
    private final int classDefsSize;
    private final int classDefsOff;
    private final Map<Integer, String> strCache = new HashMap<>();
    private long[] sortedKeys;
    private int cursor;

    DexImage(byte[] data, String name) {
        this.d = data;
        this.name = name;
        if (data.length < 0x70 || data[0] != 'd' || data[1] != 'e' || data[2] != 'x' || data[3] != '\n') {
            throw new IllegalArgumentException("not a dex file: " + name);
        }
        stringIdsSize = u32(0x38);
        stringIdsOff = u32(0x3C);
        typeIdsOff = u32(0x44);
        protoIdsOff = u32(0x4C);
        methodIdsOff = u32(0x5C);
        classDefsSize = u32(0x60);
        classDefsOff = u32(0x64);
        if (stringIdsOff < 0 || stringIdsOff > data.length || classDefsOff > data.length) {
            throw new IllegalArgumentException("bad dex header: " + name);
        }
    }

    int u16(int off) {
        return (d[off] & 0xFF) | ((d[off + 1] & 0xFF) << 8);
    }

    int u32(int off) {
        return (d[off] & 0xFF)
                | ((d[off + 1] & 0xFF) << 8)
                | ((d[off + 2] & 0xFF) << 16)
                | ((d[off + 3] & 0xFF) << 24);
    }

    private int uleb() {
        int r = 0;
        int s = 0;
        while (true) {
            int x = d[cursor++] & 0xFF;
            r |= (x & 0x7F) << s;
            if (x < 0x80) return r;
            s += 7;
        }
    }

    String string(int idx) {
        if (idx < 0 || idx >= stringIdsSize) return "";
        String cached = strCache.get(idx);
        if (cached != null) return cached;
        int off = u32(stringIdsOff + 4 * idx);
        int p = off;
        // Skip the MUTF-8 length prefix (uleb128) without touching the shared walk cursor.
        while (p < d.length && (d[p] & 0x80) != 0) p++;
        p++;
        int start = p;
        int end = start;
        while (end < d.length && d[end] != 0) end++;
        String s = new String(d, start, end - start, StandardCharsets.UTF_8);
        strCache.put(idx, s);
        return s;
    }

    String typeDesc(int typeIdx) {
        return string(u32(typeIdsOff + 4 * typeIdx));
    }

    private String[] proto(int protoIdx) {
        int base = protoIdsOff + 12 * protoIdx;
        int retIdx = u32(base + 4);
        int paramsOff = u32(base + 8);
        List<String> ps = new ArrayList<>();
        if (paramsOff != 0) {
            int n = u32(paramsOff);
            for (int i = 0; i < n; i++) ps.add(typeDesc(u16(paramsOff + 4 + 2 * i)));
        }
        String[] out = new String[ps.size() + 1];
        out[0] = typeDesc(retIdx);
        for (int i = 0; i < ps.size(); i++) out[i + 1] = ps.get(i);
        return out;
    }

    MethodInfo method(int methodIdx) {
        int base = methodIdsOff + 8 * methodIdx;
        MethodInfo m = new MethodInfo();
        m.owner = typeDesc(u16(base));
        m.name = string(u32(base + 4));
        String[] p = proto(u16(base + 2));
        m.ret = p[0];
        m.params = Arrays.copyOfRange(p, 1, p.length);
        return m;
    }

    // ------------------------------------------------------------------ anchors

    void buildIndex() {
        if (sortedKeys != null) return;
        long[] keys = new long[stringIdsSize];
        for (int i = 0; i < stringIdsSize; i++) {
            long off = u32(stringIdsOff + 4 * i) & 0xFFFFFFFFL;
            keys[i] = (off << 32) | (i & 0xFFFFFFFFL);
        }
        Arrays.sort(keys);
        sortedKeys = keys;
    }

    /** String-table indices whose value equals (exact) or contains the anchor. */
    List<Integer> stringsMatching(String anchor, boolean exact) {
        buildIndex();
        List<Integer> out = new ArrayList<>();
        byte[] raw = anchor.getBytes(StandardCharsets.UTF_8);
        int p = indexOf(d, raw, 0, d.length);
        while (p >= 0) {
            int idx = floorString(p);
            if (idx >= 0) {
                try {
                    String s = string(idx);
                    if (exact ? s.equals(anchor) : s.contains(anchor)) {
                        if (!out.contains(idx)) out.add(idx);
                    }
                } catch (RuntimeException ignored) {
                    // malformed entry: skip
                }
            }
            p = indexOf(d, raw, p + 1, d.length);
        }
        return out;
    }

    private int floorString(int off) {
        int lo = 0;
        int hi = sortedKeys.length - 1;
        int ans = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            long o = sortedKeys[mid] >>> 32;
            if (o <= off) {
                ans = mid;
                lo = mid + 1;
            } else {
                hi = mid - 1;
            }
        }
        return ans < 0 ? -1 : (int) (sortedKeys[ans] & 0xFFFFFFFFL);
    }

    static int indexOf(byte[] hay, byte[] needle, int from, int to) {
        int n = needle.length;
        int last = to - n;
        byte first = needle[0];
        outer:
        for (int i = Math.max(0, from); i <= last; i++) {
            if (hay[i] != first) continue;
            for (int j = 1; j < n; j++) {
                if (hay[i + j] != needle[j]) continue outer;
            }
            return i;
        }
        return -1;
    }

    // ------------------------------------------------------------------ code walking

    void walkMethods(MethodSink sink) {
        for (int ci = 0; ci < classDefsSize; ci++) {
            int base = classDefsOff + 32 * ci;
            int classDataOff = u32(base + 24);
            if (classDataOff == 0) continue;
            cursor = classDataOff;
            int staticFields = uleb();
            int instanceFields = uleb();
            int directMethods = uleb();
            int virtualMethods = uleb();
            for (int i = 0; i < staticFields + instanceFields; i++) {
                uleb();
                uleb();
            }
            for (int pass = 0; pass < 2; pass++) {
                int count = pass == 0 ? directMethods : virtualMethods;
                int idx = 0;
                for (int i = 0; i < count; i++) {
                    idx += uleb();
                    int flags = uleb();
                    int codeOff = uleb();
                    if (codeOff != 0) sink.visit(idx, flags, codeOff);
                }
            }
        }
    }

    int insnsStart(int codeOff) {
        return codeOff + 16;
    }

    int insnsEnd(int codeOff) {
        return codeOff + 16 + u32(codeOff + 12) * 2;
    }

    /** Linear decode of one method body, returning const-string / const-string/jumbo targets. */
    List<Integer> constStrings(int start, int end) {
        List<Integer> out = new ArrayList<>();
        int i = start;
        while (i + 1 < end) {
            int op = d[i] & 0xFF;
            int w = width(i, op, end);
            if (op == 0x1A) {
                out.add(u16(i + 2));
            } else if (op == 0x1B) {
                out.add(u32(i + 2));
            }
            i += w * 2;
        }
        return out;
    }

    /** Pool indices of every invoke-kind instruction in one method body. */
    List<Integer> invokes(int start, int end) {
        List<Integer> out = new ArrayList<>();
        int i = start;
        while (i + 1 < end) {
            int op = d[i] & 0xFF;
            int w = width(i, op, end);
            if ((op >= 0x6E && op <= 0x72) || (op >= 0x74 && op <= 0x78)) {
                out.add(u16(i + 2));
            }
            i += w * 2;
        }
        return out;
    }

    private int width(int i, int op, int end) {
        if (op != 0x00) return WIDTH[op];
        int sub = d[i + 1] & 0xFF;
        if (sub == 0x01) return 4 + 2 * u16(i + 2);
        if (sub == 0x02) return 2 + 4 * u16(i + 2);
        if (sub == 0x03) {
            int elementWidth = u16(i + 2);
            int size = u32(i + 4);
            return 4 + (elementWidth * size + 1) / 2;
        }
        return 1;
    }
}
