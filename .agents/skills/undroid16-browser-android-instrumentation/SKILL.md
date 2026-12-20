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
    - ~/yhzion/velo-android
---

# Running Velo APKs and instrumentation in Undroid 16

Use for Velo's debug and androidTest APK pair, eight instrumentation classes and API 37 comparison. For an authorized run, take the verified Android 16 arm64 guest and shell from **Procedure B: Undroid guest and bridge** in `velo-browser-android-test-runtimes`. An adb bridge is optional. A runtime recommendation alone does not authorize installation.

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

## Install the pair

Install the debug app first, then its matching androidTest APK. For adb, set `TARGET` to the verified `GUEST` (or `CONTROL` for the API 37 comparison) and set `APP_APK` and `TEST_APK` to that target's artifacts. Run `adb -s "$TARGET" install -r -t "$APP_APK"` and then `adb -s "$TARGET" install -r -t "$TEST_APK"`. Without a bridge, use the Undroid guest installer for each APK.

Require success for both and verify `pm list instrumentation` on that target shows the expected components targeting `io.github.yhzion.velo`. Stop on a signing conflict or incomplete pair. A previous installation or checkpoint is not proof.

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

Run each manifest component separately in the guest shell. These are custom instrumentations, not JUnit classes: use `am instrument -w` without `-e class`. For example:

```text
am instrument -w io.github.yhzion.velo.test/io.github.yhzion.velo.KeyBarEditorInstrumentation
```

Allow about 420 seconds per browser shell call. Record the output per class. Require the class's `passed` message in the result bundle (`shortcut` for HomeShortcut, `wire` for KeySoundWire, otherwise `stream`). When raw codes are shown, `Activity.RESULT_OK` is `INSTRUMENTATION_CODE: -1` and `RESULT_CANCELED` is `0`. A zero shell exit is not a pass. Treat `FAILED`, an exception, a crash or cancellation as failure and missing or truncated output as inconclusive.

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

1. For an authorized control, follow the **Lock** instructions under **Emulator smoke** in `velo-android-release`, not the release workflow. Use a free console/adb port pair and launch your own read-only `velo-fold` instance (API 37.0 Google APIs x86_64, 2076x2152@390 in the historical run):

```sh
"$HOME/Android/Sdk/emulator/emulator" -avd velo-fold -read-only -port "$PORT" \
  -no-window -no-audio -no-boot-anim -no-snapshot -no-metrics -gpu swiftshader_indirect
```

   Set `CONTROL` to the newly added emulator serial. Confirm the AVD, completed boot and API 37 before installation. Never reuse another session's emulator.
2. Build the x86_64 variant with `:app:assembleDebug :app:assembleDebugAndroidTest -x zigCore_arm64_v8a -x tailscale_arm64_v8a`.
3. Use **Install the pair** with the newly built x86_64 APKs and the confirmed control serial instead of the guest. Run the same failing component, for example:

```sh
adb -s "$CONTROL" shell am instrument -w io.github.yhzion.velo.test/io.github.yhzion.velo.KeyBarEditorInstrumentation
```

4. HISTORICAL 2026-12-09 result: on API 37 the test **passed in 14.2 s** with `T4 live regions: [1:Tab, position 5 of 12]`, while Undroid 16 failed 3/3 with `T4 live regions: []`. That attributed the KeyBarEditor failure to an Android 16/redroid accessibility behavior difference, not an API 37 product regression. Re-run on current HEAD before relying on the attribution.

## Cleanup

- Stop only your control emulator with `adb -s "$CONTROL" emu kill` and release your lock on every exit.
- Preserve the evidence. Remove your scratch APK copies and the temporary worktree only when clean and unused (`git worktree remove <worktree>`).
- Follow the exit step of **Procedure B: Undroid guest and bridge** in `velo-browser-android-test-runtimes`.
