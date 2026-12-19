---
name: velo-android-native-c-dependency-zig017
description: "Use when adding or bumping a C library dependency (PCRE2 or similar) in velo-android native/ on Zig 0.17.1: pin by commit, build it in build.zig with the NDK libc and PIC, wire every build step, verify exported symbols, and record the licence"
x-omp-provenance:
  generator: learn
  created: 2026-12-12T11:25:18.285Z
  updated: 2026-12-12T11:25:18.285Z
  sessions:
    - 8cfb1f0f-85e7-4a1b-87a0-e6cbcf48b0cf
  projects:
    - /home/feel_so_good/yhzion/velo-wt/928-search-options
---

# Adding a C library to velo-android `native/` (Zig 0.17.1)

Measured 2026-12-12 on issue #928, which added PCRE2 for pane search options (HISTORICAL provenance). Paths are relative to the repository root; the build is `native/build.zig`.

## 1. Pin

- Prefer `git+https://github.com/<org>/<repo>.git#<full commit sha>`. Run `zig fetch` on that exact URL and copy the printed hash into `native/build.zig.zon`; the same tag fetched as a release tarball and as a git tree produces two different hashes.
- Before pinning, verify the dependency's own `build.zig` compiles on Zig 0.17.1. A dependency with a `build.zig` runs that script on every `zig build`, so one that fails (for example `b.build_root.handle`, removed in 0.17) breaks the whole build with `no field named 'build_root' in struct 'Build'`. PCRE2's `pcre2-10.49` release tarball fails this way; commit `9ad4a2e956876747a5022bf04614c7e39e71d4ec` is the first working pin.

## 2. Build it in `native/build.zig`

Do not use the package's own script for the Android library. Build a static library from its sources in a function of your own so you control libc file, PIC, visibility, and limits:

- `b.createModule(.{ .target, .optimize, .link_libc = true, .pic = if (target.result.abi.isAndroid()) true else null })`; without PIC the link fails with `the selected target requires position independent code`.
- For Android, call `lib.setLibCFile(n.libcFile(b, target.result))` (bionic) and pass `-fvisibility=hidden`.
- Translate the public header once for the host with `b.addTranslateC` and expose it as named modules (as `c` and `pcre2` are); every other root imports it by name.

## 3. Wire every build step

The Android library, `test` (term and core roots), `check-jni`, and `probe` each reach the new library and must have matching imports and links: `Modules.init` gives `pane` the `c` and `pcre2` imports, host steps link the static library (`pcre2_host`) and the ghostty library, and the Android library links `buildPcre2(...)`. A step left out shows first as a compile error in CI.

There is no `wasm` step at HEAD: `native/src/wasm.zig` and its `build.zig` wiring were removed in `dcc2c8c1`. The external checkout `~/yhzion/velo-web/scripts/sync-core.sh` still runs `(cd "$velo_android/native" && zig build wasm)` and copies `native/zig-out/wasm/velocore.wasm`, so that external consumer is currently broken by the removal; handle it outside this repository rather than re-adding a phantom step here.

## 4. Verify

- `cd native && zig build test --summary all` and `zig build check-jni`.
- Build both ABIs: `zig build -Doptimize=ReleaseFast -Dtarget=aarch64-linux-android.30 --prefix OUT --prefix-lib-dir .` and the same with `-Dtarget=x86_64-linux-android.30`. Gradle `zigCore` also builds both triples (`arm64-v8a` → `aarch64-linux-android.30`, `x86_64` → `x86_64-linux-android.30`).
- Run `llvm-nm -D --defined-only` from the NDK on both `.so` files: only `JNI_OnLoad` and `Java_io_github_yhzion_velo_*` symbols should be exported (the version script names 22 prefixes). The NDK toolchain is under `$ANDROID_HOME/ndk/<version>/toolchains/llvm/prebuilt/linux-x86_64/bin/`.

## 5. Licence

Read `LICENCE`/`COPYING` from the pinned tree. Report the SPDX id and copyright lines to the coordinator, who adds the file under `licenses/native/` and the paragraph in `NOTICE`; do not edit those from a fenced lane. Name the version as what is pinned: a post-release commit is not the release tarball. For PCRE2 this produced `licenses/native/pcre2-BSD-3-Clause.txt` and the PCRE2 10.50.0-DEV snapshot paragraph in `NOTICE`.

## Traps met along the way

- translate-c cannot translate `#define X (~(SIZE_T)0)`; the constant becomes a `@compileError` only where it is used. Compare with `std.math.maxInt(usize)`.
- A local named `i1`, `u8`, and the like is a compile error because it shadows a primitive type.
- A dependency fetched with `.lazy = true` that is never asked for is never downloaded; its licence does not apply (PCRE2's sljit is excluded with JIT off).
- A mutation that breaks compilation proves nothing: the mutated build must compile and fail an assertion in the test.
