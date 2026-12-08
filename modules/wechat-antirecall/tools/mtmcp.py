#!/usr/bin/env python3
"""Minimal MCP (streamable-http) client for the MT Manager MCP server."""
import json, sys, urllib.request, urllib.error

URL = "http://127.0.0.1:8787/mcp"
SID = None

def _req(payload, extra=None):
    data = json.dumps(payload).encode()
    h = {"Content-Type": "application/json", "Accept": "application/json, text/event-stream"}
    if SID: h["Mcp-Session-Id"] = SID
    if extra: h.update(extra)
    req = urllib.request.Request(URL, data=data, headers=h, method="POST")
    with urllib.request.urlopen(req, timeout=60) as r:
        sid = r.headers.get("Mcp-Session-Id")
        body = r.read()
    return sid, body

def rpc(method, params=None, notify=False):
    global SID
    payload = {"jsonrpc": "2.0", "method": method}
    if params is not None: payload["params"] = params
    if not notify: payload["id"] = 1
    sid, body = _req(payload)
    if sid and not SID: SID = sid
    if notify or not body: return {}
    txt = body.decode("utf-8", "replace")
    if txt.startswith("event:") or "\ndata:" in txt:
        for line in txt.splitlines():
            if line.startswith("data:"):
                txt = line[5:].strip()
    return json.loads(txt)

def init():
    rpc("initialize", {"protocolVersion": "2025-11-25", "capabilities": {},
                       "clientInfo": {"name": "dsh", "version": "1"}})
    rpc("notifications/initialized", {}, notify=True)

def main():
    init()
    cmd = sys.argv[1] if len(sys.argv) > 1 else "list"
    if cmd == "list":
        r = rpc("tools/list", {})
        for t in r.get("result", {}).get("tools", []):
            print("="*80)
            print(t["name"], "-", t.get("description", "")[:200])
            sch = t.get("inputSchema", {})
            for k, v in (sch.get("properties") or {}).items():
                print(f"   {k}: {v.get('type')} {str(v.get('description',''))[:100]}")
            if sch.get("required"): print("   required:", sch["required"])
    elif cmd == "call":
        name = sys.argv[2]
        args = json.loads(sys.argv[3]) if len(sys.argv) > 3 else {}
        r = rpc("tools/call", {"name": name, "arguments": args})
        print(json.dumps(r, ensure_ascii=False, indent=1)[:12000])

if __name__ == "__main__":
    main()
