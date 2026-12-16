"""Human-readable credits for the Program logos section of the bundled NOTICE."""

from catalog import need, roles

HEADING = "Program icons in the synchronized catalog"
CLOSING = "End of program icon credits."


def edition(method):
    return {
        "VectorDrawable": "Android vector conversion",
        "publisher PNG": "unmodified publisher PNG",
        "adapted PNG": "lossless contrast-lifted PNG derived from the original PNG",
        "rendered PNG": "lossless PNG renders of the original SVG",
    }[method]


def credits(shapes, resources):
    lines = [
        HEADING,
        "",
        "These works are used to identify the programs they represent. Their own",
        "terms apply independently of Velo's MIT license. All trademarks belong to",
        "their respective owners. Use implies no endorsement or affiliation.",
        "Velo is noncommercial. Review the individual terms before redistribution.",
        "Each work retains its terms, including any share-alike requirements.",
        "Find the full credits, license texts and available source files offline",
        "under Settings > General > About > Open source licenses > Artwork > Program and",
        "Tailscale logos. Search that list for the name of the artwork.",
    ]
    for key, entries in sorted(resources.items()):
        row = shapes[key]
        lines.extend(
            [
                "",
                f"{row['title']} ({key})",
                f"By {row['author']}",
                row["programUrl"],
                f"{row['license']}  {row['licenseUrl']}",
            ]
        )
        if row.get("termsUrl") and row["termsUrl"] not in (row["licenseUrl"], row["programUrl"]):
            lines.append(row["termsUrl"])
        for role, data in roles(row):
            source = data["artworkUrl"]
            if "archive" in data:
                source += "  (" + data["archive"]["member"] + ")"
            label = {
                "primary": "Original",
                "onDark": "Dark background",
                "mono": "Single ink",
                "monoOnLight": "Single ink on light",
                "monoOnDark": "Single ink on dark",
            }[role]
            lines.extend([f"{label}  {edition(entries[role]['method'])}", source])
        lines.extend(row["notices"])
        lines.append("Changes  " + row["changes"])
        lines.append("Guidance for redistributors  " + row["conditions"])
    return "\n".join(lines + ["", CLOSING]) + "\n"


def verify_credits(project, shapes, resources):
    text = (project / "NOTICE").read_text(encoding="utf-8")
    section = text.partition("\nProgram logos")[2]
    need(
        section.count(HEADING) == 1
        and section.count(CLOSING) == 1
        and credits(shapes, resources) in section,
        "missing or stale Program logos credits",
    )
    for key, editions in resources.items():
        for entry in editions.values():
            expected = {
                "VectorDrawable": "Android vector",
                "rendered PNG": "lossless PNG",
                "adapted PNG": "lossless PNG",
                "publisher PNG": "original PNG",
            }[entry["method"]]
            need(expected in shapes[key]["changes"], f"disclose the technical conversion for {key}")
