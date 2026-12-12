# Landmarks collection

Add 48 [credited photographs](photos.json) from Wikimedia Commons to a private Landmarks theme.
Each group has twenty photographs. Sunrise starts the morning group, noon starts evening and
half an hour after sunset starts night. The launcher uses its configured location or its built-in
fallback times. Your app choices, rotation interval, shuffle and remote settings stay intact.

Run from the repository root with Python 3, curl and the existing twelve-photo theme (four captioned
JPEGs per mood). Pick a new output directory each time.

```sh
python3 eldridge/landmarks/build.py work/themes/landmarks work/themes/landmarks-60
```

The first run downloads the 1920-pixel thumbnails on the computer. Later runs reuse the verified
files in `work/landmarks-cache`. If a thumbnail changes, compare it with its source and review its
licence before updating the checksum. The launcher needs no network access. The builder does not
install anything, overwrite your theme or publish your photographs.

Keep the generated CREDITS.md with the collection. Each extra photograph retains its listed
licence. The generated theme also contains the original personal images and settings, so keep it
under the ignored work directory.
