#!/usr/bin/env python3
"""Three icon directions for CALTRACKER, each rendered the way a launcher shows it.

  A gauge  - the dashboard's nested macro arcs, in the app's own macro colours.
  B ring   - the calorie ring as a frame with a bowl inside it.
  C bold   - the ring itself, heavier, with a solid progress segment and a notch.

Each is drawn on the app surface (#1B1B18) with the accent #D98B3A and the macro colours from
Theme.kt, inside the adaptive icon's safe zone, then rendered at 48 px, 512 px, on a light home
screen, on a dark home screen, and through a circular mask.

Usage: python3 scripts/generate-icon-options.py
"""
import math
from pathlib import Path

from PIL import Image, ImageDraw

GROUND = (0x1B, 0x1B, 0x18)
ACCENT = (0xD9, 0x8B, 0x3A)
PROTEIN = (0xD0, 0x8B, 0x8B)
CARBS = (0x87, 0xAB, 0x85)
FAT = (0xC9, 0xA8, 0x6B)
LIGHT_HOME = (0xF7, 0xF6, 0xF2)
DARK_HOME = (0x0B, 0x0B, 0x0A)

SAFE = 108.0
C = 54.0
OUT = Path("/downloads")
SS = 4


def ring(d, cx, cy, r, w, colour, start, end):
    outer, inner = r + w / 2, r - w / 2
    d.pieslice([cx - outer, cy - outer, cx + outer, cy + outer], start, end, fill=colour + (255,))
    d.ellipse([cx - inner, cy - inner, cx + inner, cy + inner], fill=GROUND + (255,))


def draw_gauge(d, cx, cy, u):
    # three nested arcs, the dashboard's own macro arcs
    ring(d, cx, cy, 24 * u, 5.5 * u, PROTEIN, -90, 210)
    ring(d, cx, cy, 16 * u, 5.5 * u, CARBS, 40, 330)
    ring(d, cx, cy, 8 * u, 5.5 * u, FAT, -60, 170)


def draw_ring_bowl(d, cx, cy, u):
    # the ring as a frame
    ring(d, cx, cy, 24 * u, 6.5 * u, ACCENT, 62, 352)
    # a bowl inside it: a filled half-disc with a rim
    r = 11.5 * u
    d.pieslice([cx - r, cy - r * 0.85, cx + r, cy + r * 1.15], 0, 180, fill=ACCENT + (255,))
    d.rectangle([cx - r, cy - 1.2 * u, cx + r, cy + 1.2 * u], fill=ACCENT + (255,))


def draw_bold(d, cx, cy, u):
    # a heavy ring with a solid progress segment: a shape, not a stroke
    ring(d, cx, cy, 21 * u, 11 * u, ACCENT, 40, 300)
    # the notch: a wedge of ground cut out of the thick band at the top right
    notch = 18 * u
    d.pieslice([cx + 12 * u, cy - 26 * u, cx + 34 * u, cy - 4 * u], 200, 290, fill=GROUND + (255,))


def draw_gauge_two(d, cx, cy, u):
    """Launcher gauge, candidate A: two arcs, thick, wide gaps, so it survives 48 px."""
    ring(d, cx, cy, 25 * u, 10 * u, PROTEIN, -90, 160)
    ring(d, cx, cy, 11 * u, 10 * u, CARBS, 30, 250)


def draw_gauge_three(d, cx, cy, u):
    """Launcher gauge, candidate B: three arcs, thicker and further apart than the in-app mark."""
    ring(d, cx, cy, 27 * u, 8 * u, PROTEIN, -90, 170)
    ring(d, cx, cy, 16.5 * u, 8 * u, CARBS, 20, 300)
    ring(d, cx, cy, 6 * u, 8 * u, FAT, -70, 150)


VARIANTS = {
    "gauge": draw_gauge,
    "ring-bowl": draw_ring_bowl,
    "bold": draw_bold,
    "gauge-launcher-two": draw_gauge_two,
    "gauge-launcher-three": draw_gauge_three,
}


def render(variant, size):
    img = Image.new("RGBA", (size * SS, size * SS), GROUND + (255,))
    d = ImageDraw.Draw(img)
    u = size * SS / SAFE
    VARIANTS[variant](d, C * u, C * u, u)
    return img.resize((size, size), Image.LANCZOS)


def mask_circle(img):
    w, h = img.size
    m = Image.new("L", (w * SS, h * SS), 0)
    ImageDraw.Draw(m).ellipse([0, 0, w * SS - 1, h * SS - 1], fill=255)
    out = img.copy()
    out.putalpha(m.resize((w, h), Image.LANCZOS))
    return out


def on_home(icon, bg, size):
    canvas = Image.new("RGBA", (size, size), bg + (255,))
    pad = int(size * 0.18)
    masked = mask_circle(icon.resize((size, size), Image.LANCZOS))
    canvas.alpha_composite(masked.resize((size - 2 * pad, size - 2 * pad), Image.LANCZOS), (pad, pad))
    return canvas


def main():
    for variant in VARIANTS:
        render(variant, 512).save(OUT / f"opt-{variant}-512.png")
        render(variant, 48).save(OUT / f"opt-{variant}-48.png")
        on_home(render(variant, 256), LIGHT_HOME, 320).save(OUT / f"opt-{variant}-light.png")
        on_home(render(variant, 256), DARK_HOME, 320).save(OUT / f"opt-{variant}-dark.png")
        mask_circle(render(variant, 512)).save(OUT / f"opt-{variant}-circle.png")
    print("wrote", len(list(OUT.glob("opt-*.png"))), "files")


if __name__ == "__main__":
    main()
