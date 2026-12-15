# Extracting the program catalog

Run on Linux with CPython 3.12, LLVM 21 (`llvm-objdump-21`), Git and an SSH alias for
a Mac with Xcode command-line tools. The Mac helper runs with the system Python and
uses Swift CryptoKit for channel downloads. SSH must work in batch mode. See
[the extraction measurements](../EXTRACTION.md) and [the data contract](../../../docs/superpowers/specs/2026-12-15-rex-program-icons-design.md).
The driver refuses to record a revision for modified or uncommitted extractor code.

From the root of a clean worktree use a private directory **outside the checkout**.

```sh
scratch=$(mktemp -d)
python3.12 -m venv "$scratch/env"
python="$scratch/env/bin/python"
"$python" -m pip install -r tools/rex-icons/extract/requirements.txt
"$python" -m unittest discover -s tools/rex-icons/extract
"$python" tools/rex-icons/extract/extract.py --host mac-ego --out "$scratch/installed"
"$python" tools/rex-icons/extract/extract.py --host mac-ego --channel snapshot --out "$scratch/channel"
```

The default input is `/Applications/Rex.app`. Pass an absolute Mac path with `--app` or
choose `--channel stable`, `--channel preview` or `--channel snapshot`. The helper selects
the highest numbered full image in the arm64 appcast, verifies its length and signature,
mounts read-only, verifies the publisher and bundle identity, and detaches before transfer.
An unrecognized signature, bundle identity or layout requires investigation. Recheck the
pinned update key and team against the installed signed application on any rotation.

The default destination is `tools/rex-icons/snapshot`. Use a new child of the scratch
directory to preview results. Add `--compare tools/rex-icons/snapshot` to preview against
an existing validated pair. With no `--compare`, an existing destination is the baseline.
On matching build and both file hashes, the helper skips binary transfer and the driver
leaves all files untouched. A change of build alone updates provenance. Record the latest
commit that changed the extractor or catalog schema. No timestamps or local paths are stored.

Only the executable and a list of asset names with bundle metadata cross SSH. The executable
is a temporary, non-executable file. The driver runs the initializers twice in a bounded arm64
interpreter and checks the separately resolved Block fallback on each pass. It never launches
Rex, attaches to a process or requests artwork. Inspect a diagnostic before extending a layout.
Check every name, Swift type, offset, enum, size and stride in `layout.py` against the new metadata.
The appearance records and the Block fallback must still be present for this decoder.

The destination holds exactly `catalog.json` and `provenance.json`. Originals, image archives
and captures do not belong in this tree. A local Linux filesystem supporting
`renameat2(RENAME_EXCHANGE)` swaps a validated replacement as one directory. An incomplete
or unrelated destination, or an unsupported filesystem, stops the update. The extractor
never edits the shape map, generated files, credits or the application.
