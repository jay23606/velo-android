---
name: undroid16-browser-android-instrumentation
description: "Use when running Velo debug and androidTest APKs with the eight instrumentation classes in Undroid 16 (unkernel Android 16), attributing KeyBarEditor failures against an API 37 emulator, and checking instrumentation package names and emulator paths."
x-omp-provenance:
  generator: manage_skill
  created: 2026-12-09T00:46:42.080Z
  updated: 2026-12-09T03:51:08.829Z
  sessions:
    - 01a25815-cc86-74db-ac1d-39f36ceb6611
  projects:
    - /home/feel_so_good/yhzion/velo-android
---

# Running Velo APKs and instrumentation in Undroid 16

This skill owns the Velo-specific execution lane: building debug and androidTest APKs, running the eight instrumentation classes on Undroid 16 (Albermonte/undroid, unkernel-based Android 16), and attributing failures with an API 37 emulator comparison. Runtime selection, browser automation, `window.undroid`, and the current self-hosting setup are owned by `velo-browser-android-test-runtimes`; follow that skill to stand up the runtime instead of duplicating its setup here.

The original 2026-12-09 spike checkout is no longer present on this host, so facts tied to that lane are marked HISTORICAL below. Current host facts verified 2026-12-19: Node 26, pnpm 11, adb 37; the Android emulator binary is `$HOME/Android/Sdk/emulator/emulator` (not on `PATH`). The 2026-12-09 Undroid guest environment was Android 16/SDK 36, arm64-v8a, 1080x2400@420, 4 CPUs, 2048 MiB guest (HISTORICAL lane specification; behavior was not re-tested).

## Build the latest APK from origin/main

Use an isolated worktree so peer edits or a slow shared checkout do not leak into the build.

1. `git fetch origin main` then `git worktree add --detach ~/yhzion/velo-wt/undroid-instr origin/main`.
2. Copy `native/.zig-cache` and `native/zig-pkg` from the main checkout (both exist and are large; copying avoids a slow first build).
3. androidTest compilation is fixed since issue #839 / PR #840: `.github/workflows/pr-check-android.yml` compiles `:app:compileDebugAndroidTestKotlin -x zigCore -x tailscale`. No local source patch is needed.
4. Build with:

```sh
ANDROID_HOME=$HOME/Android/Sdk JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 \
  gradle --offline --console=plain :app:assembleDebug :app:assembleDebugAndroidTest \
  -x zigCore_x86_64 -x tailscale_x86_64
```

   Excluding the x86_64 native tasks leaves AndroidX x86_64 libraries but omits `velocore` and `tailscale` x86_64, which the Undroid arm64 guest does not need.
5. Verify the two APKs exist, `app/src/androidTest/AndroidManifest.xml` lists 8 `<instrumentation>` entries, and both APKs share the debug certificate SHA-256. HISTORICAL 2026-12-09 result (VERSION 2.32.0): debug APK 129.9 MB, test APK 362 KB; sizes and version code differ on current HEAD.

## Instrumentation commands and judgment

The instrumentation package is `io.github.yhzion.velo.test`. Seven classes live in `io.github.yhzion.velo`:

- `GlyphRasterizerInstrumentation`
- `HomeShortcutInstrumentation`
- `ImeRoomInstrumentation`
- `InsetsReaderInstrumentation`
- `KeyBarEditorInstrumentation`
- `KeySoundStreamInstrumentation`
- `KeySoundWireInstrumentation`

`TerminalEditorInstrumentation` lives in `io.github.yhzion.velo.ui`, so its component is `io.github.yhzion.velo.test/io.github.yhzion.velo.ui.TerminalEditorInstrumentation`. Do not use a single template package for all eight classes.

Once the Undroid runtime is running and both APKs are installed (per `velo-browser-android-test-runtimes`), run each class through the guest root shell with `am instrument -w`, for example:

```text
am instrument -w io.github.yhzion.velo.test/io.github.yhzion.velo.KeyBarEditorInstrumentation
```

Use a timeout around 420 s for the browser shell call. Judgment vocabulary: `passed` / `INSTRUMENTATION_CODE: 0` means pass; `FAILED`, `IllegalStateException`, or `Process crashed` means failure. `am instrument -w` can exit 0 while its body reports failure, so read the output, not only the exit code.

### HISTORICAL 2026-12-09 results (VERSION 2.32.0, boot and install included, about 3 min 49 s)

| Class | Time | Result |
|---|---:|---|
| InsetsReader | 14.2 s | Pass |
| ImeRoom | 11.1 s | Pass |
| HomeShortcut | 3.2 s | Pass |
| KeySoundWire | 6.3 s | Pass |
| TerminalEditor | 11.3 s | Pass |
| KeySoundStream | 7.3 s | Pass (44.1 kHz, 1 xrun) |
| KeyBarEditor | 81.4 s | Fail (3/3 runs with `T4 live regions: []`); attributed below via API 37 comparison |
| GlyphRasterizer | 4.2 s | Fail (`cascadia-code: reference drew too little`, font environment) |

## API 37 comparison (KeyBarEditor attribution)

Use this to separate a product regression from a runtime difference.

1. Launch the existing `velo-fold` AVD (API 37.0 Google APIs x86_64, 2076x2152@390) read-only using the absolute emulator path (it is not on `PATH`):

```sh
$HOME/Android/Sdk/emulator/emulator -avd velo-fold -read-only -port 5570 \
  -no-window -no-audio -no-boot-anim -no-snapshot -no-metrics -gpu swiftshader_indirect
```

   Do not touch other sessions' AVDs or running emulators (historical examples: `Velo_Fold8_Base_API37`, `velo-campaign-629/...`, `emulator-5562`).
2. Build the x86_64 variant with `:app:assembleDebug :app:assembleDebugAndroidTest -x zigCore_arm64_v8a -x tailscale_arm64_v8a`.
3. Install the debug APK (`app/build/outputs/apk/debug/app-debug.apk`), install the androidTest APK produced by `:app:assembleDebugAndroidTest` the same way, then run the failing class:

```sh
adb -s emulator-5570 install -r -t app/build/outputs/apk/debug/app-debug.apk
adb -s emulator-5570 shell am instrument -w io.github.yhzion.velo.test/io.github.yhzion.velo.KeyBarEditorInstrumentation
```

4. HISTORICAL 2026-12-09 result: on API 37 the test **passed in 14.2 s** with `T4 live regions: [1:Tab, position 5 of 12]`, while Undroid 16 failed 3/3 with `T4 live regions: []`. That attributed the KeyBarEditor failure to an Android 16/redroid accessibility behavior difference, not an API 37 product regression. Re-run on current HEAD before relying on the attribution.

## Undroid server, browser, and adb bridge

Current server and browser setup belong to `velo-browser-android-test-runtimes`. The old 2026-12-09 spike checkout and its evidence directories are no longer present; do not use those paths as current instructions. HISTORICAL observations from that lane (not re-tested): the browser bridge used fixed ports 47555/47556; `adb shell` took tens of seconds and `adb install` did not finish within five minutes, so use the guest root shell for data commands instead of the adb bridge; changing bridge ports invalidated the token stored in `localStorage`, so keep fixed ports or clear the `undroid.computer` entry with `addInitScript`.

## Cleanup

- Stop the emulator you started: `adb -s emulator-5570 emu kill` (only if you launched it).
- Remove the temporary worktree: `git worktree remove --force <worktree>` and `git worktree prune`.
- Remove any APK copies you placed in scratch transfer directories.
- For runtime/server cleanup, follow `velo-browser-android-test-runtimes`.
