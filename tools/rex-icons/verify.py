#!/usr/bin/env python3
"""Verify source decisions, offline credits and every file in the generated namespace."""

import argparse
import re
import sys
import tempfile
import unittest
from pathlib import Path

from catalog import PROJECT, RES, ROOT, TOOLS, load_map, local_shapes, need
from credits import verify_credits
from extract.snapshot import load_pair
from generate import build, report_file, summary, validate_sources
from placement import reviewed
from publication import compare, inventory, publish
from sources import CACHE


def hygiene(project):
    for path in (project / TOOLS).rglob("*"):
        name = path.relative_to(project / TOOLS)
        if "__pycache__" in name.parts:
            continue
        need(not path.is_symlink(), f"unexpected symlink in tools: {name}")
        if path.is_dir():
            continue
        ok = (
            name.as_posix()
            in {
                "shapes.json",
                "generated.sha256",
                "snapshot/catalog.json",
                "snapshot/provenance.json",
                "schema/catalog.schema.json",
                "schema/shapes.schema.json",
            }
            or path.name == "requirements.txt"
            or path.suffix in (".py", ".md")
        )
        need(ok, f"unexpected file in tools: {name}")
        body = path.read_text(encoding="utf-8")
        need(
            "\0" not in body and not body.lstrip().startswith(("<svg", "<?xml")),
            f"unexpected content in tools: {name}",
        )
    for path in (project / RES).rglob("*"):
        need(
            not re.search(r"block[-_]glyph|assets\.car|\.(?:dmg|car|app|svgz?)$", path.name, re.I),
            f"unexpected artwork in resources: {path.name}",
        )


def verify(project, cache):
    hygiene(project)
    mapping = load_map(project / TOOLS / "shapes.json")
    pair = load_pair(project / TOOLS / "snapshot")
    outputs, report = build(project, pair, mapping, cache)
    verify_credits(project, mapping["shapes"], report["logos"])
    with tempfile.TemporaryDirectory(prefix="velo-verify-") as tmp:
        # Check the published file set as well as the in-memory expectations.
        scratch = Path(tmp).resolve()
        publish(scratch, outputs)
        expected = {p: (scratch / p).read_bytes() for p in inventory(scratch)}
        compare(project, expected)
    return report


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--cache", type=Path, default=CACHE)
    parser.add_argument("--report", type=Path)
    parser.add_argument(
        "--self-test", action="store_true", help="Run the offline fixture suite first."
    )
    args = parser.parse_args()
    if args.self_test:
        from test_artwork import TestAuditedFiles

        TestAuditedFiles.cache = args.cache
        tests = unittest.defaultTestLoader.discover(str(ROOT), pattern="test_*.py")
        if not unittest.TextTestRunner(verbosity=2).run(tests).wasSuccessful():
            sys.exit(1)
        if not (ROOT / "snapshot").exists():
            # Only the tools PR predates the initial skill run. Missing committed output
            # or half a snapshot must never turn into a successful verification.
            need(not inventory(PROJECT), "missing snapshot for generated files")
            hygiene(PROJECT)
            mapping = load_map(ROOT / "shapes.json")
            validate_sources(mapping)
            local_shapes(PROJECT, mapping["shapes"])
            for key, row in mapping["shapes"].items():
                if row["review"] == "verified":
                    reviewed(key, row)
            print("Before first import. Source decisions and local drawing hashes verified.")
            return
    report = verify(PROJECT, args.cache)
    summary(report)
    report_file(args.report, report)
    print(f"{len(report['outputs'])} generated files reproduced byte for byte")


if __name__ == "__main__":
    main()
