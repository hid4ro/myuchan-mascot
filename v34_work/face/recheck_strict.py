#!/usr/bin/env python3
"""Strict post-fix re-detection using the ORIGINAL scan criteria.
- Face: scan_notches.scan() (identical zone/iris logic), compare counts
  in the confirmed clusters before vs after.
- Ear: original ear criteria (bright>=235 & a>=60, size 12..900,
  edge-hug>=0.25, centroid in zone), clustered by 60px grid.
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
sys.path.insert(0, os.path.join(BASE, "v34_work/face"))
from scan_notches import scan as notch_scan

FACE_SPEC = {
    "browser": ["4,6"], "cheer": ["4,7"], "delivery": ["4,6"],
    "idle_eartilt": ["4,6", "8,6"], "idle_sniff": ["4,8"], "mail": ["4,6"],
    "news": ["4,7", "3,7"], "normal2": ["8,7"], "normal3": ["8,7", "7,7"],
    "transfer": ["4,6", "4,7"], "trivia": ["8,6"], "visit": ["8,7"],
    "working_check": ["8,7", "8,8", "9,7", "8,6"],
}
EAR_SPEC = {
    "battery": ["9,4", "9,5"], "browser": ["9,5", "9,4", "10,4"],
    "cheer": ["9,4", "9,3", "8,4"], "idle": ["9,4"],
    "idle_earalt": ["9,4", "9,5", "8,4"], "idle_eartilt": ["8,3", "8,4", "9,4"],
    "idle_look": ["9,4"], "idle_paw": ["9,4", "9,5", "8,4"],
    "idle_sniff": ["7,3", "8,3", "8,2"], "idle_tailsway": ["9,4", "9,5"],
    "idle_tailtap": ["9,4", "9,5"], "idle_yawn": ["9,4", "9,5"],
    "mail": ["9,5", "9,4"], "news": ["9,4", "10,4", "10,3"],
    "normal1": ["9,5", "9,4", "7,2"], "normal2": ["9,4", "9,5", "7,3"],
    "normal3": ["9,4", "8,4", "7,4"], "trivia": ["7,3", "8,4", "8,3"],
    "visit": ["9,4", "9,5"], "wake": ["9,4", "9,5"],
    "working": ["9,4", "9,5"], "working_check": ["10,5", "8,4", "9,4"],
    "working_read": ["9,4"],
}
ZONE = (190, 130, 590, 330)


def ear_clusters(asset):
    im = Image.open(os.path.join(ASSETS, f"mascot_{asset}_transparent.webp"))
    clusters = defaultdict(int)
    for f in range(im.n_frames):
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
            clusters[f"{round(cx/60)},{round(cy/60)}"] += 1
    return clusters


assets = sorted(set(list(FACE_SPEC) + list(EAR_SPEC)))
for asset in assets:
    line = [asset]
    if asset in FACE_SPEC:
        r = notch_scan(f"mascot_{asset}_transparent.webp")
        got = {k: len(r["clusters"].get(k, [])) for k in FACE_SPEC[asset]}
        line.append(f"face confirmed clusters after: {got}")
    if asset in EAR_SPEC:
        ec = ear_clusters(asset)
        got = {k: ec.get(k, 0) for k in EAR_SPEC[asset]}
        line.append(f"ear confirmed clusters after: {got}")
    print(" | ".join(line), flush=True)
print("strict recheck done")
