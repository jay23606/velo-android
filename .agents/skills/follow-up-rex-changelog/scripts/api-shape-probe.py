#!/usr/bin/env python3
"""api-shape-probe.py <http://127.0.0.1:port> <outdir>

What a connection at the revision Velo announces and one at the server's newest revision see for
the same session on one isolated Rex server (the address given, never a server anyone else uses).
VELO_REVISION in the environment names Velo's revision; the default is 37.

It creates a session with a shell and one block of every flavor that is not a terminal, places
them side by side, then reads the session, the server status and the creator list at both
revisions. From each revision it then tries to use every one of those blocks the way a client
uses a terminal: a data ticket, the data stream's handshake, five com.superlogical.terminal
methods and block.event. It then reads the same session at every revision in between, to find
the first one that sends each new member. Every reply is saved under <outdir>; tickets and
reconnect tokens are never written.

  python3 -I api-shape-probe.py http://127.0.0.1:47633 <outdir>
"""
import asyncio
import base64
import json
import os
import re
import sys
import time

import websockets

ADDR, OUT = sys.argv[1], sys.argv[2]
CONTROL = ADDR.replace("http://", "ws://") + "/api/control"
DATA = ADDR.replace("http://", "ws://") + "/api/data"
CONTROL_SUB = "rex.control.v1"
DATA_SUB = "rex.data.terminal.v1"
SECRET = ("ticket", "reconnect_token")


def save(name, value):
    with open(os.path.join(OUT, name), "w", encoding="utf-8") as f:
        json.dump(value, f, indent=1, sort_keys=True, ensure_ascii=False)


def redact(value):
    """A copy without tickets or reconnect tokens, which keeps their length."""
    if isinstance(value, dict):
        out = {}
        for k, v in value.items():
            out[k] = f"<{len(v)} chars>" if k in SECRET and isinstance(v, str) else redact(v)
        return out
    if isinstance(value, list):
        return [redact(v) for v in value]
    return value


class Client:
    def __init__(self, revision):
        self.revision, self.ws, self.n, self.pending, self.events, self.welcome = revision, None, 0, {}, [], None

    async def connect(self):
        self.ws = await websockets.connect(CONTROL, subprotocols=[CONTROL_SUB], open_timeout=10, max_size=None)
        loop = asyncio.get_running_loop()
        first = loop.create_future()

        def consume(text):
            m = json.loads(text)
            if m.get("type") == "welcome" and not first.done():
                first.set_result(m)
            elif m.get("type") == "response":
                p = self.pending.pop(m.get("id"))
                if p is not None and not p.done():
                    p.set_result(m)
            elif m.get("type") == "event":
                self.events.append(m)

        async def reader():
            async for text in self.ws:
                consume(text)

        self.task = asyncio.create_task(reader())
        await self.ws.send(json.dumps({"type": "hello", "api_revision": self.revision,
                                       "client": {"kind": "app", "platform": "other",
                                                  "name": "velo-shape-probe", "version": "0.0.1"}}))
        self.welcome = await asyncio.wait_for(first, 10)
        return self

    async def call(self, method, payload=None, timeout=25):
        self.n += 1
        fut = asyncio.get_running_loop().create_future()
        self.pending[str(self.n)] = fut
        msg = {"type": "request", "id": str(self.n), "method": method}
        if payload is not None:
            msg["payload"] = payload
        await self.ws.send(json.dumps(msg))
        try:
            return await asyncio.wait_for(fut, timeout)
        except asyncio.TimeoutError:
            return {"error": {"code": "probe_timeout", "message": method, "status": 0}}

    def close(self):
        self.task.cancel()
        try:
            asyncio.get_running_loop().create_task(self.ws.close())
        except Exception:
            pass


def nodes_of(view):
    """Every block object in a view, in reading order, repeats included."""
    found = []

    def walk(node):
        if isinstance(node, dict):
            if "block_id" in node and ("creator_name" in node or "flavor" in node or "api" in node):
                found.append(node)
            for v in node.values():
                walk(v)
        elif isinstance(node, list):
            for v in node:
                walk(v)

    walk(view)
    return found


def blocks_of(view):
    """block_id -> the block's first appearance in the view."""
    out = {}
    for node in nodes_of(view):
        out.setdefault(node["block_id"], node)
    return out


async def data_handshake(client, session_id, block_id):
    """data.connect for a terminal stream, then the data connection's first answer."""
    t = await client.call("data.connect", {"session_id": session_id, "block_id": block_id,
                                           "data_ref_id": "terminal", "subprotocol": DATA_SUB})
    out = {"data.connect": redact(t)}
    ticket = (t.get("payload") or {}).get("ticket")
    if not ticket:
        return out
    raw = base64.urlsafe_b64decode(ticket + "=" * (-len(ticket) % 4))
    try:
        async with websockets.connect(DATA, subprotocols=[DATA_SUB], open_timeout=10, max_size=None) as ws:
            await ws.send(b"\x01" + raw)
            first = await asyncio.wait_for(ws.recv(), 10)
            if isinstance(first, str) or not first or first[0] != 0x81:
                out["first"] = {"rejected": True, "reason": first[1] if isinstance(first, bytes) and len(first) > 1 else None}
                return out
            out["welcome"] = {"bytes": len(first), "nonce_nonzero": int.from_bytes(first[24:32], "little") != 0}
            got, rex_messages, deadline = 0, [], time.monotonic() + 2.0
            while time.monotonic() < deadline:
                try:
                    m = await asyncio.wait_for(ws.recv(), 0.5)
                except asyncio.TimeoutError:
                    continue
                if isinstance(m, bytes):
                    got += len(m)
                    if b"rex1;" in m and len(rex_messages) < 6:
                        rex_messages.append(m[m.index(b"rex1;"):m.index(b"rex1;") + 160].decode("utf-8", "replace"))
            out["stream"] = {"bytes_in_2s": got, "rex_messages": rex_messages}
    except Exception as e:  # the handshake's failure is the measurement, not an error to hide
        out["exception"] = f"{type(e).__name__}: {e}"[:300]
    return out


async def main():
    os.makedirs(OUT, exist_ok=True)
    low = int(os.environ.get("VELO_REVISION", "37"))
    lo = str(low)
    a = await Client(999).connect()  # the server lowers this to its newest revision
    hi = str(a.welcome.get("api_revision") or 999)
    high = int(hi)
    save(f"welcome-{hi}.json", redact(a.welcome))
    boot = await a.call("session.bootstrap", {"event_scope": "all", "attach_session_ids": []})
    save(f"bootstrap-{hi}.json", redact(boot))
    creators = await a.call("block_creator.list", {})
    save(f"block_creator-list-{hi}.json", redact(creators))
    listed = (creators.get("payload") or {}).get("creators") or []
    terminal, others = "com.superlogical.terminal", []
    for c in listed:
        for fl in c.get("flavors") or []:
            (others if c.get("name") != terminal else []).append((c.get("name"), fl.get("flavor"), fl))
    made = await a.call("session.create", {"label": "velo-shape-probe", "initial_windows": [
        {"layout": {"block": {"flavor": terminal + ".shell", "label": "shell"}}}]})
    session_id = (made.get("payload") or {}).get("session_id")
    anchor = next(iter(blocks_of((await a.call("session.view", {"session_id": session_id})).get("payload"))), None)
    created = []
    for creator, flavor, fl in others[:8]:
        label = flavor.rsplit(".", 1)[-1]
        r = await a.call("session.new_block", {"session_id": session_id, "flavor": flavor, "label": label})
        bid = (r.get("payload") or {}).get("block_id")
        entry = {"creator": creator, "flavor": flavor, "flavor_ui": fl.get("ui"), "flavor_drop": fl.get("drop"),
                 "new_block": redact(r)}
        if bid:
            entry["move"] = redact(await a.call("session.move_block", {
                "session_id": session_id, "block_id": bid, "anchor_block_id": anchor,
                "direction": "horizontal", "side": "after"}))
        created.append(entry)
    save(f"created-{hi}.json", created)
    await a.call("session.attach", {"session_id": session_id})

    b = await Client(low).connect()
    save(f"welcome-{lo}.json", redact(b.welcome))
    attach = await b.call("session.attach", {"session_id": session_id})
    view_lo = attach.get("payload", {}).get("view")
    view_hi = (await a.call("session.view", {"session_id": session_id})).get("payload")
    save(f"view-{lo}.json", redact(view_lo))
    save(f"view-{hi}.json", redact(view_hi))
    pair = ((lo, b), (hi, a))
    status = {r: redact(await c.call("server.status", {})) for r, c in pair}
    for r, _ in pair:
        save(f"server-status-{r}.json", status[r])
    list_lo = await b.call("block_creator.list", {})
    save(f"block_creator-list-{lo}.json", redact(list_lo))

    by_lo, by_hi = blocks_of(view_lo), blocks_of(view_hi)
    made_ok = [e for e in created if e["new_block"].get("payload", {}).get("block_id")]
    uses = {}
    for e in made_ok:
        bid = e["new_block"]["payload"]["block_id"]
        for r, c in pair:
            u = uses.setdefault(e["flavor"], {}).setdefault(r, {})
            u.update(await data_handshake(c, session_id, bid))
            for method, args in (("format", {"area": {"from": {"tag": "active", "x": 0, "y": 0}}}),
                                 ("resize", {"columns": 100, "rows": 30}), ("title", {}),
                                 ("write", {"data": " "}), ("input", {"parts": [{"text": " "}]})):
                u["terminal." + method] = redact(await c.call("com.superlogical.terminal." + method, {
                    "session_id": session_id, "block_id": bid, "args": args}))
            u["block.event"] = redact(await c.call("block.event", {
                "session_id": session_id, "block_id": bid,
                "event": {"type": "key", "key": "escape"}}))
            if e["flavor"].startswith("com.superlogical.audio"):
                u["audio.status"] = redact(await c.call("com.superlogical.audio.status", {
                    "session_id": session_id, "block_id": bid}))
    save("use-of-non-terminal-blocks.json", uses)

    shapes = {}
    if made_ok:
        b.events.clear(), a.events.clear()
        again = await a.call("session.new_block", {"session_id": session_id, "flavor": made_ok[0]["flavor"],
                                                   "label": "again"})
        await asyncio.sleep(1.0)
        for r, c in pair:
            shapes[r] = [redact(e) for e in c.events]
        save("block-created-events.json", {"flavor": made_ok[0]["flavor"], "new_block": redact(again), "events": shapes})

    # Which revision first sends each new member: the same session read at every revision.
    sweep = {}
    for rev in range(low, high + 1):
        c = await Client(rev).connect()
        await c.call("session.attach", {"session_id": session_id})
        nodes = nodes_of((await c.call("session.view", {"session_id": session_id})).get("payload"))
        browser = next((x for x in nodes if x.get("flavor") == "com.superlogical.fs.browser"), {})
        same = [x for x in nodes if browser.get("block_id") and x.get("block_id") == browser["block_id"]]
        shell = next((x for x in nodes if x.get("flavor") == "com.superlogical.terminal.shell"), {})
        ticket = (await c.call("data.connect", {
            "session_id": session_id, "block_id": shell.get("block_id"),
            "data_ref_id": "terminal", "subprotocol": DATA_SUB})).get("payload") or {}
        drop = await c.call("com.superlogical.terminal.drop", {
            "session_id": session_id, "block_id": shell.get("block_id"), "args": {"items": []}})
        listed_now = (await c.call("block_creator.list", {})).get("payload") or {}
        flavor_now = next((f for x in listed_now.get("creators") or [] for f in x.get("flavors") or []
                           if f.get("flavor") == "com.superlogical.fs.browser"), {})
        message = ((drop.get("error") or {}).get("message") or "")[:140]
        sweep[rev] = {"block_ui": [x.get("ui") for x in same], "block_keys": [sorted(x) for x in same],
                      "flavor_ui": flavor_now.get("ui"), "ticket_keys": sorted(ticket),
                      "drop_error": (drop.get("error") or {}).get("code"), "drop_message": message,
                      "drop_needs": (re.search(r"needs API revision (\d+)", message) or [None, None])[1],
                      "creator_keys": sorted(next(iter(listed_now.get("creators") or []), {}))}
        c.close()
    save("revision-sweep.json", sweep)

    # The summary a person reads first; the files above hold the full replies.
    s_lo = status[lo].get("payload") or {}
    s_hi = status[hi].get("payload") or {}
    print("welcome api_revision:", {r: c.welcome.get("api_revision") for r, c in pair})
    print(f"server.status keys only at {hi}:", sorted(set(s_hi) - set(s_lo)), f"| only at {lo}:", sorted(set(s_lo) - set(s_hi)))
    print("creators:", [(c.get("name"), c.get("plugin"), [f.get("flavor") for f in c.get("flavors") or []][:4]) for c in listed])
    print(f"flavor keys only at {hi}:", sorted({k for c in (list_lo.get("payload") or {}).get("creators") or [] for f in c.get("flavors") or [] for k in f}
                                              - {k for c in listed for f in c.get("flavors") or [] for k in f}))
    for e in created:
        bid = e["new_block"].get("payload", {}).get("block_id")
        if not bid:
            print("create failed:", e["flavor"], e["new_block"].get("error"))
            continue
        x, y = by_lo.get(bid, {}), by_hi.get(bid, {})
        print(f"block {e['flavor']}: keys only at {hi} {sorted(set(y) - set(x))}; at {lo} {sorted(set(x) - set(y))}; "
              f"ui@{hi}={y.get('ui')!r} creator@{lo}={x.get('creator_name')!r} availability@{hi}={y.get('availability')!r}")
    for flavor, per in uses.items():
        for r, u in per.items():
            audio = u.get("audio.status", {})
            tried = {k.split(".", 1)[1]: (v.get("error") or {}).get("code") or "ok"
                     for k, v in u.items() if k.startswith("terminal.") or k == "block.event"}
            print(f"use from {r} of {flavor}: data.connect={(u.get('data.connect', {}).get('error') or {}).get('code') or 'ticket'} "
                  f"handshake={u.get('welcome') or u.get('first') or u.get('exception')} stream={u.get('stream')} "
                  f"audio={(audio.get('error') or {}).get('code') or (audio.get('payload') or {}).get('ready')} {tried}")
    for r, events in shapes.items():
        inner = [(e.get("payload", {}).get("payload", {}).get("event", {}) or {}) for e in events]
        print(f"events at {r}:", [(e.get("type"), sorted(e.get("payload") or {})) for e in inner])
    first = lambda test: min((r for r, v in sweep.items() if test(v)), default=None)
    print(f"first revision with ui on a block: {first(lambda v: any(v['block_ui']))}; on a flavor: {first(lambda v: v['flavor_ui'])}")
    for member in ("block_keys", "ticket_keys", "drop_needs", "creator_keys"):
        print(f"{member} by revision:", {r: v[member] for r, v in sweep.items()
                                        if r == low or sweep[r - 1][member] != v[member]})
    b.close(), a.close()


try:
    asyncio.run(main())
except Exception as e:
    print("PROBE FAILED:", type(e).__name__, str(e)[:400])
    sys.exit(1)
