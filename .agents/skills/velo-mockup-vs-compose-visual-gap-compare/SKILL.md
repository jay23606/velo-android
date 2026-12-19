---
name: velo-mockup-vs-compose-visual-gap-compare
description: "Compare an external HTML design mockup against the real velo-android Compose render at the same scale to judge visual drift. Uses FidelityCaptureTest with -Pvelo.fidelity.plan for unmodified As-Is captures, GPU Chromium for the mockup, PIL comparison sheets, and measured length/image-limit traps."
x-omp-provenance:
  generator: manage_skill
  created: 2026-12-12T06:55:29.213Z
  updated: 2026-12-12T06:55:29.213Z
  sessions:
    - 01a26882-1af3-7143-ad29-f41b36d3a71e
  projects:
    - /home/feel_so_good/yhzion/velo-android
---

# Visual gap comparison: design mockup vs. real Compose render (velo-android)

Before adopting an externally produced HTML design mockup, render the actual velo-android Compose screen at the same scale side by side and judge where the mockup drifts from the existing design system. Do not modify repository files. Measured 2026-12-12 on the Velo settings restructure mockup (Opus 5.5).

## Judgement principles

- Adopt from the mockup what is information architecture and interaction design: subpage split, search, confirmation dialogs, touch targets, contrast.
- Colors, radii, spacing, sidebar width, header shape, and group cards keep the existing Compose canon: `app/src/main/java/io/github/yhzion/velo/ui/theme/Tokens.kt`, `Metrics.kt`, `Controls.kt` in the same folder, and `ui/SettingsScreen.kt`. Models that make the mockup follow token values still change layout (one row vs. two), fills, and header shapes.
- Judge only after viewing the captured images yourself. A script log or spec sentence alone is not evidence of "renders correctly".
- Report only measured lengths. The mockup's own height model and canvas height are not measurements.

## 1. As-Is: real Compose capture

The existing `app/src/test/java/io/github/yhzion/velo/fidelity/FidelityCaptureTest.kt` renders scenes (`*Scenes.kt`) with Robolectric NATIVE graphics. Narrow the screens with `-Pvelo.fidelity.plan` (or `-Pvelo.fidelity.screens`, a comma-separated screen id list; both forwarded by `app/build.gradle.kts`).

Plan file:

```json
{"captures":[{"screen":"settings-home","device":"closed","w":475,"h":751}]}
```

- `screen` is a scene id from `FidelityScenes` (`FidelityScenes.kt` composes `StartSplashScenes`, `WorkspaceScenes`, `SettingsScenes`, `SidebarOrderScenes`, `RailMarkScenes`, `KeyBarScenes`). Settings scenes in `SettingsScenes.kt`: `settings-home`, `settings-search`, `settings-interface` (Workspace; there is no `settings-appearance`), `settings-customize-tabs`, `settings-customize-panes`, `settings-rail-right`, `settings-rail-dynamic`, `settings-rail-menu`, `settings-rail-no-sensor`, `settings-terminal`, `settings-terminal-palette`, `settings-cursor`, `settings-font`, `settings-keyboard`, `settings-keybar`, `settings-macros`, `settings-keyfeel`, `settings-tap-gestures`, `settings-keyboard-one-row`, `settings-typing-sound`, `settings-typing-vibrate`, `settings-typing-mute`, `settings-typing-paused`, `settings-typing-sounds-off`, `settings-typing-off`, `settings-notif`, `settings-alerts`, `settings-alert-types`, `settings-remote-details`, `settings-remotes`, `settings-add-remote`, `settings-tailscale`, `settings-tailscale-cant-connect`, `settings-ssh`, `settings-about`, `settings-updates`, `settings-licenses`, `settings-license`.
- `device` is a free string used only in the filename. Output is `<screen>@<device>.png` and `.json` (dp boxes of tagged nodes); density is 2.625 (420dpi).
- Useful tags: `settings-sheet`, `settings-nav-column`, `settings-header`, `settings-nav-<id>`, `settings-nav-<id>-icon`, `settings-page-title`, `settings-back`.

Command:

```bash
ANDROID_HOME="$HOME/Android/Sdk" JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 \
  gradle --offline --console=plain :app:testDebugUnitTest \
  --tests 'io.github.yhzion.velo.fidelity.FidelityCaptureTest' \
  -Pvelo.fidelity.out=<output dir> -Pvelo.fidelity.plan=<plan file>
```

Current device constants in `FidelityPlan.kt:16`: `Devices = linkedMapOf("bar" to (393 to 894), "closed" to (475 to 751), "open" to (821 to 1088))` — LG Velvet bar phone, Fold8 closed, Fold8 open. `Metrics.kt:217` sets the settings sheet width to `medium(820f)` (820 of 1088; the canvas fills the unfolded Fold8's 805). To capture a full scrolling page, use the same width with a larger `h` (e.g. 2100, 2900).

## 2. To-Be: mockup capture

Serve the mockup with `python3 -m http.server <port> --bind 0.0.0.0 --directory <dir>` (start it as a session service with the bash tool's `name`). Capture with GPU Chromium:

```js
import { createRequire } from 'module';
import { playwrightGpuLaunchOptions } from '/home/feel_so_good/.config/playwright-gpu.mjs';
const { chromium } = createRequire('/home/feel_so_good/package.json')('playwright-core');
const browser = await chromium.launch(playwrightGpuLaunchOptions());   // do not pass executablePath
const context = await browser.newContext({ viewport: { width: 1280, height: 1000 }, deviceScaleFactor: 2 });
```

- `playwright-core` resolves from `/home/feel_so_good/node_modules` via `/home/feel_so_good/package.json` (verified with `node -e` and `createRequire`). Do not use `/home/feel_so_good/tmp/pw-nav/`: that directory is empty.
- Drive the mockup through its state functions in `page.evaluate` (`go('<page id>')`, `setView('folded')`). Read page ids from the mockup's JS (`pageMeta`, `BODY`, search index). Screenshot only the device frame element (`.phone`) with `el.screenshot()`.
- Record `getComputedStyle` and `scrollHeight`/`clientHeight` metrics — sidebar width, background color, font sizes, full page length — into `metrics.json`. Compare numbers against the Compose `.json`. Mockup CSS px equal dp.

## 3. Comparison sheet and verdict table

- Same-screen comparison: resize each panel to the same height with PIL `resize` (LANCZOS). Add a header with label and one-line description. Left As-Is (red), right To-Be (blue), new screens (green).
- Scrolling-length comparison: give every panel the same width (393dp), then draw a 680dp viewport line. Height is the dp length.
- Verdict table columns: number, sheet, As-Is, To-Be, verdict, implementation basis. Verdict vocabulary: adopted, partially adopted, rejected (mockup drift), rejected (mockup defect).

## Measured traps

- The first Gradle run also compiles up to `compileDebugKotlin` and can exceed 300s; the second run took 116s for 20 screens. Give a 600s timeout.
- On a large canvas, the deepest node's bottom in `.json` equals the canvas height (`fillMaxSize` container), not the content length. Read content length from the last row's testTag box (`*-row`) bottom. If the last group's bottom border is cut, increase `h` and capture again.
- The mockup's height model differs from actual `scrollHeight`: measured 2026-12-12, model 548-612dp vs. render 580-814dp. Always measure `scrollHeight`.
- Hard-coding `executablePath` to a `chromium-1234` path fails when the executable is absent; `playwrightGpuLaunchOptions()` sets it.
- If eval `browser.open` fails with `Timed out waiting for CDP endpoint http://127.0.0.1:9222`, use the Playwright script above.
- A wrong page id (`alerts` vs `alerttypes`) silently captures a different page. Open the image after capture and check the title.
- When `read` returns `[1 image omitted: provider image limit]` for an image, the read succeeded but the image is hidden. Reading many images at once triggers it; reading one or two later displays them. Verify the image actually appeared before writing a verdict, and re-read omitted ones.
- Glass blur is not drawn in Compose captures; layout, sizes, and colors are intact.

## HISTORICAL: 2026-12-12 measured baseline

This is a dated snapshot of the 2026-12-12 Compose canon vs. the Opus HTML mockup; some values (notably the open-sheet canvas size) have since been superseded — current device constants are in `FidelityPlan.kt:16` and `Metrics.kt:217`.

| Item | Real Compose (2026-12-12) | Opus HTML mockup |
|---|---|---|
| Group card | no fill, 1dp `#2B2C30` border, radius 12dp, rows min 60dp one line | `#15171D` fill, `#383C42` border, 16px, two-line rows 98.8dp |
| Closed home | bordered card per category (radius 16dp, 8dp gap) | 6 categories in one `#15171D` card |
| Open sidebar | 237dp, one-line title, pill radius 30dp, icon 32dp, 1dp dividers under header and at sidebar end | 268px, two-line summary, 14px, 36px, no dividers |
| Subpage header | accent text `< Appearance` and `pageTitle` title | circular back button and 18px title |
| Group title | sentence-case 13sp Medium | uppercase with letter spacing |
| On-switch knob | white | dark |
| Key feel | `Volume` 3-stop segment, 6-row radio with subtitles, 7-key `Try it` | 0-100% slider and shortened segment; `Backspace` overlaps `Enter` |
| Terminal Font | `Text style` menu, `Monospaced / All fonts`, live preview, check mark | radio buttons only |
| Notification types | per-type status color dot, two rows notification/sound | no dot, three rows |
| Open sheet | 900x760 canvas at x=40, y=8, 820x744dp (superseded: current `open` device is 821x1088, sheet width 820dp) | 820x700 |
| Header height | closed home 72dp, closed page 64dp | 60px |
