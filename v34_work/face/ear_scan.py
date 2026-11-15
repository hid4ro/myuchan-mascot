#!/usr/bin/env python3
"""Ear-zone notch scan + verification sheets for all canonical assets.

Zone: x 190..590, y 130..330 (both ear bases). Candidates: bright
components (min RGB >= 235, alpha >= 60, size 12..900) hugging the
silhouette (>= 25% of pixels within 4px of transparency). Clusters by
60px centroid grid. For assets with raw dirs, the sheet includes the
mapped raw crop. Panels per cluster instance: black composite | overlay.
"""
import json
import os
import sys
from collections import defaultdict

import numpy as np
from PIL import Image
from scipy import ndimage

BASE = os.path.expanduser("~/workspace/mascot-apk")
ASSETS = os.path.join(BASE, "animation_assets")
OUT = os.path.join(BASE, "v34_work/face/earmont")
os.makedirs(OUT, exist_ok=True)
sys.path.insert(0, os.path.join(BASE, "v34_work/face"))
from detect_remnants2 import fit_affine

FRAMES = {"battery": "frames_battery_low", "browser": "frames_browser",
          "cheer": "frames_cheer_v3", "delivery": "frames_delivery",
          "departure": "frames_departure_check", "idle_earalt": "frames_idle2_earalt",
          "idle_eartilt": "frames_idle_eartilt", "idle_look": "frames_idle2_look",
          "idle_paw": "frames_idle2_paw", "idle_sniff": "frames_idle2_sniff",
          "idle_tailsway": "frames_idle2_tailsway", "idle_tailtap": "frames_idle2_tailtap",
          "idle_yawn": "frames_idle_yawn", "mail": "frames_mail_check",
          "news": "frames_news_read", "normal1": "frames_normal_msg_1c",
          "normal2": "frames_normal_msg_2", "normal3": "frames_normal3",
          "transfer": "frames_transfer_check", "trivia": "frames_trivia_talk",
          "visit": "frames_visit_calm", "wake": "frames_wake_calm",
          "working_check": "frames_working_check", "working_read": "frames_working_read",
          "working_think": "frames_working_think"}
CANON = ["battery","browser","cheer","delivery","departure","idle","idle_earalt",
         "idle_eartilt","idle_look","idle_paw","idle_sniff","idle_tailsway",
         "idle_tailtap","idle_yawn","mail","news","normal1","normal2","normal3",
         "transfer","trivia","visit","wake","working","working_check",
         "working_read","working_think"]
ZONE = (190, 130, 590, 330)

result = {}
for asset in CANON:
    im = Image.open(os.path.join(ASSETS, f"mascot_{asset}_transparent.webp"))
    n = im.n_frames
    cands = []
    for f in range(n):
        im.seek(f)
        fr = np.asarray(im.convert("RGBA")).astype(int)
        bright = (fr[..., :3].min(axis=2) >= 235) & (fr[..., 3] >= 60)
        edge = ndimage.binary_dilation(fr[..., 3] < 40, iterations=4)
        lab, m = ndimage.label(bright)
        if m == 0:
            continue
        for i, sl in enumerate(ndimage.find_objects(lab), start=1):
            comp = lab[sl] == i
            sz = int(comp.sum())
            if sz < 12 or sz > 900:
                continue
            cx = (sl[1].start + sl[1].stop) / 2
            cy = (sl[0].start + sl[0].stop) / 2
            if not (ZONE[0] <= cx <= ZONE[2] and ZONE[1] <= cy <= ZONE[3]):
                continue
            if edge[sl][comp].mean() < 0.25:
                continue
            cands.append({"frame": f, "size": sz,
                          "bbox": [int(sl[1].start), int(sl[0].start), int(sl[1].stop), int(sl[0].stop)],
                          "cx": round(cx, 1), "cy": round(cy, 1)})
    clusters = defaultdict(list)
    for c in cands:
        clusters[(round(c["cx"] / 60), round(c["cy"] / 60))].append(c)
    result[asset] = {"candidates": cands,
                     "clusters": {f"{k[0]},{k[1]}": v for k, v in clusters.items()}}
    print(asset, "ear cands:", len(cands), "clusters:", len(clusters), flush=True)
    if not clusters:
        continue
    # verification sheet
    fd = FRAMES.get(asset)
    affine = None
    raw_files = None
    if fd:
        d = os.path.join(ASSETS, fd)
        raw_files = sorted(os.listdir(os.path.join(d, "raw")))
        rgba_files = sorted(os.listdir(os.path.join(d, "rgba")))
        rgba0 = np.asarray(Image.open(os.path.join(d, "rgba", rgba_files[0])).convert("RGBA"))[..., 3]
        im.seek(0)
        wa0 = np.asarray(im.convert("RGBA"))[..., 3]
        _, S, Tx, Ty = fit_affine(wa0, rgba0)
        affine = (S, Tx, Ty)
    rows = []
    for key, cs in sorted(clusters.items(), key=lambda kv: -len(kv[1]))[:3]:
        c = max(cs, key=lambda c: c["size"])
        f = c["frame"]; x0, y0, x1, y1 = c["bbox"]
        im.seek(f)
        fr = np.asarray(im.convert("RGBA")).astype(int)
        bright = (fr[..., :3].min(axis=2) >= 235) & (fr[..., 3] >= 60)
        lab, _ = ndimage.label(bright)
        sub = lab[y0:y1, x0:x1]
        vals, counts = np.unique(sub[sub > 0], return_counts=True)
        comp = lab == vals[np.argmax(counts)]
        X0, Y0 = max((x0 + x1) // 2 - 50, 0), max((y0 + y1) // 2 - 50, 0)
        crop = fr[Y0:Y0 + 100, X0:X0 + 100].astype(float)
        a = crop[..., 3:4] / 255
        black = (crop[..., :3] * a).astype(np.uint8)
        over = (crop[..., :3] * a + 120 * (1 - a)).astype(np.uint8)
        over[comp[Y0:Y0 + 100, X0:X0 + 100]] = [255, 0, 0]
        panels = [black, over]
        if affine:
            S, Tx, Ty = affine
            u = f if f < len(raw_files) else 2 * len(raw_files) - 2 - f
            raw = np.asarray(Image.open(os.path.join(ASSETS, fd, "raw", raw_files[u])).convert("RGB"))
            rcx, rcy = int(((x0 + x1) / 2 - Tx) / S), int(((y0 + y1) / 2 - Ty) / S)
            panels.append(raw[rcy - 50:rcy + 50, rcx - 50:rcx + 50])
        rows.append(panels)
    W = 100 * max(len(r) for r in rows)
    H = 100 * len(rows)
    canvas = np.full((H, W, 3), 40, np.uint8)
    for i, panels in enumerate(rows):
        for j, p in enumerate(panels):
            canvas[i * 100:i * 100 + p.shape[0], j * 100:j * 100 + p.shape[1]] = p
    Image.fromarray(canvas).resize((W * 3, H * 3), Image.NEAREST).save(os.path.join(OUT, f"{asset}.png"))

json.dump(result, open(os.path.join(BASE, "v34_work/face/ear_scan.json"), "w"), indent=1)
print("done")
