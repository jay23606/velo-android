#!/usr/bin/env python3
"""Produce the Velo program catalog from an extracted snapshot and reviewed, cached artwork."""

import argparse
import json
from pathlib import Path

from artwork import resources, versions
from catalog import (
    KOTLIN,
    PROJECT,
    ROOT,
    ZIG,
    command_index,
    difference,
    digest,
    gaps,
    header,
    index,
    load_map,
    local_shapes,
    need,
)
from codegen import kotlin, zig
from credits import credits, verify_credits
from extract.snapshot import load_pair
from notices import verify_notices
from publication import MANIFEST, install, manifest
from sources import CACHE, fetch, files, public


def validate_sources(mapping):
    for key, row in mapping["shapes"].items():
        if row["review"] != "verified" or "artworkUrl" not in row:
            continue
        for attr in ("programUrl", "licenseUrl", "termsUrl"):
            if attr in row:
                # Licence links can contain a reference to a particular section.
                public(row[attr].partition("#")[0])
        kind, slug = row["source"].split(":")
        if kind == "upstream":
            need(key == slug, f"expected matching product ID for {key}")
        elif kind == "simple-icons":
            version = mapping["simpleIconsVersion"]
            need(
                row["artworkUrl"]
                == f"https://cdn.jsdelivr.net/npm/simple-icons@{version}/icons/{slug}.svg",
                f"expected the pinned Simple Icons file for {key}",
            )
        need(
            all(row[k].strip() for k in ("author", "license", "conditions", "changes", "title")),
            f"incomplete permission record for {key}",
        )
    for _, _, data in files(mapping["shapes"]):
        public(data["artworkUrl"])


def build(project, pair, mapping, cache):
    catalog, src = pair
    reviewed_map = mapping["shapes"]
    validate_sources(mapping)
    local_shapes(project, reviewed_map)
    # Keep missing IDs visible without manufacturing a source decision. A retired ID cannot
    # contribute a command, a drawable or a credit to the new build.
    shapes = {
        k: reviewed_map.get(k, {"review": "unreviewed", "extraCommands": []})
        for k in index(catalog)
    }
    commands, overlaps = command_index(catalog, shapes)
    title = header(src, mapping)
    outputs, names, art = resources(cache, title, shapes)
    outputs[KOTLIN] = kotlin(title, catalog, shapes, names, art)
    outputs[ZIG] = zig(title, commands)
    outputs[MANIFEST] = manifest(title, outputs)
    report = {
        "provenance": src,
        "tools": versions(),
        "definitions": len(catalog["definitions"]),
        "assetOnly": catalog["assetOnly"],
        "commands": len(commands),
        "overlaps": overlaps,
        "needsDrawing": gaps(catalog, shapes),
        "staleShapes": sorted(reviewed_map.keys() - shapes.keys()),
        "logos": art,
        "drawings": {k: v["approval"] for k, v in shapes.items() if v["review"] == "approved"},
        "outputs": {str(k): digest(v) for k, v in sorted(outputs.items())},
    }
    return outputs, report


def summary(report):
    print(
        f"Rex {report['provenance']['build']}, {report['definitions']} definitions, "
        f"{len(report['assetOnly'])} asset only, {report['commands']} command keys, "
        f"{len(report['logos'])} logos, {len(report['drawings'])} approved drawings"
    )
    print("Resolved overlaps (first wins)", report["overlaps"])
    print("Needs a drawing", report["needsDrawing"])
    print("Retired IDs for separate review", report["staleShapes"])


def report_file(path, report):
    if path:
        need(not path.resolve().is_relative_to(PROJECT), "keep reports outside the checkout")
        path.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--cache", type=Path, default=CACHE)
    sub = parser.add_subparsers(dest="action", required=True)
    sub.add_parser("fetch", help="Fetch missing verified files and validate the cache.")
    preview = sub.add_parser("credits", help="Print the Program logos credits for review.")
    generate = sub.add_parser("generate", help="Write only the owned outputs.")
    generate.add_argument("--report", type=Path)
    for command in (preview, generate):
        command.add_argument(
            "--pair", type=Path, help="A validated extractor directory outside this checkout."
        )
    diff = sub.add_parser("diff", help="Compare two extractor output directories.")
    diff.add_argument("old", type=Path)
    diff.add_argument("new", type=Path)
    args = parser.parse_args()
    mapping = load_map(ROOT / "shapes.json")
    if args.action == "diff":
        result = difference(load_pair(args.old), load_pair(args.new), mapping["shapes"])
        print(json.dumps(result, ensure_ascii=False, indent=2))
    elif args.action == "fetch":
        validate_sources(mapping)
        fetch(args.cache, mapping["shapes"])
    else:
        if args.pair:
            need(not args.pair.resolve().is_relative_to(PROJECT), "use an external scratch pair")
        pair = load_pair(args.pair or ROOT / "snapshot")
        output, report = build(PROJECT, pair, mapping, args.cache)
        if args.action == "credits":
            print(credits(mapping["shapes"], report["logos"]), end="")
        else:
            report_file(args.report, report)
            verify_credits(PROJECT, mapping["shapes"], report["logos"])
            verify_notices(PROJECT, mapping["shapes"], report["logos"])
            changed = install(PROJECT, pair, output)
            summary(report)
            print(f"{len(changed)} changed files")


if __name__ == "__main__":
    main()
