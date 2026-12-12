"""Build a private Landmarks rotation locally. Does not talk to Android."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import shutil
import tempfile
import time
import subprocess

PHOTOS = Path(__file__).with_name("photos.json")
MOODS = ("morning", "evening", "night")


def download(row, cache):
    name = row["sha256"]
    if not re.fullmatch(r"[a-f0-9]{64}", name):
        raise ValueError("Invalid digest")
    target = cache / name
    if not target.exists():
        if not row["url"].startswith("https://thumb.wikimedia.org/wikipedia/commons/thumb/"):
            raise ValueError("Expected a Wikimedia Commons thumbnail")
        # Use the host certificate store, including on macOS Python installs without a CA bundle.
        data = subprocess.check_output([
            "curl", "--fail", "--silent", "--show-error", "--location", "--proto", "=https",
            "--retry", "2", "--max-time", "45", "--max-filesize", "10485760",
            "--user-agent", "EldridgeGalleryPreview/1.0 (https://github.com/docsofdw/48-eldridge)",
            row["url"],
        ])
        time.sleep(1)
    else:
        data = target.read_bytes()
    if not data.startswith(b"\xff\xd8") or hashlib.sha256(data).hexdigest() != name:
        raise ValueError(f"Unexpected image for {row['caption']}. Check the source before updating the digest.")
    if not target.exists():
        target.write_bytes(data)
    return data


def build(base, output, cache):
    if output.exists():
        raise FileExistsError(f"Choose an unused output directory: {output}")
    config = json.loads((base / "config.json").read_text(encoding="utf-8"))
    groups = config["wallpaper_moods"]
    names = [name for mood in MOODS for name in groups[mood]]
    if any(len(groups[m]) != 4 for m in MOODS) or len(set(names)) != 12:
        raise ValueError("Expected four distinct local pictures per mood")
    rows = json.loads(PHOTOS.read_text(encoding="utf-8"))
    originals = base / "wallpapers"
    captions = dict(line.split("\t", 1) for line in
                    (originals / "captions.txt").read_text(encoding="utf-8").splitlines()
                    if "\t" in line and not line.startswith("#"))
    cache.mkdir(parents=True, exist_ok=True)
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=output.parent) as tmp:
        dest = Path(tmp) / "gallery"
        images = dest / "wallpapers"
        images.mkdir(parents=True)
        credits = ["# Additional photographs", "", "Unmodified Wikimedia Commons thumbnails.", ""]
        for name in names:
            if not re.fullmatch(r"[A-Za-z0-9_-]+[.]jpg", name) or not captions.get(name):
                raise ValueError("Expected a captioned local JPEG")
            shutil.copyfile(originals / name, images / name)
        for row in rows:
            name = row["file"]
            if not re.fullmatch(r"[0-9]{2}-gallery[.]jpg", name) or name in names:
                raise ValueError("Invalid or duplicate image name")
            groups[row["mood"]].append(name)
            names.append(name)
            captions[name] = row["caption"]
            (images / name).write_bytes(download(row, cache))
            credits.append(f"- [{name}]({row['source']}) by {row['artist']} "
                           f"([{row['license']}]({row['terms']}))")
        if any(len(groups[m]) != 20 for m in MOODS):
            raise ValueError("Expected twenty pictures per mood")
        (images / "captions.txt").write_text("".join(f"{n}\t{captions[n]}\n" for n in names), encoding="utf-8")
        (dest / "CREDITS.md").write_text("\n".join(credits) + "\n", encoding="utf-8")
        (dest / "config.json").write_text(json.dumps(config, indent=2) + "\n", encoding="utf-8")
        dest.rename(output)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("base", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--cache", type=Path, default=Path("work/landmarks-cache"))
    args = parser.parse_args()
    build(args.base, args.output, args.cache)
