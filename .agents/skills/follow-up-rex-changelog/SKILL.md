---
name: follow-up-rex-changelog
description: "Follow up the official Rex changelog and decide what Velo should adopt. Compare stable, preview and snapshot servers, detect new block flavors and changes to existing block interface contracts (ICDs), check for new program icons, assess Velo coverage and write the dated report. Use for periodic Rex audits and release follow-ups."
---

# Follow up the Rex changelog

Rex is the product Velo connects to. This procedure answers three questions for everything Rex
published since the last audit: what is new, what Velo lacks, and what is worth adopting. It
changes nothing in the product. An adoption becomes its own issue, in English, when the owner
asks for it.

Each run gets its own directory, `~/yhzion/velo-campaign-629/research/rex-upstream-<date>/`, holding
`BRIEF.md`, `changelog/`, `evidence/`, `findings/` and `REPORT.md`. The previous run is the baseline.
Write nothing into the Velo checkout. The scripts are in `scripts/` next to this file.

Validated on 2026-12-20 with omp 19.8.6: 12 releases, 238 lines, 8 lanes, in one session.
The window of that day is the example throughout.

## 1. Cut the window

Fetch into `evidence/` and `changelog/`, then parse the page with the script. The release list
lives in the page's SvelteKit data block, `data:{releases:[...]}`, with unquoted keys; the HTML has
no `<li class="release">`, so a parser that looks for one finds nothing.

```sh
run=~/yhzion/velo-campaign-629/research/rex-upstream-<date>; mkdir -p $run/{changelog,evidence,findings}
curl -fsSL -o $run/changelog/rex-changelog-<date>.html https://www.superlogical.com/rex/changelog
for ch in stable preview snapshot; do curl -fsSL -o $run/evidence/release-$ch.json \
  https://blob.superlogical.com/api/releases/rex/$ch; done
for ch in stable preview snapshot; do curl -fsSL -o $run/evidence/appcast-mac-$ch-arm64.xml \
  https://blob.superlogical.com/public/rex-app/$ch-arm64/appcast.xml; done
curl -fsSL -o $run/evidence/ios-lookup.json 'https://itunes.apple.com/lookup?bundleId=com.superlogical.rex'
curl -fsSL -o $run/evidence/docs-llms-full.txt https://www.superlogical.com/rex/docs/llms-full.txt
scripts=.agents/skills/follow-up-rex-changelog/scripts
python3 $scripts/sveltekit-releases.py $run/changelog/rex-changelog-<date>.html \
  $run/changelog/releases-<date>.json <previous run>/changelog/releases-<prev>.json \
  $run/changelog/rex-changelog-new.md
```

- `N<n>` numbers a new release and `N<n>.<k>` one of its items. The script also lists releases
  present in both files whose date, build or notes changed; read that list.
- A stable release repeats the notes of its previews (2026-12-20: 238 lines, 192 distinct; N11 was
  N7's first half, N8 two lines of N7, N9 most of N6). Judge a line once and map the repeats.
- "Includes Rex Server ..." lines carry no item.
- The Mac appcast names the build in the `sparkle:version` element and the bundled server commit in
  the description. The server's `build` is null in the changelog. The iOS lookup lags the store by
  days.
- There is no history of snapshot builds: `/api/releases/rex/snapshots` answers "Unknown Rex
  channel" and `?limit=` is ignored. Only the newest snapshot of a channel can be measured.
- Keep the raw HTML. The next run diffs against this run's `releases-<date>.json`.

## 2. Measure the servers

Reuse a measurement only for an identical build, configuration and negotiated revision with
complete evidence. A quiet changelog or unchanged API revision is not a reason to skip the block audit.

```sh
readarray -t A < <(jq -r '.artifacts[] | select(.filename=="rex-linux-amd64.tar.gz") | .sha256, .downloadUrl' \
  $run/evidence/release-preview.json)
bash $scripts/llms-isolated.sh preview <version> "${A[1]}" "${A[0]}" 47631 $run/evidence
```

- The script downloads `rex-linux-amd64.tar.gz` (the field is `downloadUrl`), checks its sha256,
  prints `rex version` (the `api: revision N` line is authoritative), and saves `/llms.txt` from a
  server started with its own HOME, `XDG_RUNTIME_DIR` and state directory.
- Never compare channels with `rex api list` or `rex describe`: they print the list of whatever
  server they attach to, and `--autostart` is on by default.
- Diff the API pages and keep the patch: `diff -u <old>/llms-*.txt $run/evidence/llms-*.txt >
  $run/evidence/llms-diff-rev<a>-vs-rev<b>.patch`. Count method headings with `grep -c '^### \`'`.
- Velo announces `protocol.api_revision` in `native/src/rex/protocol.zig`. Diff against a page of
  that revision too, so the report covers the whole distance: pages of revisions 37 (2026-12-10 run)
  and 41 (2026-12-12 run) are kept in the earlier run directories.

### Audit block types and interface contracts on every run

For stable, preview and snapshot, save the full `block_creator.list` response from each verified,
isolated server. Record build, commit, platform, flags, plugins and negotiated revision. Compare
each channel with its previous baseline and with the other channels under matching conditions.
Keep default and `--no-fs` results separate. A disabled creator is not a removed feature.

- **Inventory:** match by creator name and fully qualified `flavor`, not display title or count.
  List additions, removals and possible renames, including flavors under an existing creator.
  Separate built-ins from plugins. A missing baseline or failed request means `Not determined`.
- **Existing blocks:** compare the interface control document (ICD), meaning the contract between
  server and client. Diff `options_schema`, ordered `ui`, `drag`/`drop`, `api.methods` request and
  response schemas, `api.events` payloads, required fields, types, defaults, limits and errors.
  Check the reference and live behavior for ownership, availability, lifecycle, input, data refs,
  subprotocols, framing, stream direction and teardown. A schema alone cannot establish these.
- Keep redacted replies and a field-level diff per channel and revision. Sort object keys and
  match creator/flavor lists by ID; preserve meaningful order and distinguish absent from null.
  Check both the server maximum and the revision negotiated by Velo. Test changed behavior with
  disposable sessions and synthetic data only. Never take over a live block or use personal audio.

## 3. Find what a connection at Velo's revision sees

Probe new or changed blocks and relevant API changes even without a revision bump. Use a separate
output directory per channel and build. The driver saves `block_creator-list-<revision>.json` but
attempts only the first eight flavors outside the terminal creator, using default options. Check
the full inventory for omissions. Probe affected flavors separately with valid options as needed.

```sh
bash $scripts/api-shape-probe.sh preview <version> "${A[1]}" "${A[0]}" 47633 $run/evidence
REX_PROBE_FS=1 bash $scripts/api-shape-probe.sh preview <version> "${A[1]}" "${A[0]}" 47634 $run/evidence
```

- `VELO_REVISION` names the revision Velo announces; the default is 37. Set it when
  `protocol.api_revision` in `native/src/rex/protocol.zig` changes.
- `REX_PROBE_FS=1` lets the server touch files inside its temporary HOME. Without it the file
  browser block does not exist.
- Read `revision-sweep.json` first: for each revision it holds the block's field names, the
  flavor's `ui`, the `data.connect` result's keys and the answer of `com.superlogical.terminal.drop`.
  The first revision where a member appears is the revision that introduces it.
- A method that needs a newer revision answers `revision_too_low` with "needs API revision N".
- The server's own embedded documentation names some revisions:
  `strings -n 20 rex | grep -oE '.{0,140}\b(revision|Revision) (3[89]|4[0-9]|5[0-9])\b.{0,160}'`.
- A session event arrives inside a `session_event` (`payload.payload.event`), not at the top level.
- A data ticket or WELCOME alone does not prove terminal support. Check `ui` at revision 47 or
  later. Probe service streams with their own data refs and subprotocols, not the terminal
  handshake. For example, a failed terminal probe says nothing about microphone PCM support.
- Every `com.superlogical.terminal` method is refused with 409 `conflict` on a block of another
  creator, even one whose `ui` lists `terminal`: measured for `format`, `resize`, `title`, `write`
  and `input` on the file browser block, at revisions 37 and 57. Input reaches such a block through
  `block.event` (`key`, `paste`, `mouse`, `wheel`, `focus`). The API page names no other way to
  size it.

Velo's rule is in `docs/native-core.md`, "The announced control API revision": announce the
highest revision a shipped feature uses and no higher, because a revision Velo announces but does
not handle changes what the server sends.

## 4. Program icons

Run a compare-only pass of the extractor against the committed catalog. Read `rex-icon-sync` and
`tools/rex-icons/extract/README.md` first.

```sh
W=~/yhzion/velo-wt/research-main-<date> MAC=<mac-ssh-alias> bash $scripts/icons-probe.sh > $run/evidence/icons-probe.log 2>&1
```

- The script runs the extractor for the installed app and the stable, preview and snapshot channels
  with `--compare tools/rex-icons/snapshot`. It leaves the worktree unchanged. `MAC` is the SSH
  alias of the Mac that has Xcode command-line tools. The repository names it only as
  `<mac-ssh-alias>`; pass the real alias in the environment.
- For a changed target, run the field-level diff in a second environment (CPython 3.13):
  `uv venv --python 3.13 $scratch/gen`, `uv pip install --python $scratch/gen/bin/python --no-build -r tools/rex-icons/requirements.txt`,
  then `generate.py diff snapshot $scratch/<target>` from `tools/rex-icons`.
- Unchanged (`added`, `removed`, `possibleRenames`, `changed` all empty, same `Assets.car` digest):
  report it and stop. Do not infer a match from a version string.
- A target the extractor refuses is a finding, not an empty catalog. On 2026-12-20 the installed
  app on the Mac was ad-hoc signed (`TeamIdentifier=not set`) and failed the pinned Team ID check;
  the three channel builds verified.
- A changed catalog goes through `rex-icon-sync`, in its own pull request.

## 5. Judge Velo line by line

- Read Velo in a detached worktree of `origin/main`: `git fetch origin && git worktree add --detach
  ~/yhzion/velo-wt/research-main-<date> origin/main`. Never the shared checkout, which lags or holds
  another session's work.
- Ten lines or fewer: decide them directly. More: write `BRIEF.md` and dispatch lanes.
- `BRIEF.md` holds the question, the sources with absolute paths, the rules and the findings format:
  - Read only. Create no file, run no build, test or server, change nothing under git.
  - A verdict rests on `path:line` in the worktree or a line of the API page, the patch or the docs.
    No line, no verdict: "Not determined".
  - State: `covered`, `partial`, `missing`, `N-A` (with the reason). Impact: `high`, `medium`, `low`.
  - The last message is the findings file: one conclusion paragraph, a table
    `| ID | Release | Item | Velo evidence | State | Impact | Difference |` with one row per ID,
    `## Not determined`, `## Not examined`.
- Split by theme, not by release, and give every line exactly one lane. On 2026-12-20:
  `pairing-network`, `links-devices`, `blocks-api`, `mobile-ux`, `terminal-render`, `input-clipboard`,
  `tabs-sessions-palette`, `settings-composer`, 7 to 19 lines each, with `rally-scout-bunker`
  (read-only, 11 to 21 minutes per lane). Read the agent list at run time; it changes.
- A read-only lane cannot write its file. Save each result under `findings/NN-<lane>.md` as it
  arrives: a delivered result expires in about 30 seconds.
- The controller judges the rest: desktop window, Windows app, server host and contentless lines
  are `N-A` with the reason.
- Build the per-line table from the findings files, and make the build stop on a line without a
  verdict. On 2026-12-20 that caught six lines the lane split had missed. The generator of that run
  is `~/yhzion/velo-campaign-629/research/bin/report-table.py`: copy its repeat map and residue
  groups, then change them for the new window.
- Lane output is evidence, not truth. Before the report, open the source behind every `high` or
  `medium` verdict. On 2026-12-20 that confirmed the blank pane for plugin blocks
  (`native/src/rex/model.zig:145,181,218`, `native/src/rex/Core.zig:10640,3995-3998`), the refused
  pairing link (`native/src/net/QrCode.zig:6-7`) and the dropped `child_exited`
  (`native/src/rex/DataStream.zig:246`).
- Check the issues a verdict touches. Two gaps of 2026-12-20 were already closed as deferred with a
  "reopen if" condition (#1058 pairing, #1059 clipboard reads), which changes the recommendation.

## 6. Report

`REPORT.md` is in English, whatever language the owner uses: conclusion, the window, the server API,
block inventory and ICD changes (including changes absent from the release notes),
program icons, adoption recommendations ranked with today's state and the cost, carried-over items,
not determined, and the per-line table. Reply to the owner in the owner's language and lead with
what to adopt.

Give each block change a row: channel/build, creator and flavor, old → new contract, first affected
revision if known, compatibility risk, Velo code evidence, coverage, recommended action and test.
Report inventory and ICD results separately, even if one is unchanged. Flag untested cases explicitly.

## Traps (measured 2026-12-20)

- In this harness `$!` is not the PID of the program that a `( ... ) &` subshell execs. A server
  started that way survived `kill "$!"`. Take the PID from the listener (`ss -ltnp`), wait for the
  process to end, and confirm the port is closed. Both server scripts do this.
- A server that holds sessions does not stop on its own. `exit_empty` applies only while it has
  no sessions, which is why a `/llms.txt`-only run looked clean.
- `python3.12 -m venv` fails for the uv-managed interpreter (no `ensurepip`). Use `uv venv` and
  `uv pip install --python ...`.
- The probe driver writes to `<evidence>/api-shape` and, with `REX_PROBE_FS=1`, to
  `<evidence>/api-shape-fs`. A second run with other settings overwrites the first.
- Use high ports and let the drivers refuse a port in use.

## Measurements (HISTORICAL)

| Date | Channel | Version | api revision | `/llms.txt` |
|---|---|---|---|---|
| 2026-12-06 | stable | 1.0.1 | 31 | 388,249 bytes, 134 methods |
| 2026-12-06 | preview | 1.0.2-preview.1 | 37 | 399,722 bytes, 135 methods |
| 2026-12-06 | snapshot | 1.0.2-snapshot.3035 | 37 | byte-identical to preview |
| 2026-12-10 | preview | 1.0.2-preview.2 | 37 | 399,722 bytes (byte-identical to 12-06) |
| 2026-12-10 | snapshot | 1.0.2-snapshot.3112 | 40 | 413,702 bytes, +1 method |
| 2026-12-11 | preview | 1.0.2-preview.3 | 41 | (not collected) |
| 2026-12-11 | snapshot | 1.0.2-snapshot.3133 | 41 | 413,702 bytes, identical to rev 40 except the revision string |
| 2026-12-12 | snapshot | 1.0.2-snapshot.3175 | 41 | 414,397 bytes; one `session.focus_direction` Notes paragraph refined |
| 2026-12-20 | preview | 1.1.0-preview.1 | 57 | 449,441 bytes, 142 methods |
| 2026-12-20 | snapshot | 1.1.0-snapshot.3539 | 57 | byte-identical to preview |

Stable has been 1.0.1 since 2026-12-03; Mac stable 2429 bundles it. Refresh the table before using
it as a baseline.

- 31 to 37: new method `com.superlogical.terminal.input`; `terminal.format` gained `area` and
  replaced `undoable` (bool) with `undoable_for_secs` (0 to 600); `block_created` and `block_closed`
  gained `creator_name`, `flavor`, `label`, `reason`; blocks gained `layer_id`; Tailscale gained
  `outbound`.
- 37 to 41: new `com.superlogical.audio` block creator (microphone and speaker) with
  `com.superlogical.audio.status` (revision 40); `server_status` gained `device_policy`; restart
  records gained `untrusted_reason` values and `program_path`; `session.focus_direction` prefers
  the block the caller focused last.
- 41 to 57: blocks gained `ui` (revision 47), `drag` and `drop` (revision 49), `availability`
  (revision 42) and `host` (revision 45); creators gained `plugin`, `availability`, `generation`;
  new events `block_availability_changed`, `block_creators_changed`, `plugins_changed`,
  `network_plugins_changed`; new methods `server.plugin_restart` (local socket only) and
  `com.superlogical.terminal.drop`; `server.status` gained `plugins`, `plugins_generation`,
  `network_plugins`, `device_policy.network_plugins` (revision 57); requests gained `forwarded_for`,
  responses `issued_tickets`, `data.connect` `channel_nonce` (revision 55).
- The snapshot channel raises the revision without a changelog entry. Diff preview and snapshot.
- What the server changes per negotiated revision is in `docs/native-core.md` and the #626
  evidence. Velo main has announced 37 since #624.

## Window conclusions (HISTORICAL)

- 2026-12-11: 3 new gaps (SSH jump host and proxy, Tailnet Lock guidance, win32-input-mode) landed
  as #887, #888, #889 and #901; released in 2.35.0.
- 2026-12-12: 0 new gaps. Five low items carried over.
- 2026-12-20: the five carried-over items had shipped in 2.37.0. Two gaps that matter: blocks of
  another creator with a terminal interface draw blank in Velo, and pairing links
  (`rex://pair`) are refused. 23 lines missing, 32 partial, 102 not applicable. No new program
  icons. Report: `~/yhzion/velo-campaign-629/research/rex-upstream-2026-12-20/REPORT.md`.
