---
name: velo-android-isolated-jvm-microbench
description: "Run a throwaway JVM microbenchmark on velo-android pure-Kotlin paths (state decode, row derivation) from an isolated git archive copy under /tmp without touching the shared checkout, with the measured pitfalls and 2026-12-21 baseline numbers"
x-omp-provenance:
  generator: learn
  created: 2026-12-20T16:24:33.318Z
  updated: 2026-12-20T16:24:33.318Z
  sessions:
    - 01a29422-c181-7370-804b-6ed426bf980d
  projects:
    - /home/feel_so_good/yhzion/velo-android
---

# Running a velo-android JVM microbenchmark from an isolated copy

Use this to measure the cost of pure Kotlin paths (state decode, row derivation, etc.) without touching the shared checkout. Paths involving Compose, hwui, or JNI cannot be measured on the desktop JVM, so use the device measurements in docs/perf.md.

## Procedure

1. Copy only the sources with `git archive <HEAD> | tar -x -C /tmp/<task>/src` (about 74 MB, no git metadata).
2. `local.properties` is not tracked, so write `sdk.dir=/home/feel_so_good/Android/Sdk` directly into the copy. `gradlew` and `gradle/wrapper` are not tracked either, so use the installed `gradle` (9.6.0).
3. Put the test file in `app/src/test/java/...`. `internal` declarations are visible as-is from the test source set. Run it as plain JUnit4 without Robolectric annotations.
4. `gradle --no-daemon --no-scan --console=plain :app:testDebugUnitTest --tests '<class>' -x zigCore -x tailscale`. App compilation comes from the local build cache: about 80 s on the first run, about 30 s on re-runs.
5. Write results to both `println` and `/tmp/<task>/result.txt`.
6. When done, delete `src/` (about 420 MB including build outputs) and keep only the result file and test source.

## Pitfalls (measured 2026-12-21)

- Do not put setup work inside the timed section. Creating a new `StateAccumulator` inside the loop and taking a full snapshot first makes the scalar patch numbers come out about twice the full decode.
- The `edit` tool formatted right after writing and once duplicated a line. Check the changed lines once before building.
- A function with memoization (`StateMemo`) recomputes per state instance. On each iteration create a new state with `base.copy()` and measure, then subtract the `copy()` cost separately.
- Data class equality is unexpectedly fast when both sides share the same list instance (`base == base.copy()` 110 ns). Compare two copies with equal content but different instances, as the real path does.
- The repository has no basis for converting desktop (EPYC 9334, JDK 17) numbers to the phone. Mark conversion factors as estimates.

## 2026-12-21 baseline values (HEAD 1b63b27, ns/op)

| Measurement | 50 tabs | 200 tabs | 600 tabs |
|---|---|---|---|
| sessions group patch decode | 122,505 | 474,185 | 1,407,204 |
| full snapshot decode | 186,234 | 574,516 | 1,536,910 |
| full derivation of `sessionGroups()` rows | 158,512 | 584,920 | 1,722,909 |
| `observeActivity()` | 53,921 | 170,728 | 483,716 |
| `steady()` copy | 2,108 | 6,488 | 17,257 |

`Instant.parse(ISO instant)` 713, `String.singleLine()` 90-character title 1,467, `ownTabLabel` regex 92.
