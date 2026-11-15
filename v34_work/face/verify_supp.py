#!/usr/bin/env python3
"""Final verification for supplementary-pass assets: durations vs the
original .pre_face backup, alpha confinement to (orig regions + supp
regions) dilated 8px, no alpha increases, strict ear re-detection."""
import json
import os
import sys
from collections import defaultdict

import numpy as np
from PIL import Image
from scipy import ndimage

BASE = os.path.expanduser("~/workspace/mascot-apk")
ASSETS = os.path.join(BASE, "animation_assets")
BACKUP = os.path.join(BASE, "v34_work/backup")
sys.path.insert(0, os.path.join(BASE, "v34_work/face"))
from fix_face3 import parse_durations

orig = json.load(open(os.path.join(BASE, "v34_work/face/regions_all3.json")))
supp = json.load(open(os.path.join(BASE, "v34_work/face/regions_supp.json")))
ZONE = (190, 130, 590, 330)
SUPP_KEYS = {
    "cheer": ["9,4", "9,3"], "normal2": ["9,4", "9,5", "7,3"],
    "idle_earalt": ["9,4", "9,5"], "idle_tailsway": ["9,4", "9,5"],
    "wake": ["9,4"], "normal3": ["9,4", "8,4"], "idle_paw": ["9,4", "9,5", "8,4"],
    "idle_eartilt": ["9,4"], "idle_tailtap": ["9,4", "9,5"], "visit": ["9,4", "9,5"],
}

for asset in sorted(supp):
    path = os.path.join(ASSETS, f"mascot_{asset}_transparent.webp")
    bak = os.path.join(BACKUP, f"mascot_{asset}_transparent.webp.pre_face")
    dur_ok = parse_durations(path) == parse_durations(bak)
    allowed = np.zeros((779, 780), bool)
    for (x0, y0, x1, y1, *_) in orig.get(asset, []) + supp[asset]:
        allowed[max(y0 - 8, 0):y1 + 8, max(x0 - 8, 0):x1 + 8] = True
    im_new = Image.open(path)
    im_old = Image.open(bak)
    outside = increases = 0
    clusters = defaultdict(int)
    for f in range(im_new.n_frames):
        im_new.seek(f)
        fr_new = np.asarray(im_new.convert("RGBA")).astype(int)
        im_old.seek(f)
        a_old = np.asarray(im_old.convert("RGBA"))[..., 3].astype(int)
        a_new = fr_new[..., 3]
        diff = a_new != a_old
        outside += int((diff & ~allowed).sum())
        increases += int((a_new > a_old).sum())
        bright = (fr_new[..., :3].min(axis=2) >= 235) & (fr_new[..., 3] >= 60)
        edge = ndimage.binary_dilation(fr_new[..., 3] < 40, iterations=4)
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
    resid = {k: clusters.get(k, 0) for k in SUPP_KEYS[asset]}
    print(f"{asset}: durations {'OK' if dur_ok else 'MISMATCH!!'} outside={outside} increases={increases} supp-cluster residuals={resid}", flush=True)
print("supp verify done")
