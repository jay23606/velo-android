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
    - ~/yhzion/velo-android
---

# Visual gap comparison: design mockup vs. real Compose render (velo-android)

Before adopting an externally produced HTML design mockup, render the actual velo-android Compose screen at the same scale side by side and judge where the mockup drifts from the existing design system. Do not modify repository files. Measured 2026-12-12 on the Velo settings restructure mockup (Opus 5.5).

## Judgement principles

- Adopt from the mockup what is information architecture and interaction design: subpage split, search, confirmation dialogs, touch targets, contrast.
- Colors, radii, spacing, sidebar width, header shape, and group cards keep the existing Compose canon: `app/src/main/java/io/github/yhzion/velo/ui/theme/Tokens.kt`, `Metrics.kt`, `Controls.kt` in the same folder, and `ui/SettingsScreen.kt`. Models that make the mockup follow token values still change layout (one row vs. two), fills, and header shapes.
- Judge only after viewing the captured images yourself. A script log or spec sentence alone is not evidence of "renders correctly".
- Report only measured lengths. The mockup's own height model and canvas height are not measurements.

## 1. As-Is: real Compose capture

For current-state captures only, use this section and return to the caller. Record the source revision, scene IDs and device dimensions. Use a fresh absolute output directory outside the checkout. Do not change tracked files or access a device.

The existing `app/src/test/java/io/github/yhzion/velo/fidelity/FidelityCaptureTest.kt` renders the scenes registered in `FidelityScenes.kt` (same folder, `*Scenes.kt`) with Robolectric NATIVE graphics, and only when Gradle gets `-Pvelo.fidelity.out` (the normal unit test run skips it). Narrow the screens with `-Pvelo.fidelity.plan` (or `-Pvelo.fidelity.screens`, a comma-separated screen id list; both forwarded by `app/build.gradle.kts`).

Plan file (each capture's device, width and height in dp):

```json
{"captures":[{"screen":"settings-home","device":"closed","w":475,"h":751}]}
```

- `screen` is a scene id from `FidelityScenes` (`FidelityScenes.kt` composes `StartSplashScenes`, `WorkspaceScenes`, `SettingsScenes`, `SidebarOrderScenes`, `RailMarkScenes`, `KeyBarScenes`). Settings scenes in `SettingsScenes.kt`: `settings-home`, `settings-search`, `settings-interface` (Workspace; there is no `settings-appearance`), `settings-customize-tabs`, `settings-customize-panes`, `settings-rail-right`, `settings-rail-dynamic`, `settings-rail-menu`, `settings-rail-no-sensor`, `settings-terminal`, `settings-terminal-palette`, `settings-cursor`, `settings-font`, `settings-keyboard`, `settings-keybar`, `settings-macros`, `settings-keyfeel`, `settings-tap-gestures`, `settings-keyboard-one-row`, `settings-typing-sound`, `settings-typing-vibrate`, `settings-typing-mute`, `settings-typing-paused`, `settings-typing-sounds-off`, `settings-typing-off`, `settings-notif`, `settings-alerts`, `settings-alert-types`, `settings-remote-details`, `settings-remotes`, `settings-add-remote`, `settings-tailscale`, `settings-tailscale-cant-connect`, `settings-ssh`, `settings-about`, `settings-updates`, `settings-licenses`, `settings-license`.
- `device` labels the output files. Use a unique screen/device pair for each size so a taller capture cannot overwrite the viewport.
- Useful tags: `settings-sheet`, `settings-nav-column`, `settings-header`, `settings-nav-<id>`, `settings-nav-<id>-icon`, `settings-page-title`, `settings-back`.

Choose **one** input. For custom dimensions set `PLAN` to the absolute path to the JSON above. For the three default sizes set `SCREENS` to a comma-separated list of registered IDs. Pass only the chosen selector and a fresh `OUT` to the same test:

```bash
selector="-Pvelo.fidelity.screens=${SCREENS:?Set the scene IDs}"  # screen list
# For a plan, replace the preceding line with: selector="-Pvelo.fidelity.plan=${PLAN:?Set the plan path}"
ANDROID_HOME="$HOME/Android/Sdk" JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 \
  gradle --offline --no-daemon --console=plain :app:testDebugUnitTest \
  -x zigCore -x tailscale --tests 'io.github.yhzion.velo.fidelity.FidelityCaptureTest' \
  "-Pvelo.fidelity.out=${OUT:?Set the output directory}" "$selector"
```

`FidelityPlan.kt` defines the default sizes in dp: `bar` 393×894, `closed` 475×751 and `open` 821×1088. Unregistered IDs are filtered out. Require a fresh `<screen>@<device>.png` and `.json` for **each** requested pair. Inspect the screen and verify its dimensions and density in the JSON (SDK 34, 420 dpi, 2.625 px/dp). Tagged boxes are unclipped and in dp; text and labels are optional. See `docs/fidelity.md`.

For scrolling content, keep the original viewport and use a separate plan entry with the same width and a larger `h` (e.g. 2100 or 2900) until the last group's bottom border is visible. Only a comparison continues to the mockup steps.

## 2. To-Be: mockup capture

Serve only the mockup directory on loopback with `python3 -m http.server <port> --bind 127.0.0.1 --directory <dir>` as a session service. Capture with GPU Chromium:

```js
import { createRequire } from 'module';
const { playwrightGpuLaunchOptions } = await import(`${process.env.HOME}/.config/playwright-gpu.mjs`);
const { chromium } = createRequire(`${process.env.HOME}/package.json`)('playwright-core');
const browser = await chromium.launch(playwrightGpuLaunchOptions());   // do not pass executablePath
const context = await browser.newContext({ viewport: { width: 1280, height: 1000 }, deviceScaleFactor: 2 });
```

- `playwright-core` resolves from `$HOME/node_modules` via `$HOME/package.json` (verified with `node -e` and `createRequire`). Do not use `$HOME/tmp/pw-nav/`: that directory is empty.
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
