---
name: rex-api-change-audit
description: "Rex changelog and API audit: measure the latest channel versions with isolated servers and decide what Velo must adopt"
x-omp-provenance:
  generator: manage_skill
  created: 2026-12-06T07:48:29.361Z
  updated: 2026-12-12T03:25:06.137Z
  sessions:
    - 01a24a3a-700f-751f-822a-466a8337c9a3
    - 01a25db7-56f2-77b9-a27d-b9f557402712
    - 01a26843-5b30-7628-aa88-fe6925f69edf
  projects:
    - /home/feel_so_good/yhzion/velo-android
---

# Rex API change audit

## 1. Collect the latest versions and change records

- There are only three server channels: `stable`, `preview`, `snapshot` (`edge` and `beta` return 404).
  `curl -fsSL https://blob.superlogical.com/api/releases/rex/<channel> | jq -r .version,.commit,.createdAt`
- The official change record is https://www.superlogical.com/rex/changelog . Current markup (as of
  2026-12-10): there is no `<li class="release">`; count releases and dates from item anchors
  `id="<platform>-<version>"` (for example `server-1.0.2-preview.2`) and the
  `<time class="devlog-meta devlog-date" datetime="…">` right after them. Diffing the old snapshot
  (for example `rex-upstream-2026-12-08`) against the new HTML extracts new entries quickly.
- Release bodies live in the SvelteKit data block
  (`data:{releases:[{id,platform,version,build,date,html}]}` — keys are unquoted, so a JSON parser
  will not read it). Find `releases:[`, cut the literal by balanced brackets (respecting string
  escapes), parse with bun `eval`, and all entries come out. Strip `<li>` tags as newlines and run
  `html.unescape` to read the text.
- Mac app: `https://blob.superlogical.com/public/rex-app/<channel>-arm64/appcast.xml` (`-x86_64` for
  Intel). `sparkle:version` is the build number and `description` names the bundled server commit.
  Snapshot builds have no notes.
- iOS: `https://itunes.apple.com/lookup?bundleId=com.superlogical.rex` gives `version`,
  `currentVersionReleaseDate` and `releaseNotes`. The lookup lags the store release (for example,
  after ios-1.0.2 was posted it can keep returning 1.0.1 for days).
- https://www.superlogical.com/rex/download lists only the Mac dmg and server installers (msi,
  tar.gz). No public update feed was found for the Windows app.
- GitHub repositories such as `superlogical/rex` and `rex-app` are private (404), so commit
  comparison is not possible.

## 2. The binary's API revision

- From the release JSON `artifacts`, choose `filename == "rex-linux-amd64.tar.gz"` (not musl). The URL
  field is **`downloadUrl`** (not `.url`; `.url` yields null and curl fails). There are zip variants
  too, so filter with `endswith("rex-linux-amd64.tar.gz")` to get exactly one tar.gz.
- Verify `sha256`, unpack, and run `./rex version`. The `api: revision N (supports 0 to N)` line is
  authoritative.

## 3. Trap: `rex api list` is not a list from the binary you downloaded

- `rex api list` and `describe` print the connected server's list, and `--autostart` defaults to
  true. Run naively, they attach to the running server on this workstation.
- If two channel binaries print identical output, both read the production server. Do not use that
  as binary-comparison evidence.

## 4. Compare `/llms.txt` with an isolated server

- Give each server its own temporary HOME, `XDG_RUNTIME_DIR` (0700) and state directory. Pass an
  empty `init.lua` via `--config` and add `--no-fs`:
  `env -i PATH=/usr/bin:/bin HOME=<tmp> XDG_RUNTIME_DIR=<tmp> ./rex server run --listen http://127.0.0.1:<port> --allow-anonymous --state-dir <tmp> --config <empty init.lua> --no-fs`
- `curl http://127.0.0.1:<port>/llms.txt` fetches all methods and events (about 400 KB); `diff` it
  between channels. Method headings are `### \`name\`` lines.
- Supporting evidence: recursively dump root and subcommand help and `diff` it; compare module sets
  with `go version -m`.
- Start, poll, curl and kill the isolated server **within one foreground call** (nothing survives
  when the call ends). Delete the temporary directories with it.
- Do not touch isolated servers started by other sessions (for example
  `velo-campaign-629/rex-servers`); they follow the same pattern.
- **The snapshot channel raises the API without a changelog entry.** When the question is "is there
  something to adopt?", diff both preview and snapshot with isolated servers.

## 5. Measurements (HISTORICAL)

| Date | Channel | Version | api revision | `/llms.txt` |
|---|---|---|---|---|
| 2026-12-06 | stable | 1.0.1 | 31 | 388,249 bytes, 134 methods |
| 2026-12-06 | preview | 1.0.2-preview.1 | 37 | 399,722 bytes, 135 methods |
| 2026-12-06 | snapshot | 1.0.2-snapshot.3035 | 37 | byte-identical to preview |
| 2026-12-10 | preview | 1.0.2-preview.2 | 37 | 399,722 bytes (byte-identical to 12-06 — proof of no change) |
| 2026-12-10 | snapshot | 1.0.2-snapshot.3112 | 40 | 413,702 bytes, +1 method |
| 2026-12-11 | preview | 1.0.2-preview.3 | 41 | (not collected) |
| 2026-12-11 | snapshot | 1.0.2-snapshot.3133 | 41 | 413,702 bytes — identical to rev 40 except the revision string |
| 2026-12-12 | snapshot | 1.0.2-snapshot.3175 | 41 | 414,397 bytes — only a `session.focus_direction` Notes paragraph refined vs rev 41 (adjacent-block rule, per-user focus history ties); client code unchanged |

- Changes 31→37: new method `com.superlogical.terminal.input`; `terminal.format` gained `area` and
  replaced `undoable` (bool) with `undoable_for_secs` (0–600); `block_created`/`block_closed` gained
  `creator_name`, `flavor`, `label`, `reason`; blocks gained `layer_id`; Tailscale gained `outbound`.
- Changes 37→40 (not in changelog, snapshot only): new `com.superlogical.audio` block constructor
  (microphone/speaker flavors) and `com.superlogical.audio.status` method; server_status gained the
  whole `device_policy` object (API form of R1.1 CLI: remote_access/tailscale/anonymous/pairing/
  websocket_origins/stores/disabled/restart_required); restart records gained more `untrusted_reason`
  values (`program_not_found`, `program_in_dir`) and a `program_path` field.
- What the server changes per negotiated revision is documented in `docs/native-core.md` and the
  #626 evidence. A higher announced revision changes what the server sends, so announce only the
  highest revision of features actually used.
- Velo main announces 37 after #624 merged (`native/src/rex/protocol.zig`,
  `docs/native-core.md:456-457,564-579`; unchanged as of 2026-12-12).
- Live check on 2026-12-19: installed `rex version` reports `rex 1.0.2-snapshot.3443`,
  `api: revision 52 (supports 0 to 52)`. Refresh the channel measurements before using this table as
  a baseline.

## 6. Window-sized investigation (parallel lanes → Velo adoption verdict)

Validated flow for window queries like "audit the changelog from 12.X to now and decide what Velo
should adopt" (done with 5 lanes on 2026-12-08 and 10 lanes on 2026-12-10).

Working artifact root is **`~/yhzion/velo-campaign-629/research/rex-upstream-<date>/`** (not inside
`velo-android`). Existing runs 2026-12-08..2026-12-12 hold `BRIEF.md`, `changelog/`, `findings/`,
`evidence/` and `REPORT.md` in varying subsets.

1. **Extract the new window**: diff the previous run's changelog HTML against the newly fetched
   HTML, keep only new entries, assign `N<n>` per item and `N<n>.<k>` per line, and save them to
   `changelog/rex-changelog-new.md` (keep the raw HTML too). The baseline is the previous run's
   findings and REPORT; cite baseline lines as `R<n>.<k>`.
2. **Layout**: `~/yhzion/velo-campaign-629/research/rex-upstream-<date>/{BRIEF.md, changelog/, findings/, evidence/}`.
   Velo reads `origin/main` from a detached read-only worktree (for example
   `~/yhzion/velo-wt/research-main-<date>`; create a fresh one and remove it when done). Never use
   the shared checkout: it lags or holds peer WIP.
3. **BRIEF.md contract**: one paragraph of question, absolute paths of the sources (new-window md,
   baseline md, worktree), read-only rules (may create only its own findings file; no git changes,
   builds, tests or network), state vocabulary (covered/partial/missing/N-A + impact
   high/medium/low), findings file format (one narrative paragraph + table
   `| ID | Release | Quote | Velo code | State | Impact | Difference |` + Not determined + unexamined
   list), controller summary ≤50 lines.
4. **Lane split**: split by theme, not by release (as of 2026-12-10: server policy/web origins /
   Tailscale/storage host / URL schemes / rendering·FPS·memory / typography·fonts / input·encoding·IME
   / tabs·windows·floating / files·shell / connection resilience·UI / settings surface). State in the
   BRIEF that "Includes Rex Server N.N" lines carry no content and are skipped. Every line must
   belong to exactly one lane.
5. **Pinned model**: put `model:` and `thinking-level:` in `.omp/agents/<name>.md`, confirm with a
   one-shot probe, and verify a single `.message.model` with `fb:false` in the session jsonl. Active
   repo agents currently live in `.omp/agents/` (`bunker-fast-builder`, `bunker-fast-scout`,
   `velo-bf-reviewer`, `velo-ds-builder`) plus global `~/.omp/agent/agents/visual-qc-reviewer.md`;
   definitions under `~/.omp/agent/agents-archive-20261213/` are archived and NOT active. Fallback
   cannot be blocked from the in-session path, so this verification is the only defense.
6. **Use dual runs**: if a lane runs independently twice (for example after a push error), do not
   discard it on a zero-cost model; use the two runs as cross-checks per lane. Where they disagree,
   the controller verifies directly from source (decisive examples: confirming the fixed
   libghostty-vt `function_keys` table bytes settled the Ctrl+Enter encoding dispute; checking
   `Net.limits` absence in DataStream confirmed the wedge claim).
7. **Completeness**: the controller owns line-by-line coverage and the final verdict (lane output is
   evidence, not truth). REPORT.md carries a per-line summary table, adoption recommendations ranked,
   and measured snapshot revisions.
8. **Cleanup**: move evidence into `evidence/`, then delete `/tmp` scratch and isolated servers. The
   research worktree may stay until the next window.
9. **Small windows: controller decides directly**: a one-day window or about ten lines or fewer can
   be judged by the controller with grep and reading, no lanes (the 2026-12-12 window used this).
   Use the lane procedure only for larger windows.

For campaign review dispatch (not research lanes), the current owner is
`~/yhzion/velo-campaign-629/reviews/REVIEW-WORKPOOL.md` together with `reviews/bin/rules.md`; there
is no queue file, flock, pgrep mutex or polling.

## 7. Window conclusions (HISTORICAL)

- 2026-12-11 window: 3 new gaps (N3.1 SSH jump/proxy, N3.3 Tailnet Lock guidance, N1.1
  win32-input-mode) → all landed on main as #887, #888, #889, #901; released in 2.35.0 on 2026-12-12.
- 2026-12-12 window: 0 new gaps. Significant preview.55 items were already implemented (Undo Close
  duration #793, Insert File #656, PgUp/PgDn keys), intentional differences (Ctrl+Alt+Shift, AltGr
  conflict avoidance) or Windows-only. Carry-over remained 5 low items (N3.2 cursor thickness/round/
  smooth motion, N3.4 line-spacing setting, N3.5 bold bright color, N3.6 Close Port Forward palette,
  N3.9 dead keys).
