---
name: velo-android-ci-ui-test-stall-attribution
description: "Use when velo-android CI or a release run fails in the JVM unit tests, to classify a shared-host stall (AppNotIdleException, ComposeTimeoutException, a test stretched to ~300 s) against a test defect from the runner's JUnit report, and to know that stall-retry.sh reruns a stalled class once more by itself since #853."
x-omp-provenance:
  generator: manage_skill
  created: 2026-12-09T16:41:10.311Z
  updated: 2026-12-10T01:51:07.555Z
  sessions:
    - 01a25b23-89da-7280-8454-8be169c98f0c
  projects:
    - /home/feel_so_good/yhzion/velo-android
---

# velo-android: UI unit-test red from a host stall, or from a test defect

Use when a velo-android CI run is red in the JVM unit tests (the `unit-test` job of `pr-check-android.yml`, or the `Run Android unit tests and resolve release dependencies before signing` step of `release.yml`). Classify the failure first: a stall of the shared host or a defect in a test. They look alike in the job list and need different work. For general pre-existing red attribution, see the global `preexisting-test-red-attribution` skill; this skill owns the Velo CI stall specifics.

## First: read the exception from the runner's report

The console log names the test and the exception class only. The stack is in the runner's JUnit XML under `<runner>/_work/velo-android/velo-android/app/build/test-results/testDebugUnitTest/`. Runner directories on this host are `/home/feel_so_good/actions-runner-velo`, `/home/feel_so_good/actions-runner-velo-2`, and `/home/feel_so_good/actions-runner-velo-release` (list with `ls -d ~/actions-runner-velo*`).

| What the report shows | Class | Work |
|---|---|---|
| One or two tests near 300 s or near 190 s, others normal; `AppNotIdleException` (did not get idle after 1 attempts in 60 SECONDS) or `ComposeTimeoutException` (after 8000 ms) | Host stall | Wait for a calm host and rerun the failed jobs (#849). No test change. |
| A test of normal length with another exception, such as `ConcurrentModificationException` | Test defect | Fix the test (#850 made three stand-in lists `CopyOnWriteArrayList`). |
| A test of normal length with any other failure | Test defect or the runner's fixture | Read the stack; fix what it names. |

Since #853 (2026-12-10), both workflows run their unit tests through `.github/scripts/stall-retry.sh` (threshold `STALL_RETRY_SECONDS`, default 60 s). On a failed command it reads the JUnit XML: a failed test that ran that long or more is treated as stalled. If every failed test either ran at least the threshold or belongs to a class that had a stalled test, the classes that had a stalled test run once more with `--tests <class>`; the other tests of those classes run with them because they may have failed in the stall's wake. The first report is kept in `app/build/test-results/testDebugUnitTest-first-run`. The `::warning::` line names the **count** of classes and the threshold, not the class names, for example:

`::warning::1 class failed by a stall of the shared host: a test ran 60 s or more. It runs once more (#852).`

The failed test lines follow on plain stdout as `  <class>.<test> failed after <N> s`. If any failed test ran under the threshold outside a stalled class, it is treated as a code failure and nothing runs again. The command's exit status is returned in every case. So a stall in CI heals itself once; a manual rerun on a calm host is for a stall that recurs in that second run, or for a stall beside a failure of the code.

## Signature of a host stall

- One or two tests take about 300 s and about 190 s where they take 10–20 s in a passing run. Every other test keeps its normal time.
- The test is different in each run. HISTORICAL 2026-12-09 examples: `PaneNotificationGateOpenTest`, `TailnetConnectionWiringTest`, `TailnetControlPathTest`.

## Evidence of a stall, read-only, no builds

1. For each `TEST-*.xml` in the runner's report folder, take the suite `timestamp`, sum the suite `time`, and list the slowest `testcase` elements.
2. Compare runs that overlapped in time. When two runners' reports show the same stretched durations at the same minutes (HISTORICAL 2026-12-09: 308.1 s against 306.6 s, then 188.8 s against 199.7 s, both from 15:33 UTC), the cause is the host, since the two JVMs share only the host.
3. Compare the sum of the suite times. A passing full run is about 505–560 s. When the excess of a failing run equals its one slow test, the rest of the run was normal.
4. Read the runner's own log, `<runner>/_diag/Worker_<date>-<time>-utc.log`. Its lines come every 300 s. When they keep their schedule through the slow minutes, the runner process ran and only the test JVM stood still.
5. Read the host as soon as possible: `free -g`, swap activity from two readings of `pswpin` and `pswpout` in `/proc/vmstat`, and the read rate of each process from two readings of `/proc/<pid>/io` three seconds apart. HISTORICAL 2026-12-09: 80 minutes after the stalls, swap was full, `MemAvailable` was 9–27 GiB of 215 GiB, and `llama-cli` and `llama-quantize` processes read 190–760 MB/s each from the one disk. A measurement taken after the event is marked as inference in the issue.
6. Map run IDs to runners with `gh run list --repo yhzion/velo-android --json databaseId,createdAt,headBranch,workflowName` and `git -C <runner work folder> log -1`.

## Do not spend time on these

- Do not run the failing classes alone to reproduce a stall. HISTORICAL 2026-12-09: eight local runs passed, with the JVM under a 30% CPU quota and paused and resumed every 20 s. The stall went with the storm of other sessions.
- Do not rewrite tests or their budgets for a stall. `compose.waitUntil` and Compose's idling budget are real time (`System.nanoTime`, `System.currentTimeMillis`) while Robolectric's clock is virtual, so no budget survives a stall of minutes.
- Do not rerun a failing test by hand before reading its exception: a failure of the code ends the run again, and `stall-retry.sh` has already given a stall its one rerun.

## Retry on a calm host, when the automation is not enough

Never start a release or a full test run when `MemAvailable` is below 25 GiB: the kernel may kill another session's work. Wait for calm with a loop that samples every 45 s and needs two calm samples in a row:

| Measure | Calm when |
|---|---|
| `pswpin` plus `pswpout`, pages per second | below 500 |
| `MemAvailable` | above 35 GiB |
| Busiest reader, from `/proc/<pid>/io` deltas over 3 s | below 100 MB/s |

Then run `gh run rerun <run id> --failed --repo yhzion/velo-android`. A rerun starts the failed job and the jobs that depend on it. When the rerun fails again with the stall exceptions, wait for calm and rerun once more. Any other failure is classified again and not retried by the loop.

Run the loop detached (`setsid nohup bash <script> > <log> 2>&1 &`), adopt it with `o2ctl services add <name> <pid>`, and end the turn with an async watcher that exits when the log holds `DONE` or `GIVEUP`.

Run one full suite at a time, and do no local Gradle build while a release runs its tests. A push to main and the pull request check after it start a minute apart and each runs the suite; rerun them one after the other.

## Traps

- `/proc/pressure/io` says nothing on this host. Its `some avg10` read 74% with no task in D state, the disk idle and nothing reading, so it is neither evidence of a storm nor a calm criterion.
- A class that shares static state between tests fails the rest of the class after one failure. `TailnetControlPathTest` showed eleven failures from one stalled test; the other ten failed at their first wait in 8–14 s.
- `TailnetConnectionWiringTest` has no Compose content, so each `compose.waitForIdle()` in it waits 2 s for a root that never comes. Its tests take 6–20 s for that reason, which is normal, not a stall.
- `Collections.synchronizedList` covers one call and not an iteration. A stand-in list that a worker adds to while the test calls `any`, `count`, `distinct`, or `toList` throws `ConcurrentModificationException` about once in many runs (#850). Declare such lists `CopyOnWriteArrayList`, as `FakeCore.kt` does.
- The runner units have no cgroup limits (CPU, memory and IO are `infinity`), so a limit is not the cause.
- A script that the unit test workflows run is an input of the unit tests: adding it to `pr-check-android.yml`'s paths requires the same entry in `readOutsideApp` of `app/build.gradle.kts`, or `UnitTestReadsOnPathsTest` fails the check (#590). `.github/scripts/stall-retry.sh` and `.github/workflows/pr-check-android.yml` are both tracked there. A change under `app/` alone makes the changelog check ask for an `## Unreleased` entry; a change users cannot see takes the `skip-changelog` label, which a rerun of the check does not see, because a rerun keeps the pull request's labels as they were: close and reopen the pull request, or push once more.
- Files under `/tmp` named `velo-*` belong to several sessions. Delete only the ones this session wrote, by time and name.
- With the line edit tool, rewrite a small throwaway script whole instead of patching lines by number: a wrong number replaced the `pass` of an `except` and the closing brace of a function on 2026-12-10.
