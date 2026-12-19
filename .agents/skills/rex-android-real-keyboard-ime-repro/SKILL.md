---
name: rex-android-real-keyboard-ime-repro
description: "Reproduce real-keyboard input bugs in Velo (io.github.yhzion.velo) — duplicated or lost Korean jamo, sticky-modifier Ctrl+C typing plain c, IME Send button state — using current JVM and device instrumentation plus measured keyboard notes"
---

# Reproducing real-keyboard input bugs in Velo

Current repository: `~/yhzion/velo-android`, package `io.github.yhzion.velo` (`io.github.yhzion.velo/.MainActivity`). The predecessor repository's byte-level emulator rig (`dev/emulator/voice-test`, `dev/emulator/build-test-apk.sh`, `dev/emulator/e2e-local.py`, the VoiceCheck app `io.rexdesk.voicetest/.VoiceCheck` with `compose-latin`/`finish`/`repeat` ops, and e2e case `voice.sticky-compose`) does not exist in this checkout; `dev/` contains only `public-secrets-howto.md` and `release-runtime.init.gradle`. Use the current tests and instrumentation below.

## Current regression coverage

JVM tests (`app/src/test/java/io/github/yhzion/velo/ui/`):

- `TerminalCompositionTest.kt` — composition commit/finish behavior and the Samsung Keyboard take-back of the character before the cursor (#282).
- `TerminalEditorStreamTest.kt` — a real `TerminalEditor` on a plain view driven with the calls keyboards make (#18): Latin that composes nothing reaches the remote as typed, and other keys as before.
- `HardwareKeyboardTest.kt`, `KeyboardReplayTest.kt`, `ImeInsetsTest.kt`, `TerminalKeyboardTest.kt` — related keyboard, replay and IME-inset coverage.

Run them through the normal JVM gate documented in `velo-android-local-gates-and-pr`; counts come from `app/build/test-results/testDebugUnitTest/*.xml`.

Instrumentation (`app/src/androidTest/java/io/github/yhzion/velo/`):

- `ui/TerminalEditorInstrumentation.kt` — the default `testInstrumentationRunner` (`app/build.gradle.kts`: `testInstrumentationRunner = "io.github.yhzion.velo.ui.TerminalEditorInstrumentation"`). It exercises the platform `Editable` and `BaseInputConnection` paths, dictation, notification return, kept editors, composing/preedit/replacement calls, `exerciseArmedComposition()` (armed Ctrl with composed ASCII `c`/`x`/`z`, jamo `ㅊ`→Ctrl+C, Shift-alone behavior, Samsung take-back of a digit), and `exerciseModifierLockReplay()`.
- `ui/ModifierLockImeReplay.kt` — replays Gboard Korean (`gboardKorean`) and Samsung composing (`samsungComposing`) `InputConnection` calls against a real `TerminalInputView` with a `HostConnection` override that captures writes. It needs no keyboard install or network, checks identical writes for `Bar.Absent`, `Bar.Idle`, `Bar.LockedThenReleased` and both `keyboardButtonOnly` values, uses its own `modifier-lock-ime-replay` preferences and deletes them afterwards.
- `ImeRoomInstrumentation.kt` — emulator test for full-height IME inset room (#325); its KDoc gives the command `adb shell am instrument -w io.github.yhzion.velo.test/io.github.yhzion.velo.ImeRoomInstrumentation`.
- `app/src/androidTest/AndroidManifest.xml` lists the additional instrumentation classes and their `am instrument` commands; after installing the debug and androidTest APKs, `adb shell pm list instrumentation | grep io.github.yhzion.velo` gives the exact runner component on the device.

## Emulator and KVM on this host (verified 2026-12-19)

- KVM is installed and usable: `/dev/kvm` exists, the user is in group `kvm`, and `$HOME/Android/Sdk/emulator/emulator -accel-check` prints `accel: 0` with `KVM (version 12) is installed and usable.` The emulator binary is not on PATH: `$HOME/Android/Sdk/emulator/emulator`. The old claim that the host lacks KVM permission and must boot in a container via `launch-linux.sh` is obsolete; `dev/emulator/launch-linux.sh` no longer exists.
- System image: `$HOME/Android/Sdk/system-images/android-37.0/google_apis/x86_64` is installed. Use the `google_apis` image; HISTORICAL 2026-11-21: a `google_apis_playstore` image left adb `unauthorized`.
- AVDs under `~/.android/avd` include `velo-fold` (the Fold8 target) and others. Pass `-s "$SERIAL"` when more than one device is attached.

## Which keyboards run on the emulator (HISTORICAL measured 2026-11-21)

| Keyboard | Runs on the emulator? | Reason |
| --- | --- | --- |
| Gboard | Yes | Built into the `google_apis` x86_64 image (17.x) |
| Samsung Keyboard | No | Crashes with `NoClassDefFoundError: android/os/SemSystemProperties` |
| Typeless | No | arm64-only native code; the service calls `System.exit` immediately |

Samsung Keyboard and Typeless can only be checked on the Fold8 by the user. Typeless behavior can be analyzed statically from its APK (see below).

## Composition behavior per keyboard (HISTORICAL measured 2026-11-21/22)

- AOSP LatinIME (the old `Rex_E2E_*` AVDs) commits every letter directly (no dictionaries behind its suggestion toggles), so it cannot reproduce a composing-keyboard bug; its "Auto-correction" toggles being ON proves nothing.
- Gboard English (fresh emulator, no account) also commits directly. Its settings screen is behind a Google login wall, so autocorrect cannot be enabled there.
- Gboard Korean always composes (`setComposingText` per jamo) — the only real composing layout reachable on the emulator.
- For a Latin composing/predicting keyboard, drive the current instrumentation instead of installing the removed VoiceCheck app: `ModifierLockImeReplay` replays composing calls and `TerminalEditorInstrumentation.exerciseArmedComposition()` covers a composed ASCII letter with Ctrl armed.

## Byte-exact checks

- The old end-to-end byte rig (loopback rex server plus TLS relay via `dev/emulator/e2e-local.py`, pushed CA cert, `adb reverse tcp:443`, `run-as io.rexdesk.fold` seeding `shared_prefs/rexfold.xml` with `debugFencePrefix`, remotes and session) is gone with the predecessor repo. Do not copy those commands.
- Current instrumentation verifies what the app actually sends: `ModifierLockImeReplay` records `HostConnection.sendText`/`key` calls through an override; JVM tests assert the text/finish/key sequence.
- The app's default shared preferences store is `velo` (`AppController.PREFS = "velo"`, file `shared_prefs/velo.xml`; `AppColorScheme` also uses store `velo`). `debugFencePrefix` is read only when the app is debuggable (`AppController.kt:260`); inspect or debug a debug build with `adb -s "$SERIAL" shell run-as io.github.yhzion.velo ...`.
- Expect these bytes for sticky-modifier checks: `03` = Ctrl+C, `18` = Ctrl+X, `07` = Ctrl+G, `00` = Ctrl+Space, `1b 5b 5a` = Shift+Tab (backtab); UTF-8 jamo bytes indicate a flushed composition. The key-bar Ctrl button lights when armed (pixel-diff that button region to prove arm/consume).

## Gboard emulator notes (HISTORICAL 2026-11-21/22; re-measure if the AVD changes)

- With the old foldable AVD config the app drew on **display 2** (1248x1972): tap with `input -d 2 tap X Y`; capture with `screencap -d <full-id> -p /sdcard/s.png` where `<full-id>` is the long number from `dumpsys SurfaceFlinger --display-id` (short ids 0/1/2 failed). `exec-out screencap` returned corrupt PNGs; pull from `/sdcard`.
- Keyboard calibration: vision readings of the pane hallucinate terminal text (a new invented prompt every time). Locate IME keys only by tap-probe plus byte feedback or pixel-diff hit detection; locate the app's key-bar buttons by tapping candidates and diffing that button's region (the bar moves when the IME height changes).
- `settings put secure show_ime_with_hard_keyboard 1` or the IME never lays out a full frame (`mInputShown=true` with a zero/80px window).
- Switching Gboard's subtype (space long-press → `한국어`) once killed touch delivery to the IME until the app was force-stopped and relaunched; expect one recovery cycle after a language switch.

## Recording the IME call order

- Add a temporary `Log.d` to every override in `TerminalEditor` (`setComposingText`, `commitText`, `finishComposingText`, `getTextBeforeCursor`, `sendKeyEvent`, `deleteSurroundingText`/`delete`, and the `updateSelection` callback) in `app/src/main/java/io/github/yhzion/velo/ui/TerminalEditor.kt`.
- Type quickly in a single `adb -s "$SERIAL" shell "input ...; input ..."` call. Compare the `REMOTE` lines that reach the remote.
- Before committing, remove the trace and any debug activity.

## Lessons measured (HISTORICAL 2026-11-21/22)

- Gboard drops a Korean composition and restarts from its last jamo if it receives `updateSelection` during `setComposingText`, whether the cursor moved forward or backward (`가→ㅏ`). Never report a cursor change while a composition is in progress.
- Gboard holds a whole Korean word as preedit until space or a symbol. Any `inputType` gives the same result: `TYPE_NULL` and `VISIBLE_PASSWORD` send key events or Latin letters instead. Showing text as it is typed needs preedit rendering. (The old repo's issue number for this is unrelated in `yhzion/velo-android`.)
- Typeless (2.13.0) reads `getTextBeforeCursor(1000, 0)` on each `onUpdateSelection` and passes it to JavaScript as `onTextDidChange`; that value decides whether its Send button is enabled. To trace it: extract the dex from `base.apk`, disassemble with `~/Android/Sdk/build-tools/36.0.0/dexdump -d`, and read `KeyboardRNService.x()` and `LS5/t.q()`. (Version may have changed.)
- Sticky-modifier paths (measured 2026-11-22; the fix was in predecessor repo v2.5.4 / commit `ee2e542`, neither of which exists in this repo's history — HISTORICAL): direct commits and Korean jamo converted to control bytes, but a composing Latin keyboard bypassed the armed modifier because the armed-key mapping was jamo-only. In current code the mapping is `armedLatinKey` in `ui/TerminalComposition.kt` (`armedJamoKey` is gone): one composed ASCII letter takes its key with Ctrl/Alt armed, Shift alone still leaves the letter as text. Current coverage: `TerminalEditorInstrumentation.exerciseArmedComposition`, `ModifierLockImeReplay`, `TerminalCompositionTest`, `TerminalEditorStreamTest`.

## Cleanup

- Stop only the emulator you started: `adb -s "$SERIAL" emu kill`.
- Undo on-device state you created: reset the IME back (for example `adb -s "$SERIAL" shell ime reset`), uninstall test/debug APKs if the AVD did not have them, remove any pushed CA certificate or `adb reverse --remove tcp:443`, and run `adb -s "$SERIAL" shell settings delete secure show_ime_with_hard_keyboard` if you set it.
- Delete pulled APKs, screenshots and scratch state directories you created.
