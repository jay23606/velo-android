---
name: velo-ui-design-consultation-dispatch
description: "Get UI design proposals (placement, icons, interaction) for a Velo screen from a read-only fixed-model reviewer briefed with FidelityCaptureTest captures of the current state."
x-omp-provenance:
  generator: manage_skill
  created: 2026-12-13T06:57:49.115Z
  updated: 2026-12-13T06:57:49.115Z
  sessions:
    - 01a26e25-dc47-76e3-bf34-2921a47d1761
  projects:
    - /home/feel_so_good/yhzion/velo-android
---

# Velo UI design consultation dispatch loop

Procedure for "where and how should we put X in this UI?" design questions in `yhzion/velo-android`, without a device: capture the current state with `FidelityCaptureTest` and dispatch a read-only reviewer agent with a precise brief. This skill owns the review dispatch and briefing; `docs/fidelity.md` and `velo-mockup-vs-compose-visual-gap-compare` own the full capture comparison workflow.

## 1. Capture the current state (no device, ~90 s)

Draw registered `FidelityScenes` names (for example `sidebar-fold`, `sidebar-activity`, `settings-updates`) as-is without modifying the repository.

```sh
ANDROID_HOME=$HOME/Android/Sdk gradle --no-daemon :app:testDebugUnitTest \
  -x zigCore -x tailscale --tests io.github.yhzion.velo.fidelity.FidelityCaptureTest \
  -Pvelo.fidelity.out=<temp-output-dir> -Pvelo.fidelity.screens=<scene1>[,<scene2>]
```

- With only `screens` and no plan file, it writes the three device sizes (bar 393 dp, Fold8 closed 475 dp, open 821 dp) as `<screen>@<device>.png` plus a tagged-box JSON for each.
- Scene registry: `app/src/test/java/io/github/yhzion/velo/fidelity/FidelityScenes.kt` merges `StartSplashScenes`, `WorkspaceScenes`, `SettingsScenes`, `SidebarOrderScenes`, `RailMarkScenes`, and `KeyBarScenes`.
- Captures run on Robolectric SDK 34 at density 2.625; see `docs/fidelity.md`.

## 2. Dispatch the fixed-model reviewer

- Use an active read-only agent confirmed with `omp agent list`, for example `bunker-fast-scout` (pinned to `opencodex/datamaker/bunker-flash-h100x8`). Do not use archived definitions such as `velo-opus-reviewer` under `~/.omp/agent/agents-archive-20261213/`. Confirm the active agent and pinned model with `omp agent list`; if you need another model, define a current agent under `.omp/agents/` instead of reviving an archived one.
- Dispatch one agent through the task tool with a `tasks` array (omitting it raises "Missing tasks"). `bunker-fast-scout` may write only to the findings file path its task names, so give it a writable path (for example `/tmp/<topic>.md`) or ask for the full proposal in its final message.
- The brief must include: settled facts with `file:line` evidence, absolute paths to the three-width screenshots, evidence files to read (implementation files, existing icon drawables `ic_toolbar_*`, token docs), required outputs (N proposals each, icons as SVG paths, accessibility names, interaction specs, pattern comparison), Korean output, and "do not edit code or docs".
- The reviewer's computed geometry (dp) is usually trustworthy, but require it to distinguish capture JSON values from code-derived values. Force unverifiable items to remain `[INFERENCE]`.

## 3. Present to the user

- Position comparison table plus SVG diagrams: position candidates in one diagram (no scripts or external references; `currentColor`/`var(--*)` colors only), icon candidates side by side in one figure (render `#FFF` as `currentColor`).
- Save the full proposal text to `/tmp/<topic>.md` and link the path once.
- State the recommendation and get user confirmation before handing off to implementation. Keep `[INFERENCE]` items visible in the summary.
