#!/usr/bin/env python3
"""api-shape-probe.py <http://127.0.0.1:port> <outdir>

What a connection at hello 37 (the revision Velo announces) and one at hello 57 see for the same
session on one isolated Rex server (the address given, never a server anyone else uses).

It creates a session with a shell and one block of every flavor that is not a terminal, places
them side by side, then reads the session, the server status and the creator list at both
revisions. From each revision it then tries to use the first non-terminal block the way a client
uses a terminal: a data ticket, the data stream's handshake, terminal.format and block.event.
Every reply is saved under <outdir>; tickets and reconnect tokens are never written.

  python3 -I api-shape-probe.py http://127.0.0.1:47633 <outdir>
"""
import asyncio
import base64
import json
import os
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
    a = await Client(57).connect()
    save("welcome-57.json", redact(a.welcome))
    boot = await a.call("session.bootstrap", {"event_scope": "all", "attach_session_ids": []})
    save("bootstrap-57.json", redact(boot))
    creators = await a.call("block_creator.list", {})
    save("block_creator-list-57.json", redact(creators))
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
    save("created-57.json", created)
    await a.call("session.attach", {"session_id": session_id})

    b = await Client(37).connect()
    save("welcome-37.json", redact(b.welcome))
    attach = await b.call("session.attach", {"session_id": session_id})
    view37 = attach.get("payload", {}).get("view")
    view57 = (await a.call("session.view", {"session_id": session_id})).get("payload")
    save("view-37.json", redact(view37))
    save("view-57.json", redact(view57))
    status = {r: redact(await c.call("server.status", {})) for r, c in (("37", b), ("57", a))}
    save("server-status-37.json", status["37"])
    save("server-status-57.json", status["57"])
    list37 = await b.call("block_creator.list", {})
    save("block_creator-list-37.json", redact(list37))

    by37, by57 = blocks_of(view37), blocks_of(view57)
    made_ok = [e for e in created if e["new_block"].get("payload", {}).get("block_id")]
    uses = {}
    for e in made_ok:
        bid = e["new_block"]["payload"]["block_id"]
        for r, c in (("37", b), ("57", a)):
            u = uses.setdefault(e["flavor"], {}).setdefault(r, {})
            u.update(await data_handshake(c, session_id, bid))
            u["terminal.format"] = redact(await c.call("com.superlogical.terminal.format", {
                "session_id": session_id, "block_id": bid,
                "area": {"from": {"tag": "active", "x": 0, "y": 0}}}))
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
        for r, c in (("37", b), ("57", a)):
            shapes[r] = [redact(e) for e in c.events]
        save("block-created-events.json", {"flavor": made_ok[0]["flavor"], "new_block": redact(again), "events": shapes})

    # Which revision first sends each new member: the same session read at every revision.
    sweep = {}
    for rev in range(37, 58):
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
        sweep[rev] = {"block_ui": [x.get("ui") for x in same], "block_keys": [sorted(x) for x in same],
                      "flavor_ui": flavor_now.get("ui"), "ticket_keys": sorted(ticket),
                      "drop_error": (drop.get("error") or {}).get("code"),
                      "drop_message": ((drop.get("error") or {}).get("message") or "")[:140],
                      "creator_keys": sorted(next(iter(listed_now.get("creators") or []), {}))}
        c.close()
    save("revision-sweep.json", sweep)

    # The summary a person reads first; the files above hold the full replies.
    s37 = status["37"].get("payload") or {}
    s57 = status["57"].get("payload") or {}
    print("welcome api_revision:", {r: w.get("api_revision") for r, w in (("37", b.welcome), ("57", a.welcome))})
    print("server.status keys only at 57:", sorted(set(s57) - set(s37)), "| only at 37:", sorted(set(s37) - set(s57)))
    print("creators:", [(c.get("name"), c.get("plugin"), [f.get("flavor") for f in c.get("flavors") or []][:4]) for c in listed])
    print("flavor keys only at 57:", sorted({k for c in (list37.get("payload") or {}).get("creators") or [] for f in c.get("flavors") or [] for k in f}
                                            - {k for c in listed for f in c.get("flavors") or [] for k in f}))
    for e in created:
        bid = e["new_block"].get("payload", {}).get("block_id")
        if not bid:
            print("create failed:", e["flavor"], e["new_block"].get("error"))
            continue
        x, y = by37.get(bid, {}), by57.get(bid, {})
        print(f"block {e['flavor']}: keys only at 57 {sorted(set(y) - set(x))}; at 37 {sorted(set(x) - set(y))}; "
              f"ui@57={y.get('ui')!r} creator@37={x.get('creator_name')!r} availability@57={y.get('availability')!r}")
    for flavor, per in uses.items():
        for r, u in per.items():
            audio = u.get("audio.status", {})
            print(f"use from {r} of {flavor}: data.connect={(u.get('data.connect', {}).get('error') or {}).get('code') or 'ticket'} "
                  f"handshake={u.get('welcome') or u.get('first') or u.get('exception')} stream={u.get('stream')} "
                  f"format={(u['terminal.format'].get('error') or {}).get('code') or 'ok'} "
                  f"block.event={(u['block.event'].get('error') or {}).get('code') or 'ok'} "
                  f"audio={(audio.get('error') or {}).get('code') or (audio.get('payload') or {}).get('ready')}")
    for r, events in shapes.items():
        inner = [(e.get("payload", {}).get("payload", {}).get("event", {}) or {}) for e in events]
        print(f"events at {r}:", [(e.get("type"), sorted(e.get("payload") or {})) for e in inner])
    for member in ("block_ui", "flavor_ui", "ticket_keys"):
        print(f"first revision with {member}:", min((r for r, v in sweep.items() if v.get(member)), default=None))
    print("block keys by revision:", {r: v["block_keys"] for r, v in sweep.items()
                                     if r == 37 or sweep[r - 1]["block_keys"] != v["block_keys"]})
    print("drop by revision:", {r: (v["drop_error"], v["drop_message"]) for r, v in sweep.items()
                                if r == 37 or sweep[r - 1]["drop_message"] != v["drop_message"]})
    print("creator keys by revision:", {r: v["creator_keys"] for r, v in sweep.items()
                                        if r == 37 or sweep[r - 1]["creator_keys"] != v["creator_keys"]})
    b.close(), a.close()


try:
    asyncio.run(main())
except Exception as e:
    print("PROBE FAILED:", type(e).__name__, str(e)[:400])
    sys.exit(1)
