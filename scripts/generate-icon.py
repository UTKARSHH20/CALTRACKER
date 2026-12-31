#!/usr/bin/env python3
"""Render the CALTRACKER launcher mark at launcher size, large, on light and dark, and through masks.

The mark is the app's own calorie ring: a charcoal ground with an amber ring open at the top right,
drawn inside the adaptive icon's safe zone so a round, squircle or teardrop mask never crops it.

Colours come from the app's theme (Theme.kt): surface #1B1B18, accent #D98B3A.
"""
import math
from pathlib import Path

from PIL import Image, ImageDraw

GROUND = (0x1B, 0x1B, 0x18)  # the app surface, a shade above the dark home screen
ACCENT = (0xD9, 0x8B, 0x3A)
LIGHT_HOME = (0xF7, 0xF6, 0xF2)
DARK_HOME = (0x0B, 0x0B, 0x0A)

# Geometry in the adaptive icon's 108 x 108 canvas. The safe zone is the middle 66 units.
SAFE = 108.0
CX = CY = 54.0
RADIUS = 20.0
STROKE = 7.0
GAP_START = 62.0
GAP_END = 352.0

OUT = Path("/downloads")


def arc_points(cx, cy, r, start, end, steps=240):
    return [
        (cx + r * math.cos(math.radians(start + (end - start) * i / steps)),
         cy + r * math.sin(math.radians(start + (end - start) * i / steps)))
        for i in range(steps + 1)
    ]


def draw_mark(size, scale=1.0):
    """The mark on its own ground, at `size` pixels."""
    ss = 4  # supersample for clean edges
    img = Image.new("RGBA", (size * ss, size * ss), GROUND + (255,))
    d = ImageDraw.Draw(img)
    unit = size * ss * scale / SAFE
    cx, cy = CX * unit + (size * ss - SAFE * unit) / 2, CY * unit + (size * ss - SAFE * unit) / 2
    r = RADIUS * unit
    w = STROKE * unit
    # An annulus segment, not a thick polyline: a polyline leaves hairline spikes at this stroke
    # weight. Draw the outer pie, carve the inner circle with the ground colour, then round the ends.
    outer, inner = r + w / 2, r - w / 2
    d.pieslice([cx - outer, cy - outer, cx + outer, cy + outer], GAP_START, GAP_END, fill=ACCENT + (255,))
    d.ellipse([cx - inner, cy - inner, cx + inner, cy + inner], fill=GROUND + (255,))
    for deg in (GAP_START, GAP_END):
        ex, ey = (cx + r * math.cos(math.radians(deg)), cy + r * math.sin(math.radians(deg)))
        d.ellipse([ex - w / 2, ey - w / 2, ex + w / 2, ey + w / 2], fill=ACCENT + (255,))
    return img.resize((size, size), Image.LANCZOS)


def mask_shape(img, shape):
    ss = 4
    w, h = img.size
    m = Image.new("L", (w * ss, h * ss), 0)
    d = ImageDraw.Draw(m)
    if shape == "circle":
        d.ellipse([0, 0, w * ss - 1, h * ss - 1], fill=255)
    elif shape == "squircle":
        # a superellipse, the shape most launchers use
        n = 4.0
        pts = []
        steps = 720
        for i in range(steps):
            t = 2 * math.pi * i / steps
            ct, st = math.cos(t), math.sin(t)
            x = (abs(ct) ** (2 / n)) * (w * ss / 2 - 1) * (1 if ct >= 0 else -1)
            y = (abs(st) ** (2 / n)) * (h * ss / 2 - 1) * (1 if st >= 0 else -1)
            pts.append((w * ss / 2 + x, h * ss / 2 + y))
        d.polygon(pts, fill=255)
    elif shape == "teardrop":
        # A rounded square whose bottom-right corner is fully round: the shape a teardrop mask makes.
        radius = int(w * ss * 0.22)
        d.rounded_rectangle([0, 0, w * ss - 1, h * ss - 1], radius=radius, fill=255)
        big = w * ss
        d.pieslice([w * ss - big, h * ss - big, w * ss + big - 1, h * ss + big - 1], 180, 270, fill=255)
    m = m.resize((w, h), Image.LANCZOS)
    out = img.copy()
    out.putalpha(m)
    return out


def on_home(icon, bg, size, shape="squircle"):
    """The icon as a launcher shows it: masked, sitting on the home screen's own colour."""
    canvas = Image.new("RGBA", (size, size), bg + (255,))
    pad = int(size * 0.18)
    masked = mask_shape(icon.resize((size, size), Image.LANCZOS), shape)
    scaled = masked.resize((size - 2 * pad, size - 2 * pad), Image.LANCZOS)
    canvas.alpha_composite(scaled, (pad, pad))
    return canvas


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    large = draw_mark(512)
    large.save(OUT / "icon-512.png")
    draw_mark(144).save(OUT / "icon-144.png")
    draw_mark(48).save(OUT / "icon-48.png")

    on_home(draw_mark(256), LIGHT_HOME, 320).save(OUT / "icon-on-light.png")
    on_home(draw_mark(256), DARK_HOME, 320).save(OUT / "icon-on-dark.png")

    for shape in ("circle", "squircle", "teardrop"):
        masked = mask_shape(draw_mark(512), shape)
        masked.save(OUT / f"icon-mask-{shape}.png")
    print("wrote", sorted(p.name for p in OUT.glob("icon-*.png")))


if __name__ == "__main__":
    main()
