#!/usr/bin/env python3
"""Generate the 2077-style launcher icon: yellow square, black gauge, bold M.

Writes adaptive-icon foreground PNGs and legacy mipmap PNGs under res/.
Run from anywhere; paths are relative to this file.
"""
import math
import os

from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
FONT = os.path.join(HERE, "..", "meters", "fonts", "RussoOne-Regular.ttf")
YELLOW = (252, 238, 10, 255)   # #fcee0a, built-in 2077 palette
BLACK = (11, 11, 12, 255)      # #0b0b0c
RED = (255, 0, 60, 255)        # #ff003c
SS = 1024  # supersample canvas


def draw_icon(size, background=True, round_mask=False):
    """Icon at `size` px. background=False -> transparent (adaptive foreground,
    content kept inside the central safe zone)."""
    img = Image.new("RGBA", (SS, SS), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    if background:
        d.rectangle([0, 0, SS, SS], fill=YELLOW)
        # 2077 chamfered black frame
        m, c = 46, 130
        d.polygon([(m + c, m), (SS - m, m), (SS - m, SS - m - c),
                   (SS - m - c, SS - m), (m, SS - m), (m, m + c)],
                  outline=BLACK, width=34)
        scale, ox, oy = 1.0, 0, 0
    else:
        # adaptive foreground: shrink content into safe zone (~66% centre)
        scale, ox, oy = 0.72, SS * 0.14, SS * 0.14

    def P(x, y):
        return (ox + x * scale, oy + y * scale)

    def W(w):
        return max(2, int(w * scale))

    # Gauge: arc from 150deg to 390deg (opening at bottom), centre upper area
    cx, cy, r = 512, 470, 300
    bbox = [P(cx - r, cy - r), P(cx + r, cy + r)]
    d.arc(bbox, start=150, end=390, fill=BLACK, width=W(46))
    # red zone on the arc (last ~18%)
    d.arc(bbox, start=347, end=390, fill=RED, width=W(46))
    # ticks
    for i in range(9):
        a = math.radians(150 + i * 30)
        r1, r2 = r - 78, r - 34
        d.line([P(cx + r1 * math.cos(a), cy + r1 * math.sin(a)),
                P(cx + r2 * math.cos(a), cy + r2 * math.sin(a))],
               fill=BLACK, width=W(26))
    # needle pointing into the red zone
    a = math.radians(352)
    d.line([P(cx, cy), P(cx + (r - 60) * math.cos(a), cy + (r - 60) * math.sin(a))],
           fill=RED, width=W(40))
    hub = 52
    d.ellipse([P(cx - hub, cy - hub), P(cx + hub, cy + hub)], fill=BLACK)

    # Bold M under the gauge hub
    font = ImageFont.truetype(FONT, int(300 * scale))
    d.text(P(512, 800), "M", font=font, fill=BLACK, anchor="mm")

    if round_mask:
        mask = Image.new("L", (SS, SS), 0)
        ImageDraw.Draw(mask).ellipse([0, 0, SS, SS], fill=255)
        img.putalpha(mask)
    return img.resize((size, size), Image.LANCZOS)


def save(img, *parts):
    path = os.path.join(HERE, "res", *parts)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path)
    print(path, img.size)


def main():
    densities = {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}
    for name, f in densities.items():
        save(draw_icon(int(48 * f)), "mipmap-%s" % name, "ic_launcher.png")
        save(draw_icon(int(48 * f), round_mask=True),
             "mipmap-%s" % name, "ic_launcher_round.png")
        save(draw_icon(int(108 * f), background=False),
             "mipmap-%s" % name, "ic_launcher_foreground.png")
    # preview: legacy square + round + adaptive composite on dark
    prev = Image.new("RGBA", (1024, 512), (24, 24, 24, 255))
    prev.alpha_composite(draw_icon(448), (32, 32))
    prev.alpha_composite(draw_icon(448, round_mask=True), (544, 32))
    out = os.path.expanduser("~/workspace/your_files/miatoff-icon-preview.png")
    prev.convert("RGB").save(out)
    print(out)


if __name__ == "__main__":
    main()
