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
    - ~/yhzion/velo-android
---

# Velo UI design consultation dispatch loop

Procedure for "where and how should we put X in this UI?" design questions in `yhzion/velo-android`, without a device: capture the current state with `FidelityCaptureTest` and dispatch a read-only reviewer agent with a precise brief. This skill owns the review dispatch and briefing; `docs/fidelity.md` and `velo-mockup-vs-compose-visual-gap-compare` own the full capture comparison workflow.

## 1. Capture the current state (no device)

Choose the registered scenes relevant to the question, e.g. `sidebar-fold`, `sidebar-activity` or `settings-updates`. Use the screen-list option in **1. As-Is: real Compose capture** of `velo-mockup-vs-compose-visual-gap-compare`. Bring back the PNG and tagged-box JSON for each of the three default widths, with the source revision. Continue with the brief below, not the mockup server or comparison verdict.

## 2. Dispatch the fixed-model reviewer

- Select one available read-only reviewer from the active agent catalog. Verify the model pin at dispatch time rather than relying on a historical assignment.
- Dispatch one task and ask for the complete proposal in the final message. The reviewer reads the supplied evidence only.
- The brief must include: settled facts with `file:line` evidence, absolute paths to the three-width screenshots, evidence files to read (implementation files, existing icon drawables `ic_toolbar_*`, token docs), required outputs (N proposals each, icons as SVG paths, accessibility names, interaction specs, pattern comparison), Korean output, and "do not edit code or docs".
- The reviewer's computed geometry (dp) is usually trustworthy, but require it to distinguish capture JSON values from code-derived values. Force unverifiable items to remain `[INFERENCE]`.

## 3. Present to the user

- Position comparison table plus SVG diagrams: position candidates in one diagram (no scripts or external references; `currentColor`/`var(--*)` colors only), icon candidates side by side in one figure (render `#FFF` as `currentColor`).
- Save the full proposal text to `/tmp/<topic>.md` and link the path once.
- State the recommendation and get user confirmation before handing off to implementation. Keep `[INFERENCE]` items visible in the summary.
