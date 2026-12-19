---
name: rex-mac-asset-port-to-android
description: "Retired: Rex for Mac artwork must not be imported into Velo. Use rex-icon-sync for program icon changes."
---

# Retired: porting Rex for Mac artwork into Velo Android

This skill is retired. It targeted the removed repository `rex-android-client`; the current repository is `yhzion/velo-android` (package `io.github.yhzion.velo`, app label `Velo`).

**Do not import, copy, display, or compare against Rex artwork.** The owner decision in issue #1011 is "No artwork from Rex" (`docs/superpowers/specs/2026-12-15-rex-program-icons-design.md`: "Never use any Rex artwork as a design source or comparison reference."; `tools/rex-icons/SOURCE_AUDIT.md`: "No Rex artwork is used."). This includes images from `/Applications/Rex.app/Contents/Resources/Assets.car` and `SuperBlockIcons_SuperBlockIcons.bundle`. Do not copy SF Symbols from the Mac app either; the Android toolbar icons are drawn as look-alike thin-stroke vectors in `app/src/main/res/drawable/ic_toolbar_*.xml` (24 viewport; for example `ic_toolbar_eye.xml` uses stroke 1.6).

The old export and copy instructions are obsolete and removed. In particular:

- Never `scp` Mac PNGs into `app/src/main/res/drawable-nodpi/`.
- `RexTextField` no longer exists; the composable is `VeloTextField` in `app/src/main/java/io/github/yhzion/velo/ui/theme/Fields.kt`.
- `TabMarks.TabProgramMark` no longer exists; current program marks use `ProgramMark(placement: PlacedIcon, side: Dp, modifier: Modifier)` in `app/src/main/java/io/github/yhzion/velo/ui/icon/ProgramArtwork.kt`, with icon code under `app/src/main/java/io/github/yhzion/velo/ui/icon/` and the design contract above.
- `docs/design-tokens.md` has no "Every icon" row.
- `dev/run-on-fold8.sh` and `dev/emulator/e2e-local.py` do not exist in this repository.

Current owner: **`rex-icon-sync`**. Use `tools/rex-icons/` (`README.md`, `EXTRACTION.md`, `SOURCE_AUDIT.md`, `shapes.json`, `snapshot/`) for all program-icon work. For Fold8 live verification, use the current Fold8 verification skills instead of the removed scripts.
