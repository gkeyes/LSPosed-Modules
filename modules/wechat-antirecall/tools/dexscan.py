#!/usr/bin/env python3
"""Offline DEX anchor scanner — verify anti-recall hook points on a real WeChat APK.

Pure-python DEX reader (no androguard): finds the string literals we use as
anchors, then walks every class_def / class_data / code_item to find the
methods that reference them via const-string / const-string/jumbo.

Usage:
    python3 dexscan.py <apk> --out hits.json [--report report.md]
    python3 dexscan.py <apk> --dump-class 'Lcom/tencent/wcdb/database/SQLiteDatabase;'
    python3 dexscan.py <apk> --find-string 'doRevokeMsg'
"""
import argparse
import bisect
import json
import os
import struct
import sys
import zipfile
from array import array
from multiprocessing import Pool

# ---------------------------------------------------------------- anchors

EXACT_ANCHORS = [
    # revoke body (primary hook point)
    "doRevokeMsg xmlSrvMsgId=%d talker=%s isGet=%s",
    # sysmsg xml parser (tip text)
    "MicroMsg.SDK.XmlParser",
    "[ %s ]",
    # send-tip cache helper
    "check table name from id:%d table:%s getTableNameByLocalId:%s",
    # self-revoke net scene template
    '<sysmsg type="invokeMessage"><invokeMessage><text><![CDATA[%s]]></text>',
]

SUB_ANCHORS = [
    "doRevokeMsg",
    "revokemsg",
    "replacemsg",
    "newmsgid",
    "MicroMsg.NetSceneRevokeMsg",
    "MicroMsg.RevokeMsg",
    "MicroMsg.SDK.XmlParser",
    "invokeMessage",
    "getTableNameByLocalId",
    "撤回了一条消息",
    "撤回一条消息",
]

# ---------------------------------------------------------------- dex reader

WIDTH = {}
for _op, _w in (
    [(0x00, 1), (0x01, 1), (0x02, 2), (0x03, 3), (0x04, 1), (0x05, 2), (0x06, 3),
     (0x07, 1), (0x08, 2), (0x09, 3), (0x0A, 1), (0x0B, 1), (0x0C, 1), (0x0D, 1),
     (0x0E, 1), (0x0F, 1), (0x10, 1), (0x11, 1), (0x12, 1), (0x13, 2), (0x14, 3),
     (0x15, 2), (0x16, 2), (0x17, 3), (0x18, 5), (0x19, 2), (0x1A, 2), (0x1B, 3),
     (0x1C, 2), (0x1D, 1), (0x1E, 1), (0x1F, 2), (0x20, 2), (0x21, 1), (0x22, 2),
     (0x23, 2), (0x24, 3), (0x25, 3), (0x26, 3), (0x27, 1), (0x28, 1), (0x29, 2),
     (0x2A, 3), (0x2B, 3), (0x2C, 3)]
    + [(o, 2) for o in range(0x2D, 0x32)]
    + [(o, 2) for o in range(0x32, 0x38)]
    + [(o, 2) for o in range(0x38, 0x3E)]
    + [(o, 1) for o in range(0x3E, 0x44)]
    + [(o, 2) for o in range(0x44, 0x52)]
    + [(o, 2) for o in range(0x52, 0x60)]
    + [(o, 2) for o in range(0x60, 0x6E)]
    + [(o, 3) for o in range(0x6E, 0x73)]
    + [(0x73, 1)]
    + [(o, 3) for o in range(0x74, 0x79)]
    + [(o, 1) for o in range(0x79, 0x80)]
    + [(o, 1) for o in range(0x80, 0x90)]
    + [(o, 2) for o in range(0x90, 0xB0)]
    + [(o, 1) for o in range(0xB0, 0xD0)]
    + [(o, 2) for o in range(0xD0, 0xD8)]
    + [(o, 2) for o in range(0xD8, 0xE3)]
    + [(o, 1) for o in range(0xE3, 0xFA)]
    + [(0xFA, 4), (0xFB, 4), (0xFC, 3), (0xFD, 3), (0xFE, 2), (0xFF, 2)]
):
    WIDTH[_op] = _w


def uleb(d, o):
    r = 0
    s = 0
    while True:
        x = d[o]
        o += 1
        r |= (x & 0x7F) << s
        if x < 0x80:
            return r, o
        s += 7


class Dex:
    def __init__(self, data, name="?"):
        self.d = data
        self.name = name
        (self.sids_size, self.sids_off, self.tids_size, self.tids_off,
         self.pids_size, self.pids_off, self.fids_size, self.fids_off,
         self.mids_size, self.mids_off, self.cds_size, self.cds_off,
         self.data_size, self.data_off) = struct.unpack_from("<14I", data, 0x38)
        a = array("I")
        a.frombytes(data[self.sids_off:self.sids_off + 4 * self.sids_size])
        if a.itemsize != 4:  # pragma: no cover
            a = array("L")
            a.frombytes(data[self.sids_off:self.sids_off + 4 * self.sids_size])
        self.sids = a
        order = sorted(range(self.sids_size), key=self.sids.__getitem__)
        self.sorted_off = [self.sids[i] for i in order]
        self.sorted_idx = order
        self._cache = {}

    # -- strings / types / protos -------------------------------------
    def string(self, i):
        c = self._cache.get(i)
        if c is not None:
            return c
        d = self.d
        off = self.sids[i]
        _, o = uleb(d, off)
        e = d.index(b"\x00", o)
        s = d[o:e].decode("utf-8", "replace")
        if len(self._cache) < 200000:
            self._cache[i] = s
        return s

    def type_desc(self, i):
        return self.string(self.tids_at(i))

    def tids_at(self, i):
        return struct.unpack_from("<I", self.d, self.tids_off + 4 * i)[0]

    def proto(self, i):
        off = self.pids_off + 12 * i
        _shorty, ret, params_off = struct.unpack_from("<3I", self.d, off)
        ret_d = self.type_desc(ret)
        ps = []
        if params_off:
            n = struct.unpack_from("<I", self.d, params_off)[0]
            for k in range(n):
                t = struct.unpack_from("<H", self.d, params_off + 4 + 2 * k)[0]
                ps.append(self.type_desc(t))
        return ret_d, ps

    def method(self, i):
        off = self.mids_off + 8 * i
        cls, proto, name = struct.unpack_from("<HHI", self.d, off)
        ret, ps = self.proto(proto)
        return self.type_desc(cls), self.string(name), ret, ps

    def method_desc(self, i):
        cls, name, ret, ps = self.method(i)
        return "%s->%s(%s)%s" % (cls, name, "".join(ps), ret)

    # -- class walking ------------------------------------------------
    def iter_methods(self):
        d = self.d
        for ci in range(self.cds_size):
            off = self.cds_off + 32 * ci
            (class_idx, _access, _super, _iface, _src, _ann,
             cdata_off, _sv) = struct.unpack_from("<8I", d, off)
            if not cdata_off:
                continue
            o = cdata_off
            sf, o = uleb(d, o)
            inf, o = uleb(d, o)
            dm, o = uleb(d, o)
            vm, o = uleb(d, o)
            for _ in range(sf + inf):
                _, o = uleb(d, o)
                _, o = uleb(d, o)
            for count in (dm, vm):
                idx = 0
                for _ in range(count):
                    diff, o = uleb(d, o)
                    flags, o = uleb(d, o)
                    code_off, o = uleb(d, o)
                    idx += diff
                    yield class_idx, idx, flags, code_off

    def insns(self, code_off):
        d = self.d
        n = struct.unpack_from("<I", d, code_off + 12)[0]
        return d[code_off + 16: code_off + 16 + n * 2]

    def class_defs(self):
        for ci in range(self.cds_size):
            off = self.cds_off + 32 * ci
            yield struct.unpack_from("<8I", self.d, off)

    def class_methods(self, class_desc):
        out = []
        for ci in range(self.cds_size):
            (class_idx, access, _super, _iface, _src, _ann,
             cdata_off, _sv) = struct.unpack_from("<8I", self.d, self.cds_off + 32 * ci)
            if self.type_desc(class_idx) != class_desc:
                continue
            if not cdata_off:
                return out
            d = self.d
            o = cdata_off
            sf, o = uleb(d, o)
            inf, o = uleb(d, o)
            dm, o = uleb(d, o)
            vm, o = uleb(d, o)
            for _ in range(sf + inf):
                _, o = uleb(d, o)
                _, o = uleb(d, o)
            for kind, count in (("direct", dm), ("virtual", vm)):
                idx = 0
                for _ in range(count):
                    diff, o = uleb(d, o)
                    flags, o = uleb(d, o)
                    code_off, o = uleb(d, o)
                    idx += diff
                    cls, name, ret, ps = self.method(idx)
                    out.append({
                        "kind": kind,
                        "name": name,
                        "desc": "%s->%s(%s)%s" % (cls, name, "".join(ps), ret),
                        "access": "0x%04x" % flags,
                        "has_code": bool(code_off),
                    })
            return out
        return out


# ---------------------------------------------------------------- decoding

def decode_const_strings(insns):
    """Linear decode; return list of (offset, string_idx)."""
    out = []
    i = 0
    n = len(insns)
    while i + 1 < n:
        op = insns[i]
        if op == 0x00:
            sub = insns[i + 1]
            if sub == 0x01:  # packed-switch-payload
                size = struct.unpack_from("<H", insns, i + 2)[0]
                w = 4 + 2 * size
            elif sub == 0x02:  # sparse-switch-payload
                size = struct.unpack_from("<H", insns, i + 2)[0]
                w = 2 + 4 * size
            elif sub == 0x03:  # fill-array-data-payload
                ew = struct.unpack_from("<H", insns, i + 2)[0]
                size = struct.unpack_from("<I", insns, i + 4)[0]
                w = 4 + (ew * size + 1) // 2
            else:
                w = 1
        else:
            w = WIDTH.get(op, 1)
        if op == 0x1A:
            out.append((i, struct.unpack_from("<H", insns, i + 2)[0]))
        elif op == 0x1B:
            out.append((i, struct.unpack_from("<I", insns, i + 2)[0]))
        i += w * 2
    return out


def find_string_indices(dex, exact, subs):
    """Return {string_idx: matched_anchor}."""
    d = dex.d
    hits = {}
    for anchor, is_exact in [(a, True) for a in exact] + [(a, False) for a in subs]:
        raw = anchor.encode("utf-8")
        p = d.find(raw)
        while p != -1:
            j = bisect.bisect_right(dex.sorted_off, p) - 1
            if j >= 0:
                idx = dex.sorted_idx[j]
                try:
                    s = dex.string(idx)
                except Exception:
                    s = None
                if s is not None and ((is_exact and s == anchor) or (not is_exact and anchor in s)):
                    hits.setdefault(idx, set()).add(anchor)
            p = d.find(raw, p + 1)
    return {k: sorted(v) for k, v in hits.items()}


def scan_dex(args):
    apk, dex_name, exact, subs, max_strings = args
    with zipfile.ZipFile(apk) as z:
        data = z.read(dex_name)
    dex = Dex(data, dex_name)
    targets = find_string_indices(dex, exact, subs)
    result = {
        "dex": dex_name,
        "strings_total": dex.sids_size,
        "methods_total": dex.mids_size,
        "classes_total": dex.cds_size,
        "anchor_strings": [
            {"idx": i, "value": dex.string(i), "matched": m} for i, m in sorted(targets.items())
        ],
        "methods": [],
    }
    if not targets:
        return result
    pats16 = {}
    pats32 = {}
    for t in targets:
        if t <= 0xFFFF:
            pats16[struct.pack("<H", t)] = t
        else:
            pats32[struct.pack("<I", t)] = t
    seen = set()
    for class_idx, midx, flags, code_off in dex.iter_methods():
        if not code_off:
            continue
        try:
            ins = dex.insns(code_off)
        except Exception:
            continue
        cand = None
        for pat, t in pats16.items():
            p = ins.find(pat)
            while p != -1:
                if p >= 2 and ins[p - 2] == 0x1A:
                    cand = t
                    break
                p = ins.find(pat, p + 1)
            if cand is not None:
                break
        if cand is None:
            for pat, t in pats32.items():
                p = ins.find(pat)
                while p != -1:
                    if p >= 2 and ins[p - 2] == 0x1B:
                        cand = t
                        break
                    p = ins.find(pat, p + 1)
                if cand is not None:
                    break
        if cand is None:
            continue
        if midx in seen:
            continue
        seen.add(midx)
        cls, name, ret, ps = dex.method(midx)
        strs = []
        matched = set()
        try:
            for _off, si in decode_const_strings(ins):
                s = dex.string(si)
                strs.append(s)
                if si in targets:
                    matched.update(targets[si])
        except Exception as exc:  # pragma: no cover
            strs = ["<decode error: %s>" % exc]
        result["methods"].append({
            "dex": dex_name,
            "class": cls,
            "name": name,
            "ret": ret,
            "params": ps,
            "desc": "%s->%s(%s)%s" % (cls, name, "".join(ps), ret),
            "access": "0x%04x" % flags,
            "code_units": len(ins) // 2,
            "matched": sorted(matched),
            "strings": strs[:max_strings],
        })
    return result


def decode_invokes(insns):
    """Linear decode; return list of (offset, method_idx, opcode)."""
    out = []
    i = 0
    n = len(insns)
    while i + 1 < n:
        op = insns[i]
        if op == 0x00:
            sub = insns[i + 1]
            if sub == 0x01:
                size = struct.unpack_from("<H", insns, i + 2)[0]
                w = 4 + 2 * size
            elif sub == 0x02:
                size = struct.unpack_from("<H", insns, i + 2)[0]
                w = 2 + 4 * size
            elif sub == 0x03:
                ew = struct.unpack_from("<H", insns, i + 2)[0]
                size = struct.unpack_from("<I", insns, i + 4)[0]
                w = 4 + (ew * size + 1) // 2
            else:
                w = 1
        else:
            w = WIDTH.get(op, 1)
        if 0x6E <= op <= 0x72 or 0x74 <= op <= 0x78:
            out.append((i, struct.unpack_from("<H", insns, i + 2)[0], op))
        i += w * 2
    return out


def dump_invokes_worker(args):
    apk, dex_name, method_desc = args
    with zipfile.ZipFile(apk) as z:
        data = z.read(dex_name)
    dex = Dex(data, dex_name)
    out = []
    for _class_idx, midx, _flags, code_off in dex.iter_methods():
        if not code_off:
            continue
        if dex.method_desc(midx) != method_desc:
            continue
        ins = dex.insns(code_off)
        for off, target, op in decode_invokes(ins):
            out.append({"offset": off, "opcode": "0x%02x" % op,
                        "target": dex.method_desc(target)})
        strs = [dex.string(si) for _o, si in decode_const_strings(ins)]
        return {"dex": dex_name, "method": method_desc, "invokes": out, "strings": strs}
    return {"dex": dex_name, "method": method_desc, "invokes": [], "strings": []}


def dump_class_worker(args):
    apk, dex_name, class_desc = args
    with zipfile.ZipFile(apk) as z:
        data = z.read(dex_name)
    dex = Dex(data, dex_name)
    ms = dex.class_methods(class_desc)
    return {"dex": dex_name, "class": class_desc, "methods": ms}


def find_string_worker(args):
    apk, dex_name, needle = args
    with zipfile.ZipFile(apk) as z:
        data = z.read(dex_name)
    dex = Dex(data, dex_name)
    raw = needle.encode("utf-8")
    out = []
    p = data.find(raw)
    seen = set()
    while p != -1:
        j = bisect.bisect_right(dex.sorted_off, p) - 1
        if j >= 0:
            idx = dex.sorted_idx[j]
            if idx not in seen:
                seen.add(idx)
                s = dex.string(idx)
                if needle in s:
                    out.append({"idx": idx, "value": s})
        p = data.find(raw, p + 1)
    return {"dex": dex_name, "strings": out}


# ---------------------------------------------------------------- main

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("apk")
    ap.add_argument("--out")
    ap.add_argument("--report")
    ap.add_argument("--dump-class", action="append", default=[])
    ap.add_argument("--dump-invokes", action="append", default=[])
    ap.add_argument("--find-string", action="append", default=[])
    ap.add_argument("--max-strings", type=int, default=40)
    ap.add_argument("--jobs", type=int, default=4)
    ap.add_argument("--exact", action="append", default=[])
    ap.add_argument("--sub", action="append", default=[])
    a = ap.parse_args()

    with zipfile.ZipFile(a.apk) as z:
        dex_names = sorted(
            (i.filename for i in z.infolist() if i.filename.endswith(".dex")),
            key=lambda n: (len(n), n),
        )
    jobs = max(1, min(a.jobs, os.cpu_count() or 2))
    exact = EXACT_ANCHORS + a.exact
    subs = SUB_ANCHORS + a.sub
    out = {"apk": a.apk, "dex_count": len(dex_names), "dex": []}

    if a.dump_class or a.find_string or a.dump_invokes:
        if a.dump_class:
            with Pool(jobs) as pool:
                res = pool.map(dump_class_worker,
                               [(a.apk, n, c) for c in a.dump_class for n in dex_names])
            out["classes"] = [r for r in res if r["methods"]]
        if a.dump_invokes:
            with Pool(jobs) as pool:
                res = pool.map(dump_invokes_worker,
                               [(a.apk, n, m) for m in a.dump_invokes for n in dex_names])
            out["invokes"] = [r for r in res if r["invokes"] or r["strings"]]
        if a.find_string:
            with Pool(jobs) as pool:
                res = pool.map(find_string_worker,
                               [(a.apk, n, s) for s in a.find_string for n in dex_names])
            out["found_strings"] = [r for r in res if r["strings"]]
    else:
        with Pool(jobs) as pool:
            out["dex"] = pool.map(scan_dex,
                                  [(a.apk, n, exact, subs, a.max_strings) for n in dex_names])
        out["dex"].sort(key=lambda r: r["dex"])

    if a.out:
        with open(a.out, "w", encoding="utf-8") as f:
            json.dump(out, f, ensure_ascii=False, indent=1)
        print("wrote", a.out, os.path.getsize(a.out), "bytes")

    # console summary
    if "dex" in out and out["dex"]:
        tot_m = sum(len(d["methods"]) for d in out["dex"])
        print("dex files: %d  anchor strings: %d  hit methods: %d"
              % (len(out["dex"]), sum(len(d["anchor_strings"]) for d in out["dex"]), tot_m))
        for d in out["dex"]:
            for m in d["methods"]:
                print("  [%s] %s  matched=%s" % (d["dex"], m["desc"], ",".join(m["matched"])[:80]))
    if "classes" in out:
        for c in out["classes"]:
            print("== %s (%s) ==" % (c["class"], c["dex"]))
            for m in c["methods"]:
                print("   %-8s %s  %s" % (m["kind"], m["desc"], m["access"]))
    if "found_strings" in out:
        for f in out["found_strings"]:
            for s in f["strings"]:
                print("  [%s] #%d %r" % (f["dex"], s["idx"], s["value"][:200]))
    if "invokes" in out:
        for r in out["invokes"]:
            print("== invokes of %s (%s) ==" % (r["method"], r["dex"]))
            for s in r["strings"]:
                print("   str: %r" % s[:160])
            for iv in r["invokes"]:
                print("   %s  %s" % (iv["opcode"], iv["target"]))


if __name__ == "__main__":
    main()
