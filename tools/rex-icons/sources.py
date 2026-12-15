"""Content-addressed publisher files. Only the explicit fetch command can use the network."""

import os
import re
import stat
import subprocess
import tempfile
from concurrent.futures import ThreadPoolExecutor
from io import BytesIO
from pathlib import Path
from urllib.parse import urlsplit
from zipfile import ZipFile

from catalog import PROJECT, digest, need, roles

CACHE = Path.home() / ".cache/velo/rex-icons/v1"
FILE_LIMIT = 2 << 20
ARCHIVE_LIMIT = 48 << 20
BASH_REFERENCE = {
    "artworkUrl": "https://raw.githubusercontent.com/odb/official-bash-logo/"
    "e44dab9f89aadd410ff04825b2692eab16711211/assets/Logos/Icons/PNG/128x128.png",
    "artworkSha256": "8dc6ed665eae52b9008a68cc4dfaa940b53fbd5da5cce500e22ee305cd5dcb3b",
}


def public(url):
    parts = urlsplit(url)
    need(
        parts.scheme == "https"
        and parts.hostname
        and not parts.username
        and not parts.password
        and parts.port in (None, 443)
        and not parts.fragment
        and not re.search(r"[\s\\]", url),
        f"expected an absolute publisher HTTPS URL: {url!r}",
    )
    host = parts.hostname.lower()
    need(
        host != "localhost"
        and "." in host
        and not host.endswith((".localhost", ".internal", ".local"))
        and not re.fullmatch(r"[0-9.:]+", host),
        f"expected a public hostname: {host}",
    )


def files(shapes):
    for key, row in sorted(shapes.items()):
        if row["review"] != "verified" or "artworkUrl" not in row:
            continue
        for role, data in roles(row):
            yield key, role, data
        if key == "bash":
            yield key, "reference", BASH_REFERENCE


def location(cache, item):
    path = cache.resolve()
    need(not path.is_relative_to(PROJECT.resolve()), "keep publisher sources outside the checkout")
    sig = item["archive"]["sha256"] if "archive" in item else item["artworkSha256"]
    need(re.fullmatch("[a-f0-9]{64}", sig), "invalid source digest")
    file = path / sig
    need(not file.is_symlink(), f"symlink in artwork cache: {sig}")
    return file


def read_pin(file, limit):
    need(
        file.is_file() and file.stat().st_size <= limit,
        f"missing or oversized publisher file: {file.name}. Run generate.py fetch first",
    )
    data = file.read_bytes()
    need(digest(data) == file.name, f"cache digest mismatch: {file.name}")
    return data


def archive_member(archive, member):
    with ZipFile(BytesIO(archive)) as source:
        entries = source.infolist()
        need(len(entries) <= 4096, "too many archive entries")
        names = set()
        for info in entries:
            name = info.filename
            bare = name.removesuffix("/")
            need(
                name == info.orig_filename
                and "\\" not in name
                and ":" not in name
                and not {"", ".", ".."}.intersection(bare.split("/"))
                and bare not in names,
                f"unsafe or duplicate archive member: {name!r}",
            )
            names.add(bare)
            mode = stat.S_IFMT(info.external_attr >> 16)
            need(
                mode in (0, stat.S_IFDIR if info.is_dir() else stat.S_IFREG)
                and not info.flag_bits & 1,
                f"non-regular or encrypted entry: {name}",
            )
        need(member in names, f"missing member: {member}")
        info = source.getinfo(member)
        need(
            not info.is_dir() and 0 < info.file_size <= FILE_LIMIT, f"invalid member size: {member}"
        )
        with source.open(info) as stream:
            value = stream.read(FILE_LIMIT + 1)
        need(len(value) == info.file_size, "archive size mismatch")
        return value


def original(cache, item):
    file = location(cache, item)
    if "archive" in item:
        data = archive_member(read_pin(file, ARCHIVE_LIMIT), item["archive"]["member"])
        need(digest(data) == item["artworkSha256"], "archive member digest mismatch")
        return data
    return read_pin(file, FILE_LIMIT)


def fetch(cache, shapes):
    targets = {}
    for _, _, item in files(shapes):
        url = item["artworkUrl"]
        public(url)
        path = location(cache, item)
        targets[path] = url, ARCHIVE_LIMIT if "archive" in item else FILE_LIMIT
    cache.mkdir(parents=True, exist_ok=True)

    def one(entry):
        path, (url, limit) = entry
        if path.exists():
            read_pin(path, limit)
            return False
        # curl defaults, credentials and non-HTTPS redirects are disabled.
        with tempfile.TemporaryDirectory(dir=cache) as scratch:
            dest = Path(scratch) / path.name
            subprocess.run(
                [
                    "curl",
                    "-q",
                    "-fsSL",
                    "--proto",
                    "=https",
                    "--proto-redir",
                    "=https",
                    "--max-redirs",
                    "5",
                    "--retry",
                    "2",
                    "--connect-timeout",
                    "10",
                    "--max-time",
                    "45",
                    "--max-filesize",
                    str(limit),
                    "--output",
                    str(dest),
                    "--",
                    url,
                ],
                check=True,
                timeout=155,
            )
            read_pin(dest, limit)
            os.replace(dest, path)
            return True

    with ThreadPoolExecutor(max_workers=6) as pool:
        count = sum(pool.map(one, targets.items()))
    for _, _, item in files(shapes):
        original(cache, item)
    print(f"Verified {len(targets)} publisher downloads, fetched {count}")
