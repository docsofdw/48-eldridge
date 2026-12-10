"""The Images/ filter that feeds the 48 Eldridge frame.

Ready pictures are 16:9, at least 1920x1080, named in lowercase words, and quiet
in the clock band and the app band. The suite draws tiny fixtures with Pillow
and skips itself when Pillow is not installed, the same way the picture checks
do when the optional extra is absent.

Run from the repository root: python3 -m unittest tests.test_images_filter -v
"""

import importlib.util
import json
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]

try:
    from PIL import Image, ImageDraw
except ImportError:
    Image = None
    ImageDraw = None


def load_filter():
    path = ROOT / "Images" / "filter.py"
    spec = importlib.util.spec_from_file_location("eldridge_images_filter", path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def fill(path, size, color):
    image = Image.new("RGB", size, color)
    image.save(path)


def gradient(path, size, top, bottom):
    width, height = size
    image = Image.new("RGB", (1, height))
    pixels = image.load()
    for y in range(height):
        t = y / max(1, height - 1)
        pixels[0, y] = tuple(round(top[i] + (bottom[i] - top[i]) * t) for i in range(3))
    image.resize(size, Image.Resampling.BILINEAR).save(path)


class FilterTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        if Image is None:
            raise unittest.SkipTest("Pillow is not installed; Images/filter.py needs it")
        cls.mod = load_filter()

    def test_a_quiet_16_by_9_paper_field_is_ready(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "morning-mist.png"
            gradient(path, (1920, 1080), (246, 243, 236), (232, 236, 236))
            entry = self.mod.judge(path)
            self.assertTrue(entry["ready"], entry["notes"])
            self.assertEqual("ink", entry["overlay"])
            self.assertGreaterEqual(entry["score"], 70)

    def test_a_quiet_dark_field_is_a_paper_overlay(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "night-stone.png"
            gradient(path, (1920, 1080), (28, 27, 25), (18, 20, 22))
            entry = self.mod.judge(path)
            self.assertTrue(entry["ready"], entry["notes"])
            self.assertEqual("paper", entry["overlay"])

    def test_a_square_and_a_small_frame_are_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            square = Path(tmp) / "square-crop.png"
            fill(square, (1000, 1000), (240, 236, 228))
            small = Path(tmp) / "small-frame.png"
            fill(small, (1280, 720), (240, 236, 228))
            result = self.mod.scan(tmp)
            rejected = {item["file"]: item for item in result["rejected"]}
            self.assertIn("square-crop.png", rejected)
            self.assertIn("small-frame.png", rejected)
            self.assertTrue(any("16:9" in note for note in rejected["square-crop.png"]["notes"]))
            self.assertTrue(any("1920x1080" in note for note in rejected["small-frame.png"]["notes"]))

    def test_a_mid_grey_field_is_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "muddy-grey.png"
            fill(path, (1920, 1080), (128, 128, 128))
            entry = self.mod.judge(path)
            self.assertFalse(entry["ready"])
            self.assertEqual("rejected", entry["status"])

    def test_a_busy_band_is_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "busy-band.png"
            image = Image.new("RGB", (1920, 1080), (244, 241, 234))
            draw = ImageDraw.Draw(image)
            for x in range(0, 1920, 160):
                draw.rectangle((x, 0, x + 80, 280), fill=(20, 20, 20))
                draw.rectangle((x, 800, x + 80, 1080), fill=(20, 20, 20))
            image.save(path)
            entry = self.mod.judge(path)
            self.assertEqual("rejected", entry["status"])
            self.assertTrue(any("busy" in note for note in entry["notes"]))

    def test_a_good_picture_with_a_bad_name_is_review(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "Lake House.PNG"
            fill(path, (1920, 1080), (244, 241, 234))
            result = self.mod.scan(tmp)
            self.assertEqual(result["ready"], [])
            self.assertEqual(1, len(result["review"]))
            self.assertEqual("lake-house.png", result["review"][0]["suggested_name"])

    def test_manifest_round_trip_and_theme_jpegs(self):
        with tempfile.TemporaryDirectory() as tmp:
            folder = Path(tmp) / "Images"
            folder.mkdir()
            gradient(folder / "still-pool.png", (1920, 1080), (236, 242, 242), (244, 240, 230))
            (folder / "notes.txt").write_text("not a picture\n", encoding="utf-8")
            manifest = Path(tmp) / "manifest.json"
            script = Path(tmp) / "manifest.js"
            theme = Path(tmp) / "wallpapers"
            result = self.mod.scan(folder)
            document = self.mod.write_manifest(result, manifest, script)
            self.assertEqual(["still-pool.png"], [item["file"] for item in document["ready"]])
            loaded = json.loads(manifest.read_text(encoding="utf-8"))
            self.assertEqual(loaded["ready"][0]["overlay"], "ink")
            js = script.read_text(encoding="utf-8")
            self.assertIn("window.ELDRIDGE_MANIFEST", js)
            written = self.mod.sync_theme(folder, theme, result)
            self.assertEqual(1, len(written))
            wallpaper = theme / written[0]["file"]
            self.assertTrue(wallpaper.is_file())
            self.assertLessEqual(wallpaper.stat().st_size, 280 * 1024)
            with Image.open(wallpaper) as image:
                self.assertEqual((1920, 1080), image.size)
            caption = (theme / "captions.txt").read_text(encoding="utf-8")
            self.assertIn("Still pool", caption)
            self.assertTrue(caption.split("\t", 1)[0].endswith(".jpg"))

    def test_shipped_placeholders_are_ready(self):
        result = self.mod.scan(ROOT / "Images")
        ready = {item["file"] for item in result["ready"]}
        for name in (
            "still-pool.png",
            "stone-wash.png",
            "morning-mist.png",
            "slate-tide.png",
            "quiet-ripple.png",
            "paper-field.png",
        ):
            self.assertIn(name, ready, result)


if __name__ == "__main__":
    unittest.main()
