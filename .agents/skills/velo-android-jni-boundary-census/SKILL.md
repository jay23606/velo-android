---
name: velo-android-jni-boundary-census
description: "Read-only census of the Kotlin external fun ↔ Zig export ↔ libvelocore.so ↔ vendored libtailscale C export boundary in velo-android, including bidirectional set differences, version script seals, dlopen tables, unrun Go tests, and the external velo-web wasm consumer mismatch"
x-omp-provenance:
  generator: learn
  created: 2026-12-13T03:14:53.165Z
  updated: 2026-12-13T03:14:53.165Z
  sessions:
    - ec66cf5f-ee5e-4cbe-91fa-8acabf3daa28
  projects:
    - /home/feel_so_good/yhzion/velo-android
---

# Velo JNI boundary census

Read-only. Record exact symbol names and file:line evidence. The shared checkout's working tree and HEAD move often, so record `git rev-parse HEAD` at the start and end.

## 1. Extract both surfaces

- Kotlin: parse `app/src/main` for `package`, the preceding `object|class`, and `external fun` to form `Java_<pkg>_<Class>_<name>`. KDoc `[name]` links are not references. Check debug and androidTest externals separately.
- Zig: `rg 'export fn (Java_|velo_)' native/src` (exclude `zig-pkg` and `zig-out`). At HEAD `e44ea35e` (2026-12-19; audit baseline `bad0927c` had the same counts), the baseline is `jni.zig` 197 + `jni_rail.zig` 10 = **207** `Java_`/`velo_` exports, plus the only non-JNI export `JNI_OnLoad` at `jni.zig:276` (`jni.zig` has 198 `export fn` total). Counts drift; re-measure before treating the difference as a finding.
- Third set: `nm -D --defined-only native/zig-out/lib/libvelocore.so | grep '^.*Java_io_github'`. This is the aarch64 `.so` built by Gradle `zigCore` and is the final evidence of what shipped.
- Compute bidirectional set differences across the three sets. The only non-JNI export must be `JNI_OnLoad`.

## 2. Seal checks (avoid false positives)

- `app/src/test/java/io/github/yhzion/velo/NativeSignaturesTest.kt` and the ten `*NativeSignatureTest.kt` files (`FloatMove`, `FloatResize`, `KeyLayout`, `KeySound`, `KeyStroke`, `PaneOpen`, `Rail`, `ServerVersion`, `Shortcut`, `TypingFeel`) hold names, types, parameter names, version script prefixes, and proguard keep rules in both directions. Check their coverage before proposing a one-sided export.
- Compare the 22 `Java_io_github_yhzion_velo_<Class>_*` prefixes in the `native/build.zig` version script with the actual exported class set (21 `*Native` objects plus `core_VeloCore`). Prefix with no export = dead configuration; export with no prefix = link failure / `UnsatisfiedLinkError`.

## 3. Callbacks and link configuration

- Pair each `CoreListener` `methodId(` lookup with the corresponding Core call site. For `RailShakeListener.onShake`, check `sys/shake.zig`'s `methodId` and `callVoid`.
- Link: compare `readelf -d native/zig-out/lib/libvelocore.so` NEEDED entries with the `linkSystemLibrary` list in `build.zig`. HISTORICAL (2026-12-13): `"m"` was absent from NEEDED and had no effect; report it only as medium confidence.
- Both `build.zig.zon` dependencies — ghostty (translate-c + static) and pcre2 (translate-c + static) — are used.

## 4. Vendored libtailscale (Go)

- `tailscale` occurs zero times in `native/build.zig`, as expected. The build is Gradle's `tailscale_<abi>` Exec → `native/tailscale/build.sh` (`go build`, `arm64-v8a` and `x86_64`).
- Compare the 17 `//export`s (`android.go` 5, `ssh.go` 12) with the dlopen tables: `sys/tailnet.zig` `Api` 14 fields and `sys/ssh.zig` `Api` 12 fields. The SSH `dial` is used by the Zig core, not through JNI.
- Tests not run by any gate: `git grep 'go test'` (hits only Kotlin test strings), `.github/workflows/*` (only `setup-go`, no test execution), Gradle inputs excluding `("**/*_test.go")`, and `build.sh` running only `go build`. Candidate list: the 7 `_test.go` files under `rexssh`/`sshexport` totaling 10,433 lines (medium confidence because manual runs are possible).
- If the `go` toolchain is absent, leave `go.mod` dependencies and internal reachability undecidable. On this host `/usr/local/go/bin/go` is go1.24.0.

## 5. External contract traps

- `zig build wasm` and `native/src/wasm.zig` were removed in `dcc2c8c1` (`chore(native): remove velocore.wasm and velo-web support`); there is no `wasm` step in `native/build.zig` and no wasm source at HEAD. Do not report them as live targets or as dead code inside this repository. The external checkout `~/yhzion/velo-web/scripts/sync-core.sh` still runs `(cd "$velo_android/native" && zig build wasm)` and copies `native/zig-out/wasm/velocore.wasm`, so that external sync is now broken by the removal — track or fix it outside this repo, not by restoring a phantom step here.
- The `.so` in `native/zig-out` reflects its last build. Compare its mtime with the commit time and state the verdict's scope. HISTORICAL example: the 2026-12-16 `.so` still showed 200 exports while HEAD had 207.

## Report

In the candidate table include symbol, file:line, at least two independent search evidence items, and confidence. Exclude test-only symbols from candidates and list them separately: for example, `KeySoundNative`'s `judgedWithinMillis`, `frames`, `voices`, and `report` are referenced only by androidTest (`KeySoundWireInstrumentation.kt`, `KeySoundStreamInstrumentation.kt`), and `measure` only by the debug preview (`KeyBarPreview.kt`, `KeyOnsetMeasure.kt`).
