---
name: velo-program-icon-emulator-smoke
description: "Verify Velo Android program icons in a real, isolated foldable emulator: exact merged APK, real Rex foreground-program identities, five-pane unread stack, monochrome pixels, and bundled artwork notices."
x-omp-provenance:
  generator: manage_skill
  created: 2026-12-16T03:43:13.861Z
  updated: 2026-12-16T03:43:13.861Z
  sessions:
    - 01a27ce1-c810-715b-a1fb-e475006c453a
  projects:
    - ~/yhzion/velo-android
---

# Velo program-icon smoke on an isolated emulator

Use for live sidebar, caption icon or artwork checks, not publication. Keep the private AVD and Rex fixture below; borrow only the named evidence checks from `rex-android-emulator-ab-capture`, never a shared AVD launch. Proven on PR #1052 / issue #1053, Android API 37 x86_64, 390 dpi.

1. Build `:app:assembleDebug` (including both native tasks) in a detached worktree of the exact target SHA. Preserve the APK and evidence outside the removable worktree. Run `python3 .github/scripts/verify-apk-notices.py "$APK" "$SHA"` for packaged assets.
2. Clone **only** `config.ini` from a compatible AVD into a private `ANDROID_AVD_HOME`. Make a matching `<new-name>.ini` with `path=` pointing to the scratch `.avd` directory and `target=` to the installed image. Give the config a distinct `AvdId` and `avd.ini.displayname`. Do not copy user data or snapshots. Launch headless with `-no-window -no-snapshot -no-audio -gpu swiftshader_indirect` on a free console/ADB port pair. Apply **Target serial** before any install or input. Only on this disposable device, use `cmd uimode night yes` and `wm dismiss-keyguard` as needed.
3. Apply **Successful install** with `PACKAGE=io.github.yhzion.velo` and the preserved `APK`. Require an exact installed `base.apk` hash match before relying on the screen.
   Start a private Rex server on `http://127.0.0.1:PORT` with separate HOME/config/state, `--autostart=false`, `--restore=false` and `--allow-anonymous` **only on loopback**. Use explicit `rex -S http://127.0.0.1:PORT` for every fixture command with `REX_URL`, `REX_BLOCK`, `REX_SESSION` and `REX_CLIENT` unset. Use `adb -s "$SERIAL" reverse --no-rebind tcp:PORT tcp:PORT` and pair by address as in **Instrumentation verification and device screenshots** in `velo-android-local-gates-and-pr`.
4. For deterministic foreground identities, compile one tiny native executable that prints its `argv[0]` basename, flushes stdout, then blocks in `for (;;) pause();`. Hard-link it under recognized command names (`antigravity`, `vim`, `htop`, `pnpm`, `proton-pass`, `neovim`). Launch each link directly with `rex new` / `rex split` / `rex window new --shell=none -- /absolute/path/to/link`; use `--focus=false` on splits and the control tab. A shell wrapper that `exec`s `sleep` makes Rex report `sleep` and exercises the wrong icon. Confirm IDs with `rex block call -s SESSION -b BLOCK process` (its output is already JSON; this command did not take `--json`). Inspect `.windows[].layers[].layout` for `block_id` leaves to verify five panes in the main tab and one in the control tab.
5. Dock Sidebar to show the row and pane caption in one frame. For the selected five-pane row, long-press → **Mark as Unread**. Use **Fresh capture** for the `5 panes`/`Unread` semantics and the rendered count and badge. For color or geometry, sample unobstructed background pixels and the face (not the taller stack box). At 390 dpi, 30/18 dp faces measured 73/44 px on the default medium UI. Switch **Settings → Appearance → Show colored icons → Never**; closing settings may clear the unread state, so re-mark it before matched captures. Compare RGB channel spread **inside** the mark, excluding badge and text. Report samples, not a whole-catalog verdict.
6. In **Settings → About → Open source licenses → Program and Tailscale logos**, actually open a changed artwork entry and Tailscale’s nine-dot entry; verify rendered credit/source and redistribution text, not only that the list opens. Retain the evidence and check the emulator crash buffer for Velo. Remove the reverse mapping and stop only the disposable AVD and Rex services, then remove their scratch data. This does not install to a user device or authorize tagging or publication.
