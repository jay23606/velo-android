"""Validation and publication shared by the extractor and the offline catalog tools."""

import ctypes
import json
import os
from pathlib import Path
import tempfile

from jsonschema import Draft202012Validator


ROOT = Path(__file__).resolve().parents[1]
CATALOG = "catalog.json"
PROVENANCE = "provenance.json"


def unique(items):
    values = dict(items)
    if len(values) != len(items):
        raise ValueError("duplicate JSON key")
    return values


def invalid_number(value):
    raise ValueError(f"invalid JSON number {value}")


def read_json(path):
    return json.loads(
        path.read_text(encoding="utf-8"),
        object_pairs_hook=unique,
        parse_constant=invalid_number,
    )


def encode(data):
    return (json.dumps(data, indent=2, allow_nan=False) + "\n").encode()


def validate(catalog, provenance):
    schema = read_json(ROOT / "schema/catalog.schema.json")
    Draft202012Validator(schema).validate(catalog)
    Draft202012Validator(schema["$defs"]["provenance"]).validate(provenance)
    # A finite decimal token may also overflow a Python float.
    encode(catalog)
    definitions = catalog["definitions"]
    ids = [d["glyphID"] for d in definitions]
    assets = [row["glyphID"] for row in catalog["assetOnly"]]
    if (
        len(ids) != len(set(ids))
        or "terminal" not in ids
        or len(assets) != len(set(assets))
    ):
        raise ValueError("duplicate glyph or missing terminal")
    if assets not in ([], ["placeholder"]) or set(ids).intersection(assets):
        raise ValueError("unknown or overlapping asset-only ID")
    if "placeholder" not in ids + assets:
        raise ValueError("missing placeholder asset")
    for entry in definitions:
        for role in ("backgroundGradient", "foregroundGradient"):
            gradient = entry[role]
            if gradient is None:
                continue
            stops = gradient["stops"]
            index = gradient["primaryStopIndex"]
            if index is not None and not 0 <= index < len(stops):
                raise ValueError(f"invalid primary stop of {entry['glyphID']}")
            if any(a["location"] > b["location"] for a, b in zip(stops, stops[1:])):
                raise ValueError(f"nonmonotone stops of {entry['glyphID']}")


def load_pair(directory):
    if directory.is_symlink() or any(p.is_symlink() for p in directory.iterdir()):
        raise ValueError("snapshot symlinks are not supported")
    if {p.name for p in directory.iterdir()} != {CATALOG, PROVENANCE}:
        raise ValueError(f"expected exactly {CATALOG} and {PROVENANCE} in {directory}")
    pair = read_json(directory / CATALOG), read_json(directory / PROVENANCE)
    validate(*pair)
    return pair


def exchange(new, old):
    # The driver runs on Linux. An unsupported filesystem fails with the old pair intact.
    renameat2 = ctypes.CDLL(None, use_errno=True).renameat2
    renameat2.argtypes = (
        ctypes.c_int,
        ctypes.c_char_p,
        ctypes.c_int,
        ctypes.c_char_p,
        ctypes.c_uint,
    )
    if renameat2(
        -100, os.fsencode(new), -100, os.fsencode(old), 2
    ):  # AT_FDCWD, RENAME_EXCHANGE
        errno = ctypes.get_errno()
        raise OSError(errno, os.strerror(errno))


def publish(directory, catalog, provenance):
    validate(catalog, provenance)
    if directory.is_symlink():
        raise ValueError("refusing to replace a symlink")
    directory.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(
        dir=directory.parent, prefix=".rex-snapshot-"
    ) as tmp:
        stage = Path(tmp) / "pair"
        stage.mkdir()
        (stage / CATALOG).write_bytes(encode(catalog))
        (stage / PROVENANCE).write_bytes(encode(provenance))
        load_pair(stage)
        if directory.exists():
            load_pair(directory)  # Do not remove an unrelated file in the destination.
            exchange(stage, directory)
        else:
            stage.rename(directory)
