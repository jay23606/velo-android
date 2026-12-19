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
    - /home/feel_so_good/yhzion/velo-android
---

# Verify the release APK on the x86_64 emulator (velo-android)

Release-only behavior (R8, resource shrinking, `useLegacyPackaging`, etc.) is checked by installing a release APK on the emulator. The `velo-fold` AVD is x86_64 API 37, while the release build filters only `arm64-v8a` (`app/build.gradle.kts`), so installing it unchanged fails with `INSTALL_FAILED_NO_MATCHING_ABIS`.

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
3. Build and sign:
   ```bash
   ANDROID_HOME=$HOME/Android/Sdk JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 gradle --offline --console=plain \
     -I /tmp/<init>.gradle :app:assembleRelease -x zigCore -x tailscale
   $HOME/Android/Sdk/build-tools/36.0.0/apksigner sign --ks ~/.android/debug.keystore --ks-pass pass:android \
     --ks-key-alias androiddebugkey --out /tmp/<name>.apk app/build/outputs/apk/release/app-release-unsigned.apk
   ```
4. Emulator: use the current `velo-fold` launch procedure owned by `velo-android-direct-stable-release` §3. In short:
   - Start the AVD as a bash service (`name:`): `$HOME/Android/Sdk/emulator/emulator -avd velo-fold -no-window -no-snapshot-save -no-audio -no-boot-anim -gpu swiftshader_indirect` with `ready.log: "Boot completed"` (first boot about 80 s). A `nohup` job dies when the session jobs end.
   - Take the shared emulator lock with `bash ~/yhzion/velo-android-status-378/lock.sh take emulator <label>` and release it with `lock.sh release emulator <label>`.
   - Always pass `-s emulator-5554` to adb; a phone over Tailscale adb may also be attached.
   - The old `~/yhzion/rex-android-client/dev/emulator/launch-linux.sh` no longer exists (the repo is absent; only `~/backups/rex-android-client-20261208.bundle` remains). Do not use it.
   - Isolated Rex server: run in a subshell so `HOME` does not leak into later bash calls: `( HOME=/tmp/<h> rex --autostart=false server run --listen http://127.0.0.1:18080 --allow-anonymous --state-dir /tmp/<s> --restore=false & )`; session: `( HOME=/tmp/<h> rex -S http://127.0.0.1:18080 --autostart=false new <label> -c /tmp --keep-open --json )`; then `adb -s emulator-5554 reverse tcp:18080 tcp:18080`. Never `export HOME=`; the bash tool keeps environment across calls.
5. Read the install output, not just the screen. `adb -s emulator-5554 install -r` must end in `Success`; `adb -s emulator-5554 shell dumpsys package io.github.yhzion.velo` must show your `versionName` and `primaryCpuAbi=x86_64` before you trust any screenshot. When done, stop the emulator (`adb -s emulator-5554 emu kill`) and release the lock.

## Known traps

- HISTORICAL (2026-12-01): a pre-installed debug build (2.17.1, 11/29) was on the emulator, so a failed install left an old screen that looked like verification (a PR body was wrongly written and retracted). Habit: `pm clear` then `logcat -c` before testing.
- A stale x86_64 `libvelocore.so` from the shared checkout can lack JNI methods the current Kotlin calls (e.g. `KeySoundNative.audible`), crashing at startup with `UnsatisfiedLinkError`.
- Using the main checkout's `.zig-cache` can fail with `failed to spawn configure script … FileNotFound`; use a separate `--cache-dir`.
- The AVD has 0 cameras. Since #433 was fixed in 2.23.0, the pairing screen checks `FEATURE_CAMERA_ANY` before opening the scanner and `QrScanner` catches the failure, falling back to address entry. Do not attribute that fallback to a change.
- Notification permission: pressing Allow in the dialog may still leave `dumpsys notification` at `AppSettings … importance=NONE`. Run `adb shell pm grant io.github.yhzion.velo android.permission.POST_NOTIFICATIONS`, then bring the app to foreground and press HOME. Match notification icons from `dumpsys notification --noredact` (`icon=Icon(typ=RESOURCE pkg=io.github.yhzion.velo id=0x…)`) with `aapt2 dump resources <apk>`. The background service notification is wanted when `(stayConnected (default true) || forwards > 0) && !foreground && remotes > 0` (`BackgroundConnection.wanted`).
- Panel notification sounds are not a channel: the app plays `R.raw.activity_*` through MediaPlayer. Trigger is the OSC 7501 report.
