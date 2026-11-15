"""Before/after comparison sheet for one asset at given frames.

Panels per frame: BEFORE dark composite | AFTER dark composite |
BEFORE zoom on the biggest blob cluster | AFTER zoom (same box).

Usage: compare_sheet.py BEFORE.webp AFTER.webp OUT.png FRAME [FRAME...]
"""
import os
import sys

import numpy as np
from PIL import Image
from scipy import ndimage

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from audit_fringe import blob_seed  # noqa: E402
from visual_check import composite, clusters  # noqa: E402


def get_frame(path, fi):
    im = Image.open(path)
    im.seek(fi)
    return np.array(im.convert("RGBA"))


def zoom_img(img, box, scale=3):
    x0, y0, x1, y1 = box
    cx, cy = (x0 + x1) // 2, (y0 + y1) // 2
    half = 55
    xa, ya = max(0, cx - half), max(0, cy - half)
    xb, yb = min(img.shape[1], cx + half), min(img.shape[0], cy + half)
    crop = img[ya:yb, xa:xb]
    return Image.fromarray(crop).resize(
        (crop.shape[1] * scale, crop.shape[0] * scale), Image.NEAREST)


def main():
    before, after, out = sys.argv[1], sys.argv[2], sys.argv[3]
    frames = [int(x) for x in sys.argv[4:]]
    rows = []
    for fi in frames:
        a0 = get_frame(before, fi)
        a1 = get_frame(after, fi)
        seed, _ = blob_seed(a0)
        cls = clusters(seed, min_size=15)
        c0, c1 = composite(a0), composite(a1)
        panels = [Image.fromarray(c0).resize((390, 390)),
                  Image.fromarray(c1).resize((390, 390))]
        if cls:
            s, x0, y0, x1, y1 = cls[0]
            panels.append(zoom_img(c0, (x0, y0, x1, y1)))
            panels.append(zoom_img(c1, (x0, y0, x1, y1)))
        W = sum(p.width for p in panels) + 10 * (len(panels) - 1)
        H = max(p.height for p in panels)
        row = Image.new("RGB", (W, H), (10, 10, 10))
        x = 0
        for p in panels:
            row.paste(p, (x, 0))
            x += p.width + 10
        rows.append(row)
        print(f"frame {fi}: before seed px {int(seed.sum())}")
    W = max(r.width for r in rows)
    H = sum(r.height for r in rows) + 10 * (len(rows) - 1)
    sheet = Image.new("RGB", (W, H), (10, 10, 10))
    y = 0
    for r in rows:
        sheet.paste(r, (0, y))
        y += r.height + 10
    sheet.save(out)
    print("saved", out)


if __name__ == "__main__":
    main()
