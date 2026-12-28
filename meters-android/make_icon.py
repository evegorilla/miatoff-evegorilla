#!/usr/bin/env python3
"""Generate the RaceLink launcher icon from racelink-icon-source.png.

The source is the approved icon: a red racing-style capital R over a large
white link symbol on a dark background. Writes adaptive-icon foreground PNGs
and legacy mipmap PNGs under res/. Run from anywhere; paths are relative to
this file.
"""
import os

from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
SOURCE = os.path.join(HERE, "racelink-icon-source.png")


def load_source():
    return Image.open(SOURCE).convert("RGBA")


def legacy_icon(source, size, round_mask=False):
    img = source.resize((size, size), Image.LANCZOS)
    if round_mask:
        # Supersample the circular mask so the edge stays smooth.
        ss = size * 4
        mask = Image.new("L", (ss, ss), 0)
        ImageDraw.Draw(mask).ellipse([0, 0, ss, ss], fill=255)
        img.putalpha(mask.resize((size, size), Image.LANCZOS))
    return img


def save(img, *parts):
    path = os.path.join(HERE, "res", *parts)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path)
    print(path, img.size)


def main():
    source = load_source()
    densities = {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}
    for name, factor in densities.items():
        legacy_size = int(48 * factor)
        save(legacy_icon(source, legacy_size),
             "mipmap-%s" % name, "ic_launcher.png")
        save(legacy_icon(source, legacy_size, round_mask=True),
             "mipmap-%s" % name, "ic_launcher_round.png")
        # Adaptive foreground: the full artwork fills the 108dp canvas; the
        # R/link artwork sits inside the central visible/safe area, so
        # launcher masks do not crop it.
        save(legacy_icon(source, int(108 * factor)),
             "mipmap-%s" % name, "ic_launcher_foreground.png")

    # Preview: legacy square + round on dark.
    prev = Image.new("RGBA", (1024, 512), (24, 24, 24, 255))
    prev.alpha_composite(legacy_icon(source, 448), (32, 32))
    prev.alpha_composite(legacy_icon(source, 448, round_mask=True), (544, 32))
    out = os.path.expanduser("~/workspace/your_files/racelink-icon-preview.png")
    prev.convert("RGB").save(out)
    print(out)


if __name__ == "__main__":
    main()
