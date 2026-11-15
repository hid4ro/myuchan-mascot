#!/usr/bin/env python3
"""Per-asset cluster montages: for each cluster, top-2 frames by size,
panels = gray composite | red overlay of the candidate component.
Crops 120x120 centered on the candidate bbox."""
import json
import os

import numpy as np
from PIL import Image
from scipy import ndimage

BASE = os.path.expanduser("~/workspace/mascot-apk")
ASSETS = os.path.join(BASE, "animation_assets")
OUT = os.path.join(BASE, "v34_work/face/mont")
os.makedirs(OUT, exist_ok=True)

scan = json.load(open(os.path.join(BASE, "v34_work/face/notch_scan.json")))
CANON = ["battery","browser","cheer","delivery","departure","idle","idle_earalt",
         "idle_eartilt","idle_look","idle_paw","idle_sniff","idle_tailsway",
         "idle_tailtap","idle_yawn","mail","news","normal1","normal2","normal3",
         "transfer","trivia","visit","wake","working","working_check",
         "working_read","working_think"]

for asset in CANON:
    r = scan.get(asset)
    if not r or not r["clusters"]:
        continue
    im = Image.open(os.path.join(ASSETS, f"mascot_{asset}_transparent.webp"))
    rows = []
    for key, cs in sorted(r["clusters"].items(), key=lambda kv: -len(kv[1])):
        top = sorted(cs, key=lambda c: -c["size"])[:2]
        panels = []
        for c in top:
            f = c["frame"]
            im.seek(f)
            fr = np.asarray(im.convert("RGBA")).astype(int)
            bright = (fr[..., :3].min(axis=2) >= 235) & (fr[..., 3] >= 60)
            lab, _ = ndimage.label(bright)
            x0, y0, x1, y1 = c["bbox"]
            sub = lab[y0:y1, x0:x1]
            vals, counts = np.unique(sub[sub > 0], return_counts=True)
            comp = lab == vals[np.argmax(counts)] if len(vals) else np.zeros(lab.shape, bool)
            cx, cy = (x0 + x1) // 2, (y0 + y1) // 2
            X0, Y0 = max(cx - 60, 0), max(cy - 60, 0)
            crop = fr[Y0:Y0 + 120, X0:X0 + 120].astype(float)
            a = crop[..., 3:4] / 255
            gray = (crop[..., :3] * a + 120 * (1 - a)).astype(np.uint8)
            over = gray.copy()
            over[comp[Y0:Y0 + 120, X0:X0 + 120]] = [255, 0, 0]
            panels += [gray, over]
        rows.append((key, panels))
    W = 120 * 4
    H = 120 * len(rows)
    canvas = np.full((H, W, 3), 40, np.uint8)
    for i, (key, panels) in enumerate(rows):
        for j, p in enumerate(panels):
            canvas[i * 120:i * 120 + p.shape[0], j * 120:j * 120 + p.shape[1]] = p
    img = Image.fromarray(canvas).resize((W * 2, H * 2), Image.NEAREST)
    img.save(os.path.join(OUT, f"{asset}.png"))
    print(asset, "clusters:", [k for k, _ in rows], flush=True)
print("done")
