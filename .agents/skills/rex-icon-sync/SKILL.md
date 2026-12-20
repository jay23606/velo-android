---
name: rex-icon-sync
description: "Update Velo Android's program icon catalog on request, including “sync Rex icons” or “Rex 아이콘 동기화”. Compare catalog data, never Rex artwork. Open a PR for a verified change. For program tiles only."
---

# Sync Rex program icons

Start at the Velo repository root. Read [the tool guide](../../../tools/rex-icons/README.md)
and [extractor guide](../../../tools/rex-icons/extract/README.md). Use those tools to decode,
publish and generate. Leave scheduled jobs, other worktrees, the launcher and connection icons alone.

Compare catalog data only. **Never import, copy, display or compare against Rex artwork**
(#1011). This includes `Assets.car` and `SuperBlockIcons_SuperBlockIcons.bundle`. Do not
copy SF Symbols from the Mac app either. If asked to port those assets, stop before extraction.

## Compare first

1. Fetch `origin/main`. Use a fresh branch and isolated worktree under `.worktrees/` from that
   commit. Record its starting SHA and keep the caller's checkout untouched. Set `scratch` to
   a new private directory outside Git. Follow the guides to create the separate extraction
   and generation environments, named `extract` and `python` here.
2. From the new root set `icons=tools/rex-icons`. Default to the installed Rex on `<mac-ssh-alias>`.
   Use the requested SSH alias, alternate `--app` or `--channel stable|preview|snapshot` if given.
   The extractor checks signatures and identity, manages its own read-only mount, verifies
   the source digests and always detaches downloaded images. Report and resolve any detach
   failure against that exact mount. Do not mount an image by hand.

```sh
"$extract" "$icons/extract/extract.py" --host <mac-ssh-alias> \
  --compare "$icons/snapshot" --out "$scratch/incoming"
```

For a first import only, omit `--compare` when both the pair and all generated files are absent.
A validation failure is not an empty catalog. On the extractor's unchanged result, the build
and **both** file digests match the validated pair. Report this and stop without writing
catalog files or opening a PR. Do not infer a match from a version string or channel name.

3. For a changed target, require the extractor's separate Block fallback result. Check its
   label, colours, gradient and backing even if all definitions match. Stop on an unverified
   fallback. Review any change to display defaults and tests explicitly. Run
   `"$python" "$icons/generate.py" diff "$icons/snapshot" "$scratch/incoming"`.
   With no baseline, record the initial inventory. Keep the complete field-level diff,
   including order, possible renames, missing drawings and retired IDs. A provenance-only
   change still goes in a PR.

## Reconcile and publish

- Follow [the source review](../../../tools/rex-icons/SOURCE_AUDIT.md) and
  [the contract](../../../docs/superpowers/specs/2026-12-15-rex-program-icons-design.md).
  For each new product check the publisher, exact logo edition, terms, any Simple Icons
  representation and required notices. Prefer its original CI SVG whenever permitted with
  attribution. Enter a candidate as `unreviewed` in a separate edit of `shapes.json`. Verify
  the source, use, treatments and pins before promotion. Never assign a namesake's logo or
  silently transfer rights across a rename. For a gap, keep the monogram and list “needs a
  drawing”. A new drawing needs its own design record, checked HTML sheet and separate PR.
- Review the cache inputs, then run `generate.py fetch`. Keep downloads off-tree. Use
  `generate.py credits --pair "$scratch/incoming"` to prepare the Program logos block of
  NOTICE. Check each change statement, all variant links, share-alike terms, licence texts
  and any required source in the offline Artwork list. Update the verified text inventory
  together with the files under `licenses/artwork`. Never ship an asset first and defer its credit.
- Preserve the old pair and generated files as a set. With the verified mapping and credits
  ready, run the following from the isolated root.

```sh
"$python" "$icons/generate.py" generate --pair "$scratch/incoming" --report "$scratch/generated.json"
"$python" "$icons/verify.py" --self-test --report "$scratch/verified.json"
"$python" "$icons/generate.py" generate
```

- Require zero writes on repeat. Run the schema, extractor and affected Android and native
  tests per the tool guides and `.github/workflows/pr-check-{android,native}.yml`. Run the
  compiled resource comparison in the tool guide and repeat the complete tile evaluation
  for both sizes, modes, themes, layers and badges. Record renderer, density, exceptions
  and fallback initials. Inspect the offline pages. Check the APK from the candidate commit
  with `.github/scripts/verify-apk-notices.py APK COMMIT`.
- On any error identify the failed step and diagnostic. If publication began, restore the
  previous pair, manifest and outputs together in the isolated tree. Use the starting SHA for
  tracked files. Remove only this attempt's new outputs after matching their hashes against
  its report. On a first import include its new pair. Restore the accompanying map and notice
  edits made by this attempt. Preserve unrelated edits and diagnostic reports. Never commit
  or push a partial set.
- For a visible change add an item under `## Unreleased` in CHANGELOG.md. Otherwise use
  `skip-changelog`. Check the exact changed paths and commit the verified set. Push the task
  branch and open one PR against `main` with the baseline and target, hashes, fallback,
  field-level diff, coverage, collision decisions, outstanding drawings, visual evidence
  and tests. Return its URL. This skill stops at the PR. Integration is a separate action.
