"""Validate the manifest and the private theme builder without network access."""
from collections import Counter
import hashlib
import json
from pathlib import Path
import tempfile
import unittest

from eldridge.landmarks import build


class LandmarksTest(unittest.TestCase):
    def test_manifest(self):
        rows = json.loads(build.PHOTOS.read_text(encoding="utf-8"))
        self.assertEqual(Counter(r["mood"] for r in rows), {m: 16 for m in build.MOODS})
        for field in ("file", "sha256", "source", "url", "caption"):
            self.assertEqual(len({r[field] for r in rows}), 48)
        for row in rows:
            self.assertRegex(row["sha256"], r"^[0-9a-f]{64}$")
            self.assertRegex(row["source"], r"^https://commons\.wikimedia\.org/wiki/File:")
            self.assertRegex(row["url"], r"^https://thumb\.wikimedia\.org/wikipedia/commons/thumb/")
            self.assertTrue(row["artist"] and row["license"] and row["terms"].startswith("https://"))
            self.assertLessEqual(len(row["caption"]), 44)

    def test_cache_rejects_changed_contents(self):
        with tempfile.TemporaryDirectory() as tmp:
            cache = Path(tmp)
            raw = b"\xff\xd8test"
            digest = hashlib.sha256(raw).hexdigest()
            (cache / digest).write_bytes(raw)
            self.assertEqual(build.download({"sha256": digest}, cache), raw)
            (cache / digest).write_bytes(raw + b"x")
            with self.assertRaises(ValueError):
                build.download({"sha256": digest, "caption": "test"}, cache)

    def test_no_overwrite(self):
        with tempfile.TemporaryDirectory() as tmp:
            with self.assertRaises(FileExistsError):
                build.build(Path(tmp), Path(tmp), Path(tmp))
