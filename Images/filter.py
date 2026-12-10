#!/usr/bin/env python3
"""Score pictures in Images/ for the 48 Eldridge home views.

A picture is ready for the frame when it is 16:9, at least 1920x1080, named in
lowercase words, and quiet enough in the top and bottom bands that a clock and
the app row stay readable. The same light (dark type) or the same dark (light
type) has to work in both bands.

    python3 Images/filter.py
    python3 Images/filter.py --sync-theme

The first command rewrites Images/manifest.json and eldridge/views/manifest.js.
--sync-theme also writes darkened JPEGs of the ready pictures into
eldridge/themes/frame/wallpapers/ and a captions.txt the launcher can show.
"""

from __future__ import annotations

import argparse
import io
import json
import re
import sys
import unicodedata
from pathlib import Path

try:
    from PIL import Image, ImageDraw
except ImportError:
    Image = None
    ImageDraw = None

ROOT = Path(__file__).resolve().parents[1]
IMAGES = ROOT / "Images"
MANIFEST = IMAGES / "manifest.json"
MANIFEST_JS = ROOT / "eldridge" / "views" / "manifest.js"
FRAME_WALLPAPERS = ROOT / "eldridge" / "themes" / "frame" / "wallpapers"

TARGET_ASPECT = 16 / 9
ASPECT_REJECT = 0.04
MIN_WIDTH = 1920
MIN_HEIGHT = 1080
SAMPLE_W = 96
SAMPLE_H = 54
CLOCK_ROWS = 12  # top 22% of the sample
DOCK_ROW = 42    # bottom 22% starts here
BAND_STD_MAX = 0.15
INK_RANGE = (0.68, 0.97)
PAPER_RANGE = (0.05, 0.34)
INK_IDEAL = 0.86
PAPER_IDEAL = 0.16
THEME_JPEG_LIMIT = 280 * 1024
NAME_RE = re.compile(r"^[a-z0-9]+(?:-[a-z0-9]+)*$")
PICTURE_EXT = {".png", ".jpg", ".jpeg", ".webp"}
IGNORE_NAMES = {"manifest.json", "manifest.js", "filter.py", "make_placeholders.py", "readme.md"}


def require_pillow():
    if Image is None:
        print(
            "Images/filter.py needs Pillow. Install it with: python3 -m pip install pillow",
            file=sys.stderr,
        )
        raise SystemExit(1)


def luminance(rgb):
    red, green, blue = (channel / 255 for channel in rgb[:3])
    return 0.2126 * red + 0.7152 * green + 0.0722 * blue


def suggest_name(stem):
    ascii_stem = unicodedata.normalize("NFKD", stem).encode("ascii", "ignore").decode()
    slug = re.sub(r"[^a-z0-9]+", "-", ascii_stem.lower()).strip("-")
    return slug or "picture"


def title_from_stem(stem):
    words = [word for word in stem.replace("_", "-").split("-") if word]
    if not words:
        return "Picture"
    return words[0].capitalize() + "".join(" " + word for word in words[1:])


def band_stats(pixels, width, y0, y1):
    values = []
    for y in range(y0, y1):
        row = pixels[y * width:(y + 1) * width]
        values.extend(luminance(pixel) for pixel in row)
    mean = sum(values) / len(values)
    variance = sum((value - mean) ** 2 for value in values) / len(values)
    return mean, variance ** 0.5


def mode_fits(mean, std, mode):
    if std > BAND_STD_MAX:
        return False
    low, high = INK_RANGE if mode == "ink" else PAPER_RANGE
    return low <= mean <= high


def score_picture(width, height, clock, dock, overlay, name_ok):
    aspect_error = abs((width / height) - TARGET_ASPECT) / TARGET_ASPECT
    aspect_points = 30 * max(0.0, 1 - aspect_error / 0.02)
    resolution_points = 25 if width >= MIN_WIDTH and height >= MIN_HEIGHT else 0
    ideal = INK_IDEAL if overlay == "ink" else PAPER_IDEAL
    mean = (clock[0] + dock[0]) / 2
    std = (clock[1] + dock[1]) / 2
    mean_points = 20 * max(0.0, 1 - abs(mean - ideal) / 0.20)
    quiet_points = 15 * max(0.0, 1 - std / BAND_STD_MAX)
    name_points = 10 if name_ok else 0
    return round(aspect_points + resolution_points + mean_points + quiet_points + name_points, 1)


def judge(path):
    """One picture's manifest entry, ready or not."""
    require_pillow()
    stem = path.stem
    suggested = suggest_name(stem) + path.suffix.lower().replace(".jpeg", ".jpg")
    name_ok = bool(NAME_RE.fullmatch(stem))
    entry = {
        "file": path.name,
        "title": title_from_stem(suggest_name(stem) if not name_ok else stem),
        "width": 0,
        "height": 0,
        "aspect": None,
        "overlay": None,
        "brightness": None,
        "contrast": None,
        "score": 0,
        "name_ok": name_ok,
        "suggested_name": suggested if not name_ok else path.name,
        "notes": [],
        "ready": False,
    }
    if path.suffix.lower() not in PICTURE_EXT:
        entry["notes"].append("use a PNG, JPEG or WebP")
        return entry
    try:
        with Image.open(path) as image:
            image = image.convert("RGB")
            width, height = image.size
            sample = image.resize((SAMPLE_W, SAMPLE_H), Image.Resampling.BOX)
            pixels = list(sample.get_flattened_data())
    except Exception as error:  # a torn download should be reported, not crash the scan
        entry["notes"].append(f"could not read the picture ({error.__class__.__name__})")
        return entry

    entry["width"] = width
    entry["height"] = height
    aspect = width / height if height else 0
    entry["aspect"] = round(aspect, 4)
    if height == 0 or abs(aspect - TARGET_ASPECT) / TARGET_ASPECT > ASPECT_REJECT:
        entry["notes"].append("aspect is outside 4% of 16:9")
    if width < MIN_WIDTH or height < MIN_HEIGHT:
        entry["notes"].append(f"below {MIN_WIDTH}x{MIN_HEIGHT}")

    clock = band_stats(pixels, SAMPLE_W, 0, CLOCK_ROWS)
    dock = band_stats(pixels, SAMPLE_W, DOCK_ROW, SAMPLE_H)
    entry["brightness"] = round((clock[0] + dock[0]) / 2, 4)
    entry["contrast"] = round((clock[1] + dock[1]) / 2, 4)

    ink = mode_fits(clock[0], clock[1], "ink") and mode_fits(dock[0], dock[1], "ink")
    paper = mode_fits(clock[0], clock[1], "paper") and mode_fits(dock[0], dock[1], "paper")
    if ink:
        entry["overlay"] = "ink"
    elif paper:
        entry["overlay"] = "paper"
    else:
        if clock[1] > BAND_STD_MAX or dock[1] > BAND_STD_MAX:
            entry["notes"].append("the clock or app band is too busy for type")
        else:
            entry["notes"].append("the clock and app bands are neither light enough for dark type nor dark enough for light type")

    if not name_ok:
        entry["notes"].append(f"rename to {entry['suggested_name']}")

    hard = [
        note for note in entry["notes"]
        if not note.startswith("rename to")
    ]
    if entry["overlay"] and not hard:
        entry["score"] = score_picture(width, height, clock, dock, entry["overlay"], name_ok)
        entry["ready"] = name_ok
        entry["status"] = "ready" if name_ok else "review"
    else:
        entry["status"] = "rejected"
    return entry


def scan(folder):
    """{'ready', 'review', 'rejected'} for the pictures directly inside folder."""
    folder = Path(folder)
    ready, review, rejected = [], [], []
    if not folder.is_dir():
        return {"ready": ready, "review": review, "rejected": rejected}
    for path in sorted(folder.iterdir()):
        if not path.is_file() or path.name.startswith("."):
            continue
        if path.name.lower() in IGNORE_NAMES:
            continue
        if path.suffix.lower() not in PICTURE_EXT and path.suffix.lower() not in {".gif", ".heic", ".tif", ".tiff", ".bmp"}:
            continue
        entry = judge(path)
        status = entry.pop("status", "rejected")
        entry.pop("ready", None)
        if status == "ready":
            ready.append(entry)
        elif status == "review":
            review.append(entry)
        else:
            rejected.append(entry)
    ready.sort(key=lambda item: (-item["score"], item["file"]))
    review.sort(key=lambda item: item["file"])
    rejected.sort(key=lambda item: item["file"])
    return {"ready": ready, "review": review, "rejected": rejected}


def manifest_document(result):
    return {
        "version": 1,
        "rules": {
            "aspect": "16:9",
            "aspect_tolerance": ASPECT_REJECT,
            "min_width": MIN_WIDTH,
            "min_height": MIN_HEIGHT,
            "formats": ["png", "jpeg", "webp"],
            "overlay": "top 22% and bottom 22% share one readable ground: ink (dark type on a light band) or paper (light type on a dark band)",
            "naming": "lowercase-words.png",
        },
        "ready": result["ready"],
        "review": result["review"],
        "rejected": result["rejected"],
    }


def write_manifest(result, json_path=MANIFEST, js_path=MANIFEST_JS):
    document = manifest_document(result)
    json_path = Path(json_path)
    js_path = Path(js_path)
    json_path.parent.mkdir(parents=True, exist_ok=True)
    js_path.parent.mkdir(parents=True, exist_ok=True)
    text = json.dumps(document, indent=2) + "\n"
    json_path.write_text(text, encoding="utf-8")
    js_path.write_text(
        "/* Generated by Images/filter.py. The frame view reads this. */\n"
        "window.ELDRIDGE_MANIFEST = " + text + ";\n",
        encoding="utf-8",
    )
    return document


def darken_for_launcher(image):
    """Pull a light study down so the launcher's light type still reads."""
    image = image.convert("RGB")
    veil = Image.new("RGB", image.size, (14, 13, 12))
    darkened = Image.blend(image, veil, 0.78)
    # A short veil at the top and bottom, where the clock and the dock sit.
    width, height = darkened.size
    shade = Image.new("RGBA", darkened.size, (0, 0, 0, 0))
    pen = ImageDraw.Draw(shade)
    pen.rectangle((0, 0, width, int(height * 0.22)), fill=(8, 8, 8, 70))
    pen.rectangle((0, int(height * 0.72), width, height), fill=(8, 8, 8, 80))
    return Image.alpha_composite(darkened.convert("RGBA"), shade).convert("RGB")


def save_jpeg_under(image, path, limit=THEME_JPEG_LIMIT):
    quality = 86
    payload = None
    while quality >= 50:
        buffer = io.BytesIO()
        image.save(buffer, format="JPEG", quality=quality, optimize=True, progressive=True)
        payload = buffer.getvalue()
        if len(payload) <= limit:
            break
        quality -= 6
    Path(path).write_bytes(payload)
    return len(payload)


def sync_theme(folder, wallpapers_dir, result=None):
    """Darkened 1920x1080 JPEGs and captions.txt for the frame theme."""
    require_pillow()
    folder = Path(folder)
    wallpapers_dir = Path(wallpapers_dir)
    if result is None:
        result = scan(folder)
    wallpapers_dir.mkdir(parents=True, exist_ok=True)
    for stale in wallpapers_dir.glob("*"):
        if stale.is_file():
            stale.unlink()
    captions = []
    written = []
    for index, item in enumerate(result["ready"], start=1):
        source = folder / item["file"]
        with Image.open(source) as image:
            image = image.convert("RGB")
            scale = max(MIN_WIDTH / image.width, MIN_HEIGHT / image.height)
            resized = image.resize(
                (max(MIN_WIDTH, round(image.width * scale)), max(MIN_HEIGHT, round(image.height * scale))),
                Image.Resampling.LANCZOS,
            )
            left = max(0, (resized.width - MIN_WIDTH) // 2)
            top = max(0, (resized.height - MIN_HEIGHT) // 2)
            cropped = resized.crop((left, top, left + MIN_WIDTH, top + MIN_HEIGHT))
            darkened = darken_for_launcher(cropped)
        name = f"{index:02d}-{suggest_name(Path(item['file']).stem)}.jpg"
        destination = wallpapers_dir / name
        size = save_jpeg_under(darkened, destination)
        captions.append(f"{name}\t{item['title']}")
        written.append({"file": name, "bytes": size, "source": item["file"]})
    (wallpapers_dir / "captions.txt").write_text(
        "\n".join(captions) + ("\n" if captions else ""),
        encoding="utf-8",
    )
    return written


def main(argv=None):
    parser = argparse.ArgumentParser(description="Score Images/ for the 48 Eldridge views.")
    parser.add_argument("--images", default=str(IMAGES), help="folder to scan")
    parser.add_argument("--manifest", default=str(MANIFEST), help="JSON manifest path")
    parser.add_argument("--manifest-js", default=str(MANIFEST_JS), help="JS manifest the views load")
    parser.add_argument("--sync-theme", action="store_true", help="also refresh the frame theme wallpapers")
    parser.add_argument("--theme-dir", default=str(FRAME_WALLPAPERS), help="frame theme wallpapers folder")
    args = parser.parse_args(argv)
    result = scan(args.images)
    document = write_manifest(result, Path(args.manifest), Path(args.manifest_js))
    print(
        f"ready {len(document['ready'])}  review {len(document['review'])}  "
        f"rejected {len(document['rejected'])}  -> {args.manifest}"
    )
    for item in document["ready"]:
        print(f"  ready   {item['score']:5.1f}  {item['overlay']:5}  {item['file']}")
    for item in document["review"]:
        print(f"  review         {item['file']}: {'; '.join(item['notes'])}")
    for item in document["rejected"]:
        print(f"  rejected       {item['file']}: {'; '.join(item['notes'])}")
    if args.sync_theme:
        written = sync_theme(args.images, args.theme_dir, result)
        print(f"frame theme: {len(written)} wallpaper(s) in {args.theme_dir}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
