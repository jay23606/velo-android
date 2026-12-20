---
name: rex-api-change-audit
description: "RETIRED redirect: the Rex changelog and API audit is replaced by follow-up-rex-changelog, which carries its procedure, its measurements and its window conclusions"
x-omp-provenance:
  generator: manage_skill
  created: 2026-12-06T07:48:29.361Z
  updated: 2026-12-20T06:40:00.000Z
  sessions:
    - 01a24a3a-700f-751f-822a-466a8337c9a3
    - 01a25db7-56f2-77b9-a27d-b9f557402712
    - 01a26843-5b30-7628-aa88-fe6925f69edf
  projects:
    - /home/feel_so_good/yhzion/velo-android
---

# Retired: Rex changelog and API audit

This skill is retired. `follow-up-rex-changelog` owns the whole follow-up: cutting the changelog window, measuring each server channel from its own binary, finding the first revision that sends a new member, checking program icons, judging Velo line by line and writing the report. Its measurement tables and window conclusions moved there unchanged.

## Current owner

- Versions, change records, the binary's API revision, the `/llms.txt` comparison with an isolated server, the revision sweep, the lanes and the historical measurements: `follow-up-rex-changelog`, with its scripts in `.agents/skills/follow-up-rex-changelog/scripts/`.

## What no longer holds here (measured 2026-12-20)

- The changelog page has no `<li class="release">` item any more. Read the SvelteKit data block with `sveltekit-releases.py`; `changelog2md.py` in the campaign's `research/bin` finds nothing.
- A server started with `( ... ) &` is not stopped by `kill "$!"`: in this harness `$!` is not its PID. Take the PID from the listener and confirm the port is closed.
- Research runs stay under `~/yhzion/velo-campaign-629/research/rex-upstream-<date>/`. The latest is `rex-upstream-2026-12-12` for this skill and `rex-upstream-2026-12-20` for its successor.
