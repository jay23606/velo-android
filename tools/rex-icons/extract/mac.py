"""Runs via SSH on a Mac. Send only an inventory, provenance and the signed executable."""

import base64
import contextlib
import hashlib
import json
import os
from pathlib import Path
import plistlib
import re
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET

FEED = "https://blob.superlogical.com/public/rex-app/{}-arm64/"
SPARKLE = "{http://www.andymatuschak.org/xml-namespaces/sparkle}"
# SUPublicEDKey from the signed Rex 1.0.1 application. Verify before mounting.
VERIFY = """
import CryptoKit
import Foundation
let key = try Curve25519.Signing.PublicKey(rawRepresentation: Data(base64Encoded:
    "jG2oqfrStpD6pfzWIBAHHbER3yTLaZWToni8eZiBzxE=")!)
let sig = Data(base64Encoded: CommandLine.arguments[1])!
let file = try Data(contentsOf: URL(fileURLWithPath: CommandLine.arguments[2]))
if !key.isValidSignature(sig, for: file) { exit(1) }
"""
MAX_IMAGE = 256 * 1024 * 1024


def checked(*args, **kwargs):
    return subprocess.run(args, check=True, stdout=subprocess.PIPE, **kwargs).stdout


def enclosure(channel, data):
    if channel not in ("stable", "preview", "snapshot"):
        raise ValueError("unknown channel")
    if len(data) > 4 * 1024 * 1024 or b"<!DOCTYPE" in data.upper():
        raise ValueError("invalid appcast")
    items = ET.fromstring(data.decode("utf-8")).findall("./channel/item")
    if not items:
        raise ValueError("no build in appcast")
    item = max(items, key=lambda i: int(i.findtext(SPARKLE + "version")))
    build = item.findtext(SPARKLE + "version")
    version = item.findtext(SPARKLE + "shortVersionString")
    (entry,) = item.findall("enclosure")  # Deltas are children of sparkle:deltas.
    url = entry.attrib["url"]
    size = int(entry.attrib["length"])
    signature = entry.attrib[SPARKLE + "edSignature"]
    if (
        not re.fullmatch(
            re.escape(FEED.format(channel)) + r"Rex-[a-zA-Z0-9_.-]+\.dmg", url
        )
        or not 0 < size <= MAX_IMAGE
        or len(base64.b64decode(signature, validate=True)) != 64
    ):
        raise ValueError("unsupported signed disk image enclosure")
    return url, size, signature, build, version


def download(url, limit):
    return checked(
        "/usr/bin/curl",
        "-q",
        "--fail",
        "--silent",
        "--show-error",
        "--proto",
        "=https",
        "--location",
        "--max-redirs",
        "3",
        "--proto-redir",
        "=https",
        "--max-time",
        "180",
        "--max-filesize",
        str(limit),
        url,
        timeout=195,
    )


@contextlib.contextmanager
def bundle(options):
    channel = options["channel"]
    if channel == "installed":
        app = Path(options["app"])
        if not app.is_absolute() or app.suffix != ".app":
            raise ValueError("expected an absolute .app path")
        yield app, None
        return
    if channel not in ("stable", "preview", "snapshot"):
        raise ValueError("unknown channel")
    feed = download(FEED.format(channel) + "appcast.xml", 4 * 1024 * 1024)
    url, size, sig, build, version = enclosure(channel, feed)
    with tempfile.TemporaryDirectory(prefix="velo-rex-icons-") as tmp:
        image, mount = Path(tmp) / "Rex.dmg", Path(tmp) / "volume"
        image.write_bytes(download(url, size))
        if image.stat().st_size != size:
            raise ValueError("truncated disk image")
        checked("/usr/bin/swift", "-", sig, image, input=VERIFY.encode(), timeout=120)
        mount.mkdir()
        attached = False
        try:
            checked(
                "/usr/bin/hdiutil",
                "attach",
                "-readonly",
                "-nobrowse",
                "-noautoopen",
                "-mountpoint",
                mount,
                image,
                timeout=90,
            )
            attached = True
            yield mount / "Rex.app", (build, version)
        finally:
            if attached or os.path.ismount(mount):
                checked("/usr/bin/hdiutil", "detach", mount, timeout=90)


def inspect(app, expected, channel, previous):
    # No launch, debugger, asset export or transfer of Assets.car.
    checked(
        "/usr/bin/codesign",
        "--verify",
        "--strict",
        '-R=anchor apple generic and certificate leaf[subject.OU] = "AG92C3PT77"',
        app,
    )
    root = app / "Contents"
    info = plistlib.loads((root / "Info.plist").read_bytes())
    if (
        info["CFBundleIdentifier"] != "com.superlogical.rex"
        or info["CFBundleExecutable"] != "Rex"
    ):
        raise ValueError("unexpected bundle identity")
    build, version = info["CFBundleVersion"], info["CFBundleShortVersionString"]
    if expected and (build, version) != expected:
        raise ValueError("bundle does not match appcast")
    binary = root / "MacOS/Rex"
    assets = (
        root
        / "Resources/SuperBlockIcons_SuperBlockIcons.bundle/Contents/Resources/Assets.car"
    )
    if binary.stat().st_size > MAX_IMAGE or assets.stat().st_size > MAX_IMAGE:
        raise ValueError("unsupported bundle file size")
    executable = binary.read_bytes()
    car_hash = hashlib.sha256(assets.read_bytes()).hexdigest()
    provenance = dict(
        rexVersion=version,
        build=build,
        channel=channel,
        binarySha256=hashlib.sha256(executable).hexdigest(),
        assetsCarSha256=car_hash,
    )
    if previous and all(
        previous[k] == provenance[k]
        for k in ("build", "binarySha256", "assetsCarSha256")
    ):
        return {"provenance": provenance}, b""
    rows = json.loads(checked("/usr/bin/assetutil", "--info", assets))
    names = {row.get("Name", "") for row in rows}
    checked("/usr/bin/codesign", "--verify", "--strict", app)
    if (
        car_hash != hashlib.sha256(assets.read_bytes()).hexdigest()
        or executable != binary.read_bytes()
    ):
        raise ValueError("bundle changed during inspection")

    def ids(prefix):
        return sorted(name[len(prefix) :] for name in names if name.startswith(prefix))

    return dict(
        provenance=provenance,
        glyphs=ids("block-glyph-"),
        silhouettes=ids("block-silhouette-"),
    ), executable


def main():
    options = json.loads(base64.b64decode(sys.argv[1], validate=True))
    with bundle(options) as (app, expected):
        header, executable = inspect(
            app, expected, options["channel"], options["previous"]
        )
    # Finish detaching before sending the result. Failure cannot publish a partial bundle.
    sys.stdout.buffer.write(
        json.dumps(header, allow_nan=False).encode() + b"\n" + executable
    )


if __name__ == "__main__":
    main()
