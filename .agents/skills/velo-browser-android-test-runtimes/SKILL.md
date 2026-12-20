---
name: velo-browser-android-test-runtimes
description: "Evaluate or use browser-based Android runtimes (unkernel: wasmdroid.dev Android 17, Undroid 16 Android 16) to test the Velo Android app: runtime comparison, wasmdroid install/network/automation facts, limits, and measured verdicts."
x-omp-provenance:
  generator: learn
  created: 2026-12-09T00:07:33.003Z
  updated: 2026-12-09T00:07:33.003Z
  sessions:
    - 01a25815-cc86-74db-ac1d-39f36ceb6611
  projects:
    - ~/yhzion/velo-android
---

# Testing Velo in browser-based Android runtimes (unkernel family)

Velo (`~/yhzion/velo-android`) release is arm64-v8a only; debug adds x86_64; minSdk 30, target/compileSdk 37/37.1. Native libraries are `libvelocore.so` (Zig, baseline CPU, no crypto extensions) and `libtailscale.so` (Go tsnet). The 8 instrumentation classes under `app/src/androidTest/` are compiled by CI (`:app:compileDebugAndroidTestKotlin`) but not executed there (CI runs Robolectric unit tests and Zig only).

## Verdict summary

- **wasmdroid.dev**: LineageOS-based Android 17 (API 37). Fits manual smoke tests of the arm64 release APK. No adb; single-finger input; installed apps persist only if saved with "Save my phone" (otherwise gone on reload); root `Terminal` shell UI is available; default Finland relay is capped at 3 MB/s and a private self-run relay has no speed cap.
- **Undroid 16 (undroid.run, Albermonte/undroid)**: redroid Android 16 + microG on the same unkernel base. Exposes `window.undroid`, a real adb bridge, `/data` checkpoints in OPFS, and simple self-hosting. First choice for automation spikes; the detailed build/install/instrumentation procedure lives in `undroid16-browser-android-instrumentation`.
- Neither replaces Fold8 postures, multi-touch, Korean IME, audio, haptics, camera, or real performance (fps/latency/memory).

## wasmdroid facts (site bundle inspected 2026-12-19)

- Install: the page's `#apkfile` file input or drag onto the screen. Internally runs as root: `cmd package install -g -S <size>`, then `cmd activity start-activity -W` to auto-open. One install at a time.
- Accepted inputs: single `.apk` built for 64-bit ARM phones (arm64-v8a) or apps with no native code; app bundles `.apks` (from SAI or bundletool), `.xapk` (with its game data), and `.apkm` install only the 64-bit ARM parts. `.aab` and several separate files (for example `base.apk` plus `split_*.apk`) are unsupported, as are Play-services dependencies, Vulkan/GLES newer than 3.0, camera/GPS/calls/SMS, and 32-bit-only apps.
- Persistence: an installed app stays only if you save the phone with "Save my phone"; otherwise it is gone when the page reloads. Restart Android returns to the last save or a fresh phone. A saved phone can be downloaded and loaded in another browser. Without saving, reinstall the APK every run (release about 40 MB, debug about 151 MB).
- Input: one finger only; no pinch or multi-touch. Right-click is Back, wheel scrolls, keyboard uses evdev after canvas focus.
- Automation: no adb. The public UI now has a root `Terminal` ("A root shell in your phone: look around inside Android and run commands."). The page exposes `globalThis.vm` and guest root `kwtty` (rc `service kwtty /usr/bin/kwbox tty serve`) for `vm.exec` / `vm.spawn`. The official API is still a PR #4 proposal.
- Network: default traffic goes through wasmdroid's relay in Finland, up to 3 MB/s per visitor; DNS, QUIC, and UDP traffic go through it too when the relay allows UDP. A private relay you run on your computer or server has no speed cap (`Internet` settings); its address field accepts a `ws://` relay such as `ws://127.0.0.1:6001/` or a `wss://` relay such as `wss://relay.example.com/`. A custom `?wisp=` URL is accepted only over `ws`/`wss` when its host matches the page host or is loopback (`localhost`, `127.0.0.1`, `[::1]`).
- Performance (HISTORICAL measurement, 2026-12-09): 7-Zip LZMA 780 MIPS, native x86-64 5,800, qemu-aarch64 1,943; FP and AdvSIMD are interpreted even inside JIT. Chrome peak memory: boot 4.7–4.8 GB, restore 5.9–6.7 GB, Save 8.8 GB. Guest RAM is fixed at 2 GiB.
- Access barriers: Turnstile, 12-hour cookie, free Worker daily quota, one tab at a time, and unpinned snapshot sets (`lineage/v10`, with `/lineage/v10/<api>/sets.json` present; checked 2026-12-19).

## Procedure A: wasmdroid manual smoke test

1. Open `https://wasmdroid.dev/` in a Chrome/Edge with GPU WebGL2. JSPI is required (`WebAssembly.Suspending` is present; verified on host Chrome 159). SwiftShader software WebGL2 is refused by the site (issue #2).
2. Pass the captcha and the 0.6–1.2 GB download, then press Start.
3. Drag the release APK onto the screen or use Install APK. Wait for `Installed and opened: <pkg>`.
4. Capture the screen from the `#fb` canvas (720x1280 2D). Manually inspect the screen, permissions, and notification shade.
5. Reload to discard state (changes since a save are lost). Report the result as an API 37 arm64 smoke test; do not report performance numbers.

## Procedure B: Undroid guest and bridge

For runtime selection alone, stop at **Verdict summary**. For an authorized run, use a dedicated Undroid 16 instance. It runs Android 16, not API 37. Do not infer product failures from its font or audio environment alone.

1. Wait for `window.undroid` and `wait_ready`. Check the guest SDK and ABI with `getprop ro.build.version.sdk` and `getprop ro.product.cpu.abi` in its shell. Pass the verified guest and shell to the caller. Stop if the target cannot be identified.
2. The browser API offers `install_apk` (upload to `#agent-upload`, pass `uploadId`), `launch`, `tap`, `ui_tree`, `screenshot`, `shell`, `logcat` and `crashes`. `/data` persists in OPFS; `checkpoint_save` and `checkpoint_restore` reuse installed state via a cold boot. Do not overwrite saved state. Return to the caller for any installation or test.
3. **Optional adb bridge:** when needed, use `npx @undroid-run/bridge` and pair via the Computer row in Settings. Use the reported loopback adb address as `GUEST`, run `adb connect "$GUEST"`, and verify the same guest with `adb -s "$GUEST" shell getprop ro.build.version.sdk` and its ABI. Never target an unqualified adb device. Keep pairing codes private.
4. On exit disconnect only a connection you created (`adb disconnect "$GUEST"`), stop only your own bridge and server, and close only your test instance. Do not reset a shared guest.

HISTORICAL (2026-12-09): the spike used ports 47555/47556. Changing ports invalidated the stored pairing; re-pair rather than clearing someone else's `undroid.computer` token. The in-process `startBridge()` hung, `adb shell` took tens of seconds and `adb install` stalled for over five minutes. The browser guest shell was preferable for data commands. Earlier API timings: `screenshot` about 20 ms, root `shell` about 0.2 s, `ui_tree` 3–5 s. These are not app benchmarks.

## Procedure C: Rex tailnet access experiment

- In default settings, Rex's 100.x addresses, LAN, and port 7297 are blocked. Public 443 wss works directly.
- Candidate 1: check whether Velo's embedded tsnet reaches Running via DERP (TCP 443) without UDP. `outboundInterfaces()`'s UDP connect succeeds in the guest kernel.
- Candidate 2: run a Wisp server on a tailnet PC and point `?wisp=ws://127.0.0.1:<port>` (allowed by the code's loopback rule) to see whether Rex on 7297 is reachable through that PC's network.
- Both are unmeasured. Do not claim "Rex is reachable" until measured.

## Measurements this runtime must not produce

fps/jank, input latency, memory (PSS/LMK), battery/thermal, audio latency, GPU driver quirks, fold/landscape. unkernel uses CLIENT compositing + virgl + WebGL2, and input is a single browser pointer finger.

## Pitfalls

- eval `browser.open` on this workstation fails without a CDP endpoint. Run through the ego bridge or Playwright Chromium with GPU flags.
- wasmdroid installs with `-g`, so runtime permissions are granted automatically; permission-prompt UI is unverified.
- Public wasmdroid has no version pinning (`lineage/v10` snapshots); it is not reproducible. CI must use self-hosting only.
- The APK is read in the browser as stdin and not uploaded to the server, but the hosted site's internet passes through the Finland Wisp proxy, so destinations and plaintext content are visible.
- Velo core is built without crypto extensions because of #337. JIT is unlikely to emit unsupported instructions, but SVE, FP16, and RCPC are not in the supported list.
