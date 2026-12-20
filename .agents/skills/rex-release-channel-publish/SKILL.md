---
name: rex-release-channel-publish
description: "Retired: legacy v-rex channel release procedure. Use velo-android-release and docs/releasing.md."
---

# Retired: v-rex channel release publishing

This skill targeted the removed repository `~/yhzion/rex-android-client` (remote `yhzion/rex-fan-vibed`). That directory and repository no longer exist. The current public repository is `yhzion/velo-android` (package `io.github.yhzion.velo`, app label `Velo`).

Use the current owners instead:

- Velo release procedure: `velo-android-release`
- Contract and workflow: `docs/releasing.md` and `.github/workflows/release.yml` in `yhzion/velo-android`
- Merged worktree/branch cleanup: `velo-wt-merged-residue-cleanup`

Do not follow the old procedure in this skill. The current repository differs from it:

- The release workflow triggers on `v*` tags pushed to `yhzion/velo-android` and checks that the tagged commit has a matching `CHANGELOG.md` section; a `VERSION`-only commit fails the release gate.
- Channels are Stable `vX.Y.Z`, Preview `vX.Y.Z-preview.N`, and Edge `vX.Y.Z-edge.N`; Preview and Edge publish as prereleases automatically.
- versionCode uses `3,000,035 + GITHUB_RUN_NUMBER` for `yhzion/velo-android` (not `3,000,000`), and the release body carries the marker `<!-- android-version-code: N -->`.
- Each release has three assets: the arm64-v8a APK, its `.sha256`, and `velo-update.json`.
- The repository is public, and app updates read the public release feed; the old "private repository 404" premise no longer applies.
- `VERSION` and `CHANGELOG.md` are prepared in a reviewed pull request merged to `main`.
- Release and default debug builds both use `io.github.yhzion.velo`. The debug build has no `applicationIdSuffix` in `app/build.gradle.kts`. `.dev` requires an explicitly isolated build, as in `velo-debug-apk-on-velvet`.
- Check the target serial, package and signer before an authorized install. A debug key cannot update the official release with `install -r`. On a signature mismatch, stop. Never uninstall the user's app or clear its data to force an install. Discover the Fold8 serial with `adb devices`; the old fixed serial no longer applies.
