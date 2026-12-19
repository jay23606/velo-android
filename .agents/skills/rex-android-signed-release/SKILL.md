---
name: rex-android-signed-release
description: "RETIRED redirect: predecessor-repo signed release procedure; use velo-android-direct-stable-release, velo-android-edge-release-publish, and docs/releasing.md"
---

# Retired: predecessor-repo signed release

This skill is retired. It described releasing the predecessor repository `~/yhzion/rex-android-client` (remote `yhzion/rex-fan-vibed`), which does not exist locally and returns 404 on GitHub. Its product name "Fan Vibed Rex", label "FV-Rex", `io.rexdesk.fold` package checks, `3,000,000 +` version codes, and the "Protect main" ruleset / PR #209 guard notes are historical predecessor-repo claims and do not describe the current repository.

Current owners:

- Release contract and version/changelog rules: `docs/releasing.md`.
- Stable releases: `velo-android-direct-stable-release`.
- Edge/preview releases: `velo-android-edge-release-publish`.

## Current Velo release facts (for orientation; follow the owner skills and docs)

- Repository `yhzion/velo-android` (public), package `io.github.yhzion.velo`, app label `Velo`; no "FV-Rex" / "Fan Vibed Rex" branding.
- `.github/workflows/release.yml` runs on `v*` tag pushes on the `velo-ws-release` self-hosted runner.
- Version code: `3,000,035 + GITHUB_RUN_NUMBER` for `yhzion/velo-android` (`.github/scripts/release-version.sh`, `docs/releasing.md`). Tag convention is `git tag -a "$tag" -m "$tag"` with the tag base matching `VERSION`.
- Release assets: `velo-<tag>-arm64-v8a.apk`, `velo-<tag>-arm64-v8a.apk.sha256`, and `velo-update.json`.
- Signing: secrets `RELEASE_KEYSTORE_BASE64`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD` exist on the repository; expected signer SHA-256 is `b2523892cca139fe7617832288bf0bfe04d5f98de56a2fd238a048fd9c2ba772` (`dev/public-secrets-howto.md`, `.github/scripts/verify-public-apk.sh`); `~/rex-release.keystore` exists locally.
- Android tools are not on PATH: use `$HOME/Android/Sdk/build-tools/36.0.0/apksigner` and `$HOME/Android/Sdk/build-tools/36.0.0/aapt2`.
- The Fold8 is reached over Tailscale ADB; its wireless port changes (on 2026-12-19: `100.105.97.3:43911`; find it with `adb devices -l`). The installed app package is `io.github.yhzion.velo`.
- No rulesets or branch protection are currently configured on `yhzion/velo-android` (`gh api repos/yhzion/velo-android/rulesets` returns `[]`; main reports `Branch not protected`). Treat that as a state to check, not an invariant; follow `docs/releasing.md` recommendations and the owner skills for release steps.
