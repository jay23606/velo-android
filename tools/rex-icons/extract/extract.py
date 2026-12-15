#!/usr/bin/env python3
"""Inspect a signed Rex bundle over SSH, decode locally, publish only a validated pair."""

import argparse
import base64
import hashlib
import json
from pathlib import Path
import re
import subprocess
import sys
import tempfile

from snapshot import ROOT, load_pair, publish, unique, validate

HERE = Path(__file__).resolve().parent
IDENTITY = ("build", "binarySha256", "assetsCarSha256")


def revision():
    def git(*args):
        return subprocess.check_output(["git", *args], cwd=ROOT, text=True).strip()

    paths = ["extract", "schema/catalog.schema.json"]
    if git("status", "--porcelain", "--untracked-files=all", "--", *paths):
        raise ValueError("commit the extractor and schema before recording provenance")
    commit = git("log", "-1", "--format=%H", "--", *paths)
    if not re.fullmatch("[0-9a-f]{40}", commit):
        raise ValueError("missing extractor revision")
    return commit


def acquire(host, options):
    if not re.fullmatch(r"[a-zA-Z0-9_][a-zA-Z0-9_.@-]*", host):
        raise ValueError("use an SSH host alias")
    # No paths or appcast values are interpolated into a remote shell command.
    payload = base64.b64encode(json.dumps(options).encode()).decode()
    result = subprocess.run(
        [
            "ssh",
            "-o",
            "BatchMode=yes",
            "-o",
            "ConnectTimeout=15",
            host,
            "/usr/bin/python3",
            "-",
            payload,
        ],
        input=(HERE / "mac.py").read_bytes(),
        stdout=subprocess.PIPE,
        timeout=900,
    )
    if result.returncode:
        raise ValueError(f"Mac bundle inspection failed (SSH exit {result.returncode})")
    header, separator, binary = result.stdout.partition(b"\n")
    if not separator or len(header) > 1024 * 1024:
        raise ValueError("missing or oversized Mac inventory")
    return json.loads(header, object_pairs_hook=unique), binary


def catalog_from(definitions, config, inventory):
    ids = {row["glyphID"] for row in definitions}
    glyphs = inventory["glyphs"]
    silhouettes = inventory["silhouettes"]
    if len(glyphs) != len(set(glyphs)) or len(ids) != len(definitions):
        raise ValueError("duplicate asset name or definition")
    missing = set(glyphs) - ids
    extra = ids - set(glyphs)
    if extra or missing - {"placeholder"} or "placeholder" not in glyphs:
        raise ValueError(
            f"definition inventory mismatch, missing {sorted(missing)}, extra {sorted(extra)}"
        )
    backings = {
        row["glyphID"] for row in definitions if row["glyphBackgroundHex"] is not None
    }
    if sorted(backings) != sorted(silhouettes):
        raise ValueError("glyph backing inventory changed")
    return dict(
        schemaVersion=1,
        definitions=definitions,
        assetOnly=[dict(glyphID=name, reason="asset-only") for name in sorted(missing)],
        configuration=config,
    )


def run(args):
    baseline = args.compare or args.out
    previous = load_pair(baseline)[1] if baseline.exists() else None
    if args.compare and not previous:
        raise ValueError("comparison snapshot does not exist")
    if args.out.exists() and args.compare:
        raise ValueError("use a new scratch destination with --compare")
    commit = revision()
    options = dict(app=args.app, channel=args.channel or "installed", previous=previous)
    header, binary = acquire(args.host, options)
    source = header["provenance"]
    if source["channel"] != options["channel"]:
        raise ValueError("unexpected channel")
    if previous and all(previous[k] == source[k] for k in IDENTITY):
        print(
            f"Unchanged build {source['build']}. Valid snapshot and both SHA-256 digests match. No files written."
        )
        return
    if not binary or hashlib.sha256(binary).hexdigest() != source["binarySha256"]:
        raise ValueError("Rex executable digest mismatch")
    provenance = dict(schemaVersion=1, **source, extractorRevision=commit)
    from decode import decode

    with tempfile.TemporaryDirectory(prefix="velo-rex-") as tmp:
        path = Path(tmp) / "Rex"
        path.write_bytes(binary)
        definitions, config = decode(path)
    catalog = catalog_from(definitions, config, header)
    validate(catalog, provenance)
    publish(args.out, catalog, provenance)
    print(
        f"Build {source['build']}. Verified Block fallback, #6B7280/white, no gradients or backing."
    )
    print(
        f"{len(definitions)} definitions, {len(catalog['assetOnly'])} asset-only. Wrote {args.out}."
    )


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--host", default="mac-ego", help="SSH host alias for the Mac")
    target = parser.add_mutually_exclusive_group()
    target.add_argument(
        "--app", default="/Applications/Rex.app", help="absolute path on that Mac"
    )
    target.add_argument("--channel", choices=("stable", "preview", "snapshot"))
    parser.add_argument("--out", type=Path, default=ROOT / "snapshot")
    parser.add_argument(
        "--compare",
        type=Path,
        help="check against a validated pair before writing fresh scratch output",
    )
    try:
        run(parser.parse_args())
    except Exception as exc:
        print(
            f"Rex icon extraction stopped ({type(exc).__name__}): {str(exc)[:1000]}",
            file=sys.stderr,
        )
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
