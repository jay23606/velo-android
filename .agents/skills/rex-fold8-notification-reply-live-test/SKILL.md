---
name: rex-fold8-notification-reply-live-test
description: "Verify Velo pane notification text, Approve/Deny, Answer replies, Galaxy Watch buttons and background connection on a physical Fold8 (OSC 7501 test reports, notification Action reads, lock and watch traps)"
---

# Fold8 notification and reply live test (Velo)

Prerequisites: the Fold8 over Tailscale wireless ADB (run **Select the Fold8** in
`rex-fold8-android-live-verification` for the serial `S`; every command below uses `adb -s "$S"`)
and the `rex` CLI. The app is Velo, package `io.github.yhzion.velo`. The phone is the user's: do
not bring the app to the front or tap it yourself; ask the user to perform taps in order. A request
to test replies is not permission for you to press Answer, Approve or Deny. This test takes only
the sections it names from `rex-fold8-android-live-verification`; real-screen capture and typing
stay there and are not part of it.

## 1. Prove which build is installed

Use **Identify the installed APK** in `rex-fold8-android-live-verification` before and after each test. Require **Proven** for a specific change. For installed-app observations, report **Unknown** provenance when there is no reference artifact. Do not install to resolve it.

Use **Install a private build** only if explicitly requested. After an install, ask the user to open Velo once and return home to restart its background service and connection. Use only your own synthetic session for the following tests. Observe replies; never submit one on the user's behalf.

## 2. Sending test state reports (OSC 7501)

OSC 7501 format is `ESC ] 7501 ; key=value:key=value ESC \\`. The only pair separator is `:`; using
`;` makes the server drop the whole report. Send as a root record without `id`, like Claude Code and
Codex do.

```sh
b64() { printf %s "$1" | base64 -w0; }
printf '\033]7501;state=blocked:app=claude-code:kind=question:title=%s:msg=%s\033\\' "$(b64 '배포 점검')" "$(b64 'answer: 어느 브랜치를 배포할까요? (main · release/2.4 · hotfix)')"
```

- The Claude question choice format is `answer: <question> (A · B · C)`. Without that form, no reply
  buttons appear (`PaneReply.kt:83-101`).
- Use a `while read` loop for the producer script and start it with
  `rex new <label> --keep-open -- /tmp/producer.sh`. Send reports with
  `rex send -s <label> question` + `rex send-key -s <label> enter`.
- Sending blocked→blocked for the same record does not post a notification again. Always send
  `working` first and blocked 4 seconds later (a 1-second gap was missed before).
- Check state with `rex block call -s <label> program_status`.
- When done, switch to `working` and `rex kill <label>`. Do not kill sessions that are not yours.

## 3. Reading notifications and buttons

Samsung `dumpsys notification` does not show the Action list. Find the key, then use
`cmd notification get`:

```sh
k=$(adb -s "$S" shell cmd notification list | tr -d '\r' | grep '^0|io.github.yhzion.velo|0|' | grep -v Aggregate | head -1)
adb -s "$S" shell "cmd notification get '$k'" | grep -E 'android\.(title|text)=|\] "|EXTENSIONS'
```

- `actions={ [0] "Answer" ... }` are phone buttons;
  `android.wearable.EXTENSIONS=Bundle(... actions=[...])` are watch-only buttons. Count watch
  buttons by the number of `Notification$Action@` occurrences on that line.
- If Velo is in front (`dumpsys activity activities | grep -m1 topResumedActivity`), it deliberately
  does not post status notifications. Confirm the phone is on the home screen before testing.
- Badge count: pane notification `number=1`, service notification 0.
- Pane notification IDs are `PaneAlertKind.ordinal`: blocked 0, error 1, done 2, working 3,
  terminal 4 (`PaneAlertStore.kt`). Lines tagged `Aggregate` in `cmd notification list` are group
  summaries; exclude them.
- Wearable extender buttons come from `PaneNotifications.kt:262-269`; the measured watch rationale
  is in `PaneReply.kt:67-73`.

## 4. Whether the button was pressed and what happened

`PaneReplyService` is not exported, so the shell cannot press it
(`Requires permission not exported`, `app/src/main/AndroidManifest.xml`). Run a watch job while the
user taps.

- Press: `am_foreground_service_start ... PaneReplyService` in `logcat -b events`. Filter old
  events by time with `awk '$2 > "HH:MM:SS"'`; capture `start=$(date +%T)` when the watch starts and
  look after it.
- Write: `journalctl --user` for `node=velo` (current Velo client labels are `velo`, `velo-5`, …;
  the hello names the client Velo per `docs/native-core.md:562`): `terminal.program_status` followed
  by `terminal.write`.
- Terminal input: have the producer print `received <input>` and inspect bytes with
  `rex capture -s <label> | od -c`. A single digit (`1`) waits for Enter, so flush with
  `rex send-key -s <label> enter` (this adds an empty `received` line).
- Notification result: `notification_enqueue` twice ("Sending" → result), and on success a
  `notification_cancel ... 19` (timeout) 4 seconds later (`REPLIED_DISMISS_MS = 4_000L` in
  `PaneNotifications.kt:403`, applied via `setTimeoutAfter` at line 227).
- Cancel reason 10 + `com.samsung.wearable.watch7plugin` means the watch dismissed the notification,
  not that it answered. Distinguish cancels of id 3 (pane_working) from id 0 (pane_blocked).
- HISTORICAL measured keys (2026-11-21, still cited in `PaneReply.kt`): Claude choice = one number;
  Claude free answer = `choices+1` then the text + `\r` (Korean UTF-8 works); Claude approval = `1`.
  Current code mapping: `PaneReply.kt:248-251`.

## 5. Lock and watch

- Lock state: `dumpsys trust | grep -oE 'deviceLocked=[0-9]|strongAuthRequired=0x[0-9a-f]+'`.
- Turning the screen off with the side button does not lock for 5 minutes
  (`lock_screen_lock_after_timeout=300000`, `deviceLocked=0`, AOD `mState=DOZE`).
- Lockdown locks immediately (`deviceLocked=1`, `strongAuthRequired=0x20`), but Samsung does not
  send notifications to the watch during Lockdown. "Locked phone + watch approval" therefore cannot
  happen (the user confirmed this).
- Opening a watch notification can unlock the phone (`finishUserUnlocking`, `keyguardGoingAway`).
  Compare approval time and unlock time in the events log.
- Galaxy Watch does not show RemoteInput `setChoices` chips. Watch choices are attached as one
  `NotificationCompat.WearableExtender().addActions(...)` button per choice
  (`PaneNotifications.kt:262-269`). HISTORICAL measurement: the watch showed `main`, `release/2.4`,
  `hotfix` buttons and tapping `main` delivered only `1`. If `WearableExtender` has any Action, the
  watch shows only that list while the phone keeps normal `actions`.
- There is no separate Samsung notification SDK. Wear OS Galaxy Watch uses the standard bridge, and
  the bridge notification's PendingIntent runs on the phone.

## 6. Background connection

```sh
pid=$(adb -s "$S" shell pidof io.github.yhzion.velo)
adb -s "$S" shell dumpsys activity processes | awk -v p="$pid" '/ProcessRecord\{/ {cur=($0 ~ p":io.github.yhzion.velo")} cur && /isFrozen|curProcState=/'
adb -s "$S" shell dumpsys activity services io.github.yhzion.velo | grep isForeground
```

- HISTORICAL: before the background service, the process became `isFrozen=true` off-screen and the
  server showed `connection lost`. After adding the service, it stayed `isFrozen=false` with the
  connection kept for 11 minutes.
- `rex client list`'s "Nm ago" may be the client ID creation time. Check real connection timing via
  request timestamps in `journalctl --user` for `node=velo`. Current client labels are Velo (for
  example `Velo 2.0.0`), not "Rex Fold".
- `killDueToPackageUpdate` indicates an install. Discard evidence that spans the update.

Stop at the test report. A test does not authorize a PR or merge. For a separately requested PR, follow **Issue-driven flow** and **Change gate** in `velo-android-local-gates-and-pr`.
