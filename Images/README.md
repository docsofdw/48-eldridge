# Images

Pictures for the Frame study, and for the Frame theme on the television. Drop files in this folder. The filter decides which ones the views may use.

```bash
python3 Images/filter.py
python3 Images/filter.py --sync-theme
```

The first command rewrites `manifest.json` here and `eldridge/views/manifest.js`, which the Frame study loads. The second also writes darkened 1920×1080 JPEGs into `eldridge/themes/frame/wallpapers/` and a `captions.txt` beside them, then you push that theme (see the 48 Eldridge section of the front README).

`python3 Images/make_placeholders.py` redraws the six starter pictures and the stone wallpapers for the other themes. It needs [Pillow](https://pypi.org/project/Pillow/) (`python3 -m pip install pillow`).

## What gets kept

A picture is **ready** when every line below is true. Ready pictures rotate in Frame, lightest score first is not the rule: higher scores come first, and the order is stable after that by filename.

| Rule | Why |
|---|---|
| PNG, JPEG or WebP | The frame and the launcher both draw these. GIF, HEIC and TIFF are set aside. |
| 16:9, within 4% | The television is 1920×1080. A square or a phone portrait is cropped until the clock or the dock loses the picture. |
| At least 1920×1080 | Smaller pictures go soft when the screen scales them up. Larger 16:9 pictures are welcome; the filter centre-crops them for the theme. |
| A quiet top and a quiet bottom | The clock sits in the top 22%. The app row sits in the bottom 22%. Those bands share one ground: **ink** (a light band, so dark type reads) or **paper** (a dark band, so light type reads). A busy band, or a middle grey that suits neither, is rejected. |
| A lowercase name | `morning-mist.png`, words separated by hyphens. Spaces, capitals and punctuation land in **review** with a suggested name. The picture is fine; rename it and run the filter again so Frame will pick it up. |

The score (0–100) favours a close 16:9, the minimum resolution or better, a band brightness near a warm paper (`ink`) or a deep stone (`paper`), low texture behind the type, and a name that already fits.

`manifest.json` has three lists:

- `ready` — Frame uses these. Each entry has `file`, `title`, `overlay` (`ink` or `paper`), `brightness`, `contrast` and `score`.
- `review` — the ground is readable and the shape is right, and the name still needs a change.
- `rejected` — the shape, the size, the file type or the bands keep it out, with a note saying which.

The six files already here (`still-pool`, `stone-wash`, `morning-mist`, `slate-tide`, `quiet-ripple`, `paper-field`) are gradients and hairlines drawn by `make_placeholders.py`, so the studies render before any photograph arrives. Replace them, or add to them, whenever you like. Photographs you generated elsewhere are yours to drop in; this folder does not vendor stock photos.

Leave the real television address, account names and device identifiers out of filenames.
