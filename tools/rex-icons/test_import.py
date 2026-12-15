"""Failure and no-op cases for a real snapshot pair and the shipped credit inventory."""

import shutil
import tempfile
import unittest
from copy import deepcopy
from pathlib import Path
from unittest.mock import patch

from catalog import PROJECT, ROOT, TOOLS, ZIG, header, load_map
from extract import snapshot
from notices import verify_notices
from publication import MANIFEST, compare, install, manifest


class TestImport(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.mapping = load_map(ROOT / "shapes.json")
        cls.pair = snapshot.load_pair(ROOT / "snapshot")

    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name).resolve()
        self.folder = self.root / TOOLS / "snapshot"
        self.outputs = {ZIG: b"generated"}
        self.outputs[MANIFEST] = manifest(header(self.pair[1], self.mapping), self.outputs)

    def test_failed_first_generation_leaves_no_snapshot(self):
        with patch("publication.replace", side_effect=OSError), self.assertRaises(OSError):
            install(self.root, self.pair, self.outputs)
        self.assertFalse(self.folder.exists())

    def test_validated_no_op_preserves_file_times_and_failed_update_restores_pair(self):
        install(self.root, self.pair, self.outputs)

        def stamps():
            return {f: f.stat().st_mtime_ns for f in self.root.rglob("*") if f.is_file()}

        before = stamps()
        self.assertEqual([], install(self.root, self.pair, self.outputs))
        self.assertEqual(before, stamps())
        newer = deepcopy(self.pair)
        newer[1]["build"] = str(int(self.pair[1]["build"]) + 1)
        with patch("publication.publish", side_effect=OSError), self.assertRaises(OSError):
            install(self.root, newer, self.outputs)
        self.assertEqual(self.pair, snapshot.load_pair(self.folder))
        compare(self.root, self.outputs)

    def test_wrong_license_or_source_cannot_pass_with_matching_urls(self):
        at = Path("licenses/artwork")
        shutil.copytree(PROJECT / at, self.root / at)
        shapes = self.mapping["shapes"]
        art = {key for key, v in shapes.items() if v["review"] == "verified" and "artworkUrl" in v}
        verify_notices(self.root, shapes, art)
        with self.assertRaisesRegex(ValueError, "incorrect source"):
            bad = dict(shapes, htop=dict(shapes["htop"], artworkSha256="1" * 64))
            verify_notices(self.root, bad, art)
        path = self.root / at / "texts/CC-BY-3.0.txt"
        path.write_text("absent")
        with self.assertRaisesRegex(ValueError, "bundled text"):
            verify_notices(self.root, shapes, art)
        path.unlink()
        with self.assertRaisesRegex(ValueError, "inventory"):
            verify_notices(self.root, shapes, art)
