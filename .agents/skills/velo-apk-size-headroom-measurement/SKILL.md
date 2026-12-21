---
name: velo-apk-size-headroom-measurement
description: "Measure per-type share and savings headroom (font subsetting, .so·dex compressed storage, Go pclntab parsing, DEX, resource conversion) from a single official Velo APK without building. Includes AGP's zlib level 6 equivalence, pyftsubset feature list, and 2026-12-20 v2.51.0 baseline values."
x-omp-provenance:
  generator: learn
  created: 2026-12-20T08:19:03.812Z
  updated: 2026-12-20T08:19:03.812Z
  sessions:
    - 01a29265-b190-7621-a86e-d3b958affcff
  projects:
    - /home/feel_so_good/yhzion/velo-android
---

# Velo official APK size headroom measurement

Measure composition share and savings headroom from a single official APK without building. Do this before deleting the measurement copy.

## Procedure
1. The official size is the `.apk` asset `.size` of `gh api repos/yhzion/velo-android/releases/tags/<tag>`. Confirm official status by matching the `.sha256` asset against `sha256sum`. The local `app/build/outputs/apk` is often empty.
2. Composition: group each entry's `compress_size`·`file_size` via `zipfile` by path+extension. Container overhead is `file size − Σ compress_size` (180,591 B at v2.51.0).
3. Stored compression headroom: AGP uses raw deflate level 6 (`zlib.compress(b, 6)` matches the APK's `compress_size` within 6 B per entry). The value obtained by recompressing stored entries at level 6 approximates the result of applying `packaging.jniLibs.useLegacyPackaging`·`packaging.dex.useLegacyPackaging`.
4. Go `.so` (`-s -w`) fails `go tool nm` with `no symbol section`. Parse `.gopclntab` (magic `0xfffffff1`) directly: after the 8-byte header, `struct.unpack_from('<8Q')` yields `nfunc, nfiles, textStart, funcnameOff, cuOff, filetabOff, pctabOff, pclnOff`; the functab is `<II` (entryoff, funcoff) at `pclnOff+8*i`, and the name is the int32 nameOff at `pclnOff+funcoff+4`. Function size is the difference to the next entryoff.
5. DEX: `$ANDROID_HOME/cmdline-tools/latest/bin/apkanalyzer dex packages --defined-only <apk>`. Columns are `kind flags methods fields bytes name` (bytes is the third number). Because of R8 obfuscation, most are 1–3 letter roots, so library attribution requires mapping.txt.
6. Font subsetting: after `python3 -m fontTools.subset <ttf> --unicodes=... --layout-features=<list> --name-IDs=0,1,2,3,4,5,6,13,14 [--no-hinting] --output-file=...`, measure APK contribution at level 6 size.
   - The only OpenType feature the app enables is `GlyphRasterizer.kt`'s `fontFeatureSettings = "'calt' 1, 'liga' 1"` (list including HarfBuzz default features: `abvm,blwm,ccmp,locl,mark,mkmk,rlig,calt,clig,curs,dist,kern,liga,rclt`).
   - `Noto-COLRv1.ttf` takes over 5 minutes to subset and yields no gain, so skip it.
   - Android executes TTF hinting (Skia `SkFontHost_FreeType.cpp`: default `SkFontHinting::kNormal` is `FT_LOAD_TARGET_NORMAL`). `--no-hinting` is a candidate for visible change, so do not report it as lossless without a render comparison.
7. A `/tmp` usage scan (`tmp-disk-reclaim-triage`) catches its own eval kernel's (`omp-python-runner-1001/runner-*.py`) fd. Exclude that pid from the scan before deletion.

## 2026-12-20 v2.51.0 baseline values (64,889,098 B = 61.88 MiB)

| Item | Compressed B | Share |
|---|---:|---:|
| 26 font TTFs | 30,585,759 | 47.1% |
| 5 .so files (libtailscale 20,280,944) | 25,085,328 | 38.7% |
| classes.dex | 6,123,308 | 9.4% |
| Resources | 2,136,070 | 3.3% |

- The default fonts: JetBrains Mono is a symbol fallback face and D2Coding is a Hangul face, so both are required. The 5 optional fonts (Iosevka, OpenMono Nerd, OpenMono, Cascadia Code, Fira Code) are 22,833,811 B (35.2%).
- Iosevka is mostly ss/cv alternate glyphs among its 49,000 glyphs: 14,037,409 → 2,418,319 B (alternate glyphs removed, hinting kept).
- Stored compression: .so 25,085,328 → 9,840,046 B, dex 6,123,308 → 3,182,975 B. libtailscale already has `-s -w`·`-trimpath`·27 `ts_omit_*` applied.
- Resource conversion: PNG→WebP lossless −358,459 B, WAV→Opus 48k −371,492 B.
