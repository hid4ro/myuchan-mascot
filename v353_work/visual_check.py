"""Visual check sheets for fringe audit.

For each target asset: pick the worst sampled frames for blob and edge
metrics, composite on a dark background, mark suspect pixels in red, and
crop zooms around the biggest suspect clusters.

Usage: visual_check.py OUTDIR FILE.webp [FILE.webp ...]
"""
import os
import sys

import numpy as np
from PIL import Image
from scipy import ndimage

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from audit_fringe import blob_seed, edge_suspects  # noqa: E402

DARK = np.array([24, 20, 34], dtype=np.float32)  # dark violet bg


def composite(a):
    rgb = a[..., :3].astype(np.float32)
    al = a[..., 3:4].astype(np.float32) / 255.0
    return (rgb * al + DARK * (1 - al)).astype(np.uint8)


def clusters(mask, min_size=12):
    lab, n = ndimage.label(mask)
    out = []
    for i in range(1, n + 1):
        c = lab == i
        s = int(c.sum())
        if s >= min_size:
            ys, xs = np.where(c)
            out.append((s, xs.min(), ys.min(), xs.max(), ys.max()))
    return sorted(out, reverse=True)


def zoom(img, box, size=330):
    x0, y0, x1, y1 = box
    cx, cy = (x0 + x1) // 2, (y0 + y1) // 2
    half = 55
    xa, ya = max(0, cx - half), max(0, cy - half)
    xb, yb = min(img.shape[1], cx + half), min(img.shape[0], cy + half)
    crop = img[ya:yb, xa:xb]
    return Image.fromarray(crop).resize(
        (crop.shape[1] * 3, crop.shape[0] * 3), Image.NEAREST)


def check(path, outdir):
    name = os.path.basename(path).replace("_transparent.webp", "")
    im = Image.open(path)
    n = im.n_frames
    idxs = list(range(n)) if n <= 64 else list(range(0, n, 6))
    best_blob = (-1, -1, None, None)
    best_edge = (-1, -1, None, None)
    for fi in idxs:
        im.seek(fi)
        a = np.array(im.convert("RGBA"))
        seed, _ = blob_seed(a)
        if int(seed.sum()) > best_blob[1]:
            best_blob = (fi, int(seed.sum()), a, seed)
        sus = edge_suspects(a)
        if int(sus.sum()) > best_edge[1]:
            best_edge = (fi, int(sus.sum()), a, sus)
    panels = []
    for tag, (fi, cnt, a, mask) in (("blob", best_blob), ("edge", best_edge)):
        if a is None or cnt <= 0:
            continue
        comp = composite(a)
        marked = comp.copy()
        marked[mask] = [255, 40, 40]
        panels.append(Image.fromarray(marked).resize((390, 390)))
        for s, x0, y0, x1, y1 in clusters(mask)[:2]:
            panels.append(zoom(comp, (x0, y0, x1, y1)))
            panels.append(zoom(marked, (x0, y0, x1, y1)))
        print(f"{name} {tag}: worst frame {fi} suspects {cnt}")
    if panels:
        W = sum(p.width for p in panels) + 10 * (len(panels) - 1)
        H = max(p.height for p in panels)
        sheet = Image.new("RGB", (W, H), (10, 10, 10))
        x = 0
        for p in panels:
            sheet.paste(p, (x, 0))
            x += p.width + 10
        out = os.path.join(outdir, f"check_{name}.png")
        sheet.save(out)
        print("saved", out)


def main():
    outdir = sys.argv[1]
    os.makedirs(outdir, exist_ok=True)
    for f in sys.argv[2:]:
        check(f, outdir)


if __name__ == "__main__":
    main()
