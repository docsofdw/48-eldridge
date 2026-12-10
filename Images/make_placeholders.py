#!/usr/bin/env python3
"""Draw the starter pictures for Images/ and the stone wallpapers for each theme.

Gradients and a few hairlines, made here. No photographs.

    python3 Images/make_placeholders.py
"""

from __future__ import annotations

import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "Images"))

from filter import (  # noqa: E402  the scorer lives beside this script
    FRAME_WALLPAPERS,
    IMAGES,
    MIN_HEIGHT,
    MIN_WIDTH,
    require_pillow,
    save_jpeg_under,
    scan,
    sync_theme,
    write_manifest,
)

try:
    from PIL import Image, ImageDraw
except ImportError:
    Image = None
    ImageDraw = None

W, H = MIN_WIDTH, MIN_HEIGHT


def lerp(a, b, t):
    return tuple(round(a[i] + (b[i] - a[i]) * t) for i in range(3))


def vertical_gradient(size, stops):
    """stops: list of (position 0-1, rgb)."""
    width, height = size
    column = Image.new("RGB", (1, height))
    pixels = column.load()
    ordered = sorted(stops)
    for y in range(height):
        t = y / (height - 1)
        for index in range(len(ordered) - 1):
            t0, c0 = ordered[index]
            t1, c1 = ordered[index + 1]
            if t0 <= t <= t1:
                span = (t - t0) / (t1 - t0) if t1 != t0 else 0
                pixels[0, y] = lerp(c0, c1, span)
                break
        else:
            pixels[0, y] = ordered[-1][1]
    return column.resize((width, height), Image.Resampling.BILINEAR)


def radial_glow(base, center, radius, color, alpha):
    """A soft disc, drawn small and scaled so the edge falls off."""
    stamp = Image.new("RGBA", (128, 128), (0, 0, 0, 0))
    pixels = stamp.load()
    for y in range(128):
        for x in range(128):
            dx = (x + 0.5) / 128 - 0.5
            dy = (y + 0.5) / 128 - 0.5
            dist = (dx * dx + dy * dy) ** 0.5
            if dist >= 0.5:
                continue
            falloff = (1 - dist / 0.5) ** 2
            pixels[x, y] = (*color, int(alpha * falloff))
    disc = stamp.resize((radius * 2, radius * 2), Image.Resampling.LANCZOS)
    layer = Image.new("RGBA", base.size, (0, 0, 0, 0))
    layer.paste(disc, (center[0] - radius, center[1] - radius), disc)
    return Image.alpha_composite(base.convert("RGBA"), layer)


def paper(stops):
    return vertical_gradient((W, H), stops)


def save_png(image, path):
    Path(path).parent.mkdir(parents=True, exist_ok=True)
    image.convert("RGB").save(path, format="PNG", optimize=True)


def still_pool():
    image = paper([(0, (232, 239, 239)), (0.55, (243, 240, 232)), (1, (236, 232, 222))])
    draw = ImageDraw.Draw(image)
    cx, cy, r = 980, 470, 280
    draw.ellipse((cx - r, cy - r, cx + r, cy + r), outline=(60, 110, 115), width=2)
    draw.ellipse((cx - 8, cy - 8, cx + 8, cy + 8), outline=(26, 25, 22), width=2)
    return image


def stone_wash():
    return paper([(0, (247, 244, 238)), (0.42, (236, 230, 218)), (0.43, (214, 206, 192)), (1, (232, 226, 214))])


def morning_mist():
    image = paper([(0, (236, 232, 224)), (1, (226, 232, 232))])
    image = radial_glow(image, (1180, 340), 420, (243, 230, 210), 150)
    return image.convert("RGB")


def slate_tide():
    image = Image.new("RGB", (W, H), (243, 240, 232))
    draw = ImageDraw.Draw(image)
    bands = [
        (0, 180, (246, 243, 236)),
        (180, 420, (236, 239, 239)),
        (420, 640, (232, 226, 214)),
        (640, 860, (239, 236, 228)),
        (860, H, (228, 234, 234)),
    ]
    for top, bottom, color in bands:
        draw.rectangle((0, top, W, bottom), fill=color)
    return image


def quiet_ripple():
    image = paper([(0, (244, 241, 234)), (1, (236, 240, 240))])
    draw = ImageDraw.Draw(image)
    cx, cy = 960, 500
    for radius in (120, 200, 290, 390):
        draw.ellipse(
            (cx - radius, cy - int(radius * 0.62), cx + radius, cy + int(radius * 0.62)),
            outline=(168, 190, 190),
            width=2,
        )
    return image


def paper_field():
    image = paper([(0, (246, 243, 236)), (1, (240, 236, 226))])
    draw = ImageDraw.Draw(image)
    draw.line((720, 180, 720, 900), fill=(60, 110, 115), width=2)
    return image


def theme_ground():
    return vertical_gradient((W, H), [(0, (22, 21, 19)), (1, (14, 13, 12))])


def grain(image, amount=10):
    """A little noise so a dark JPEG gradient does not band on the television."""
    base = image.convert("RGB")
    noise = Image.effect_noise(base.size, amount).convert("RGB")
    return Image.blend(base, noise, 0.045)


def save_theme_wallpaper(image, folder):
    folder = Path(folder)
    folder.mkdir(parents=True, exist_ok=True)
    save_jpeg_under(grain(image), folder / "wallpaper.jpg")


def draw_theme_wallpapers():
    themes = ROOT / "eldridge" / "themes"

    still = theme_ground()
    pen = ImageDraw.Draw(still)
    pen.ellipse((760, 250, 1160, 650), outline=(90, 122, 124), width=3)
    pen.ellipse((948, 438, 972, 462), fill=(232, 226, 214))
    save_theme_wallpaper(still, themes / "still")

    hour = theme_ground()
    pen = ImageDraw.Draw(hour)
    pen.line((760, 560, 1160, 560), fill=(127, 168, 170), width=3)
    save_theme_wallpaper(hour, themes / "hour")

    puzzle = vertical_gradient((W, H), [(0, (22, 21, 19)), (1, (16, 15, 14))])
    pen = ImageDraw.Draw(puzzle)
    pen.rounded_rectangle((460, 250, 1460, 780), radius=28, outline=(58, 56, 52), width=2)
    save_theme_wallpaper(puzzle, themes / "puzzle")

    ledger = theme_ground()
    pen = ImageDraw.Draw(ledger)
    for y in (430, 560, 690):
        pen.line((420, y, 1500, y), fill=(48, 46, 42), width=2)
    save_theme_wallpaper(ledger, themes / "ledger")

    weather = vertical_gradient((W, H), [(0, (18, 24, 26)), (1, (16, 15, 14))])
    weather = radial_glow(weather, (1320, 280), 360, (210, 214, 206), 160)
    save_theme_wallpaper(weather.convert("RGB"), themes / "weather")

    focus = vertical_gradient((W, H), [(0, (20, 22, 24)), (0.45, (12, 12, 12)), (1, (10, 10, 10))])
    save_theme_wallpaper(focus, themes / "focus")

    tide = vertical_gradient((W, H), [(0, (20, 20, 18)), (0.72, (18, 18, 16)), (1, (28, 36, 36))])
    save_theme_wallpaper(tide, themes / "tide")


def main():
    require_pillow()
    IMAGES.mkdir(parents=True, exist_ok=True)
    pictures = {
        "still-pool.png": still_pool(),
        "stone-wash.png": stone_wash(),
        "morning-mist.png": morning_mist(),
        "slate-tide.png": slate_tide(),
        "quiet-ripple.png": quiet_ripple(),
        "paper-field.png": paper_field(),
    }
    for name, image in pictures.items():
        save_png(image, IMAGES / name)
        print(f"wrote Images/{name}")
    draw_theme_wallpapers()
    print("wrote stone wallpapers for the seven single-picture themes")
    result = scan(IMAGES)
    write_manifest(result)
    written = sync_theme(IMAGES, FRAME_WALLPAPERS, result)
    print(f"frame theme: {len(written)} wallpaper(s)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
