#!/usr/bin/env python3
"""Report the render threads' Renderer.buildFrame slices over 10 ms.

  uv run --with perfetto python tools/perf/contention.py TRACE
"""
import os
import sys
from perfetto.trace_processor import TraceProcessor
PKG = os.environ.get("VELO_PKG", "io.github.yhzion.velo")
tp = TraceProcessor(trace=sys.argv[1])
q = f"""select t.name as tname, s.ts, s.dur from slice s join thread_track tt on s.track_id = tt.id
       join thread t using(utid) join process p using(upid)
       where (p.name = '{PKG}' or substr(p.name, 1, length('{PKG}') + 1) = '{PKG}:') and t.name like 'velo-draw%'
         and s.name = 'Renderer.buildFrame' order by s.ts"""
rows = list(tp.query(q))
t0 = rows[0].ts if rows else 0
for r in rows:
    if r.dur > 10e6: print(f"buildFrame {r.tname:<16} start={(r.ts-t0)/1e6:8.1f}ms dur={r.dur/1e6:6.1f}ms")
