---
name: velo-android-stable-from-edge-commit
description: "Publish a Velo stable release from a commit that an Edge notes PR already prepared and the owner tested as an Edge build: no preparation PR, changelog checks in a clean detached worktree, tag by SHA, stable verification with Latest checks, Telegram notice"
x-omp-provenance:
  generator: learn
  created: 2026-12-19T09:47:37.933Z
  updated: 2026-12-19T09:47:37.933Z
  sessions:
    - 01a28caf-8e12-742d-b2b5-0e75e6d5b77a
  projects:
    - /home/feel_so_good/yhzion/velo-android
---

# Velo stable release from an already prepared, Edge-tested commit

Use when the Edge notes preparation PR of the same `X.Y.Z` has merged to `main`, nothing landed after it, and the owner has installed that Edge build and asked for the stable ("정식 릴리즈"). The full stable flow with its own preparation PR is the project skill `velo-android-direct-stable-release`; its §5 checklist is reused here. The release contract is `docs/releasing.md`.

HISTORICAL: measured 2026-12-19, v2.49.3 from the commit of `v2.49.3-edge.2` (`8f3a7d86`), run 117, code 3000152, about 21 minutes.

## 1. Preconditions

- `git show origin/main:VERSION` is `X.Y.Z`.
- `CHANGELOG.md` on `origin/main` has an empty `## Unreleased` and a `## X.Y.Z - YYYY-MM-DD` section with its items.
- No stable `vX.Y.Z` tag: `git ls-remote --tags origin 'vX.Y.Z*'` lists only the prerelease tags.
- `gh pr list --state open` is empty, and the Edge tag's commit is `origin/main` (`git ls-remote --tags origin 'vX.Y.Z-edge.N^{}'`).

## 2. No preparation PR

The contract ("For a later release of the same `X.Y.Z`", step 3) keeps the section and its date when nothing is under `## Unreleased`, so the tree already is the stable. The independent review, `ship.sh` and the emulator smoke of the full flow have nothing to review or smoke, and the Edge release workflow already ran the full unit suite on that commit. Say in the report that these steps were skipped and why.

## 3. Check and tag

The contract's tag command needs a clean `main` checkout, which the shared checkout is not (peer WIP). Run the checks on the commit:

```sh
git fetch origin main && git worktree add --detach <tmp> origin/main && cd <tmp>
bash .github/scripts/changelog.sh order
bash .github/scripts/changelog.sh section "$(git show HEAD:VERSION)"   # lists the items
cd - && git worktree remove --force <tmp> && git worktree prune
git -c user.name=yhzion -c user.email=15242292+yhzion@users.noreply.github.com tag -a vX.Y.Z <main-sha> -m vX.Y.Z
git push origin refs/tags/vX.Y.Z
```

The stable and the Edge tag point at one commit; the stable takes the next run number and code (`3,000,035 + run number`).

## 4. Verify

Run the §5 checklist of `velo-android-direct-stable-release` with `TAG=vX.Y.Z`, including the stable-only lines: `isDraft: false`, `isPrerelease: false`, `gh api …/releases/latest --jq .tag_name` is the tag, and `releases/latest/download/velo-update.json` is byte-identical to the tag's manifest. Download the APK, `.sha256` and `velo-update.json` from the public release URL without logging in, which is what users get.

## 5. Device check and Telegram

- The Fold8 may have dropped off Tailscale ADB by then (its wireless debugging port is dynamic). Try the last serial once; when it is refused, report that the agent did not verify the build on a device and relied on the owner's report of the installed Edge build. Do not scan for the port unasked.
- When the owner wants a Telegram notice, follow `telegram-attachment-delivery-receipt-guard`: preflight the recipient while the workflow runs, save `<tag>.verification.json`, then send once.

## Traps

- CodeRabbit is rate-limited on this repository: its "Review rate limited" result is not a gate. The gates are `changelog`, `scripts` and `unit-test`; a changelog-only pull request runs the first two only.
