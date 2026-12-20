---
name: velo-android-release-apk-on-emulator
description: Verify Velo release APK behavior (R8, resource shrinking, useLegacyPackaging) on the x86_64 API 37 Fold8 emulator when the release filters only arm64-v8a.
x-omp-provenance:
  generator: manage_skill
  created: 2026-12-01T13:43:27.302Z
  updated: 2026-12-01T13:43:27.302Z
  sessions:
    - 01a230e8-a7a9-7697-a1a3-04dfdcc2469e
  projects:
    - ~/yhzion/velo-android
---

# Verify the release APK on the x86_64 emulator (velo-android)

Release-only behavior (R8, resource shrinking, `useLegacyPackaging`, etc.) is checked by installing a release APK on the emulator. The `velo-fold` AVD is x86_64 API 37, while the release build filters only `arm64-v8a` (`app/build.gradle.kts`), so installing it unchanged fails with `INSTALL_FAILED_NO_MATCHING_ABIS`. The APK built below is a local x86_64 test build signed with the debug key: it is never distributed, tagged or published.

## Procedure

1. Put an init script outside the repository (e.g. `/tmp/<init>.gradle`):
   ```groovy
   allprojects { pluginManager.withPlugin('com.android.application') { android.defaultConfig.ndk.abiFilters.add('x86_64') } }
   ```
2. Build the x86_64 core from the worktree being verified and place it in that worktree's `app/build/zig/jniLibs/x86_64/libvelocore.so`:
   ```bash
   cd <worktree>/native && ANDROID_HOME=$HOME/Android/Sdk ~/.local/bin/zig build \
     -Doptimize=ReleaseFast -Dtarget=x86_64-linux-android.30 \
     --cache-dir /tmp/velo-zig-cache --prefix /tmp/velo-zig-x86 --prefix-lib-dir .
   mkdir -p <worktree>/app/build/zig/jniLibs/x86_64
   cp /tmp/velo-zig-x86/libvelocore.so <worktree>/app/build/zig/jniLibs/x86_64/
   ```
   Takes about 100 s. Output is `/tmp/velo-zig-x86/libvelocore.so` (not under `lib/`). `libtailscale.so` for x86_64 can be copied from the main checkout's `app/build/tailscale/jniLibs/x86_64/` (its C API is stable). If arm64 libs exist under `app/build/*/jniLibs/arm64-v8a`, place them too.
3. Build and sign from the worktree root with all release signing credentials unset. Use private paths for the init script and test APK:
   ```bash
   ANDROID_HOME=$HOME/Android/Sdk JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 gradle --offline --console=plain \
     -I /tmp/<init>.gradle :app:assembleRelease -x zigCore -x tailscale
   $HOME/Android/Sdk/build-tools/36.0.0/apksigner sign --ks ~/.android/debug.keystore --ks-pass pass:android \
     --ks-key-alias androiddebugkey --out /tmp/<name>.apk app/build/outputs/apk/release/app-release-unsigned.apk
   ```
4. For shared `velo-fold`, use only the lock, service launch and teardown in **Emulator smoke** in `velo-android-release`. Take the lock first. The launch serial is `SERIAL`; confirm it with **Target serial** in `rex-android-emulator-ab-capture`. Do not use the release workflow's debug build.
5. Pass the local signed test `APK` and `PACKAGE=io.github.yhzion.velo` to **Successful install** in `rex-android-emulator-ab-capture`. Require `primaryCpuAbi=x86_64` and the expected version. Stop on a signer conflict; never erase an existing install.
6. When the test needs a session, use an isolated loopback server, e.g. `HOME=/tmp/<h> rex --autostart=false server run --listen http://127.0.0.1:18080 --allow-anonymous --state-dir /tmp/<s> --restore=false`. Scope the temporary HOME to each command, including `rex -S http://127.0.0.1:18080 --autostart=false new <label> -c /tmp --keep-open --json`. Use `adb -s "$SERIAL" reverse --no-rebind tcp:18080 tcp:18080` only if free.
7. Exercise the release-only behavior and use **Fresh capture** in `rex-android-emulator-ab-capture` for evidence. On every exit remove your mapping, stop your server and follow the shared AVD teardown. This is not verification of the published arm64 APK.

## Known traps

- HISTORICAL (2026-12-01): a failed install left a previous debug build visible and led to a retracted verification claim. Check the installed artifact before trusting the screen. Keep log and app data intact.
- A stale x86_64 `libvelocore.so` from the shared checkout can lack JNI methods the current Kotlin calls (e.g. `KeySoundNative.audible`), crashing at startup with `UnsatisfiedLinkError`.
- Using the main checkout's `.zig-cache` can fail with `failed to spawn configure script … FileNotFound`; use a separate `--cache-dir`.
- The AVD has 0 cameras. Since #433 was fixed in 2.23.0, the pairing screen checks `FEATURE_CAMERA_ANY` before opening the scanner and `QrScanner` catches the failure, falling back to address entry. Do not attribute that fallback to a change.
- Notification permission: pressing Allow may leave `dumpsys notification` at `importance=NONE`. Only when authorized, record the prior state, run `adb -s "$SERIAL" shell pm grant io.github.yhzion.velo android.permission.POST_NOTIFICATIONS`, bring the app to the foreground, press HOME and restore the permission afterward. Compare the notification resource ID to `aapt2 dump resources "$APK"` without retaining private notification text. The background service notification is wanted when `(stayConnected (default true) || forwards > 0) && !foreground && remotes > 0` (`BackgroundConnection.wanted`).
- Panel notification sounds are not a channel: the app plays `R.raw.activity_*` through MediaPlayer. Trigger is the OSC 7501 report.
