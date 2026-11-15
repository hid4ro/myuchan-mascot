#!/usr/bin/env python3
"""Notch-zone candidate scan for all 27 assets.

Zones per frame are anchored to the gold-iris eye boxes: outer side of
each eye and the strip above each eye (between eye and forelock).
Candidates: bright components (min RGB >= 235, alpha >= 60, size >= 15)
whose centroid falls in a zone, excluding components that touch the
iris mask dilated by 3px (sclera / eye whites are artwork) and components
overlapping an eye box. Output JSON groups candidates into spatial
clusters (60px grid on centroid) per asset.

Usage: scan_notches.py <out.json>
"""
import json
import os
import sys
from collections import defaultdict

import numpy as np
from PIL import Image
from scipy import ndimage

ASSETS = os.path.expanduser("~/workspace/mascot-apk/animation_assets")


def eye_boxes(fr):
    R, G, B, a = fr[..., 0], fr[..., 1], fr[..., 2], fr[..., 3]
    gold = (R > 140) & (G > 90) & (B < 110) & ((R.astype(int) - B.astype(int)) > 70) & (a > 128)
    if gold.sum() < 40:
        return None, gold
    lab, m = ndimage.label(gold)
    boxes = []
    for i, sl in enumerate(ndimage.find_objects(lab), start=1):
        if (lab[sl] == i).sum() >= 40:
            boxes.append((sl[1].start, sl[0].start, sl[1].stop, sl[0].stop))
    boxes.sort()
    return boxes, gold


def scan(name):
    im = Image.open(os.path.join(ASSETS, name))
    n = im.n_frames
    # median eye boxes over sampled frames (fallback for closed-eye frames)
    sampled = []
    for f in range(0, n, 8):
        im.seek(f)
        eb, _ = eye_boxes(np.asarray(im.convert("RGBA")).astype(int))
        if eb:
            sampled.append(eb)
    med = None
    if sampled:
        med = []
        for side in range(min(len(s) for s in sampled)):
            med.append(tuple(int(np.median([s[side][k] for s in sampled])) for k in range(4)))
    cands = []
    frames_with_eyes = 0
    for f in range(n):
        im.seek(f)
        fr = np.asarray(im.convert("RGBA")).astype(int)
        eb, gold = eye_boxes(fr)
        if eb:
            frames_with_eyes += 1
        else:
            eb = med
        if not eb:
            continue
        zones = []
        for (x0, y0, x1, y1) in eb:
            zones.append((max(x0 - 58, 0), max(y0 - 30, 0), x0 - 2, y1 + 30))
            zones.append((x1 + 3, max(y0 - 30, 0), min(x1 + 60, 780), y1 + 30))
            zones.append((max(x0 - 12, 0), max(y0 - 68, 0), min(x1 + 12, 780), y0 - 4))
        gold_d = ndimage.binary_dilation(gold, iterations=3)
        bright = (fr[..., :3].min(axis=2) >= 235) & (fr[..., 3] >= 60)
        lab, m = ndimage.label(bright)
        if m == 0:
            continue
        for i, sl in enumerate(ndimage.find_objects(lab), start=1):
            comp = lab[sl] == i
            sz = int(comp.sum())
            if sz < 15:
                continue
            if gold_d[sl][comp].any():
                continue  # touches iris -> sclera/artwork
            if any(not (sl[1].stop < ex0 or sl[1].start > ex1 or sl[0].stop < ey0 or sl[0].start > ey1)
                   for (ex0, ey0, ex1, ey1) in eb):
                continue  # overlaps eye box
            cx = (sl[1].start + sl[1].stop) / 2
            cy = (sl[0].start + sl[0].stop) / 2
            if any(zx0 <= cx <= zx1 and zy0 <= cy <= zy1 for (zx0, zy0, zx1, zy1) in zones):
                sub = fr[sl][comp]
                cands.append({"frame": f, "size": sz,
                              "bbox": [int(sl[1].start), int(sl[0].start), int(sl[1].stop), int(sl[0].stop)],
                              "cx": round(cx, 1), "cy": round(cy, 1),
                              "amean": round(float(sub[:, 3].mean()), 1)})
    clusters = defaultdict(list)
    for c in cands:
        clusters[(round(c["cx"] / 60), round(c["cy"] / 60))].append(c)
    return {"n_frames": n, "frames_with_eyes": frames_with_eyes,
            "candidates": cands,
            "clusters": {f"{k[0]},{k[1]}": v for k, v in clusters.items()}}


def main():
    out = {}
    names = sorted(fn for fn in os.listdir(ASSETS) if fn.endswith("_transparent.webp"))
    for fn in names:
        asset = fn[len("mascot_"):-len("_transparent.webp")]
        r = scan(fn)
        out[asset] = r
        print(f"{asset}: frames={r['n_frames']} eyes_in={r['frames_with_eyes']} cands={len(r['candidates'])} clusters={len(r['clusters'])}", flush=True)
    with open(sys.argv[1], "w") as fh:
        json.dump(out, fh, indent=1)
    print("wrote", sys.argv[1])


if __name__ == "__main__":
    main()
