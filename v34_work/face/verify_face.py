#!/usr/bin/env python3
"""Post-fix verification.
1. Untouched assets (not in regions) must match the pre-work MD5 baseline.
2. Written assets: frame count and ANMF durations identical to backup.
3. Alpha diffs vs backup confined to regions dilated by 8px; no alpha
   increases anywhere.
4. Re-detection: notch + ear candidate scans restricted to the confirmed
   clusters must return zero candidates in those clusters.
"""
import hashlib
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

regions = json.load(open(os.path.join(BASE, "v34_work/face/regions_all3.json")))
baseline = {}
for line in open(os.path.join(BASE, "v34_work/face/md5_before_face.txt")):
    parts = line.split()
    if len(parts) == 2:
        baseline[parts[1]] = parts[0]

def md5(path):
    h = hashlib.md5()
    with open(path, "rb") as fh:
        for chunk in iter(lambda: fh.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()

print("== 1. untouched files ==")
for fn, want in sorted(baseline.items()):
    asset = fn[len("mascot_"):-len("_transparent.webp")]
    if asset in regions:
        continue
    got = md5(os.path.join(ASSETS, fn))
    print(f"  {asset}: {'OK unchanged' if got == want else 'MISMATCH!!'}")

print("== 2/3. written assets: durations + alpha confinement ==")
for asset, regs in sorted(regions.items()):
    path = os.path.join(ASSETS, f"mascot_{asset}_transparent.webp")
    bak = os.path.join(BACKUP, f"mascot_{asset}_transparent.webp.pre_face")
    d_new = parse_durations(path)
    d_old = parse_durations(bak)
    im_new = Image.open(path)
    im_old = Image.open(bak)
    assert im_new.n_frames == im_old.n_frames, asset
    dur_ok = d_new == d_old
    allowed = np.zeros((779, 780), bool)
    for (x0, y0, x1, y1, _) in regs:
        allowed[max(y0 - 8, 0):y1 + 8, max(x0 - 8, 0):x1 + 8] = True
    outside = 0
    increases = 0
    total_diff = 0
    for f in range(im_new.n_frames):
        im_new.seek(f)
        im_old.seek(f)
        a_new = np.asarray(im_new.convert("RGBA"))[..., 3].astype(int)
        a_old = np.asarray(im_old.convert("RGBA"))[..., 3].astype(int)
        diff = a_new != a_old
        total_diff += int(diff.sum())
        outside += int((diff & ~allowed).sum())
        increases += int((a_new > a_old).sum())
    print(f"  {asset}: durations {'OK' if dur_ok else 'MISMATCH!!'} alpha_diff_px={total_diff} outside_regions={outside} alpha_increases={increases}", flush=True)

print("== 4. re-detection in confirmed clusters ==")
notch = json.load(open(os.path.join(BASE, "v34_work/face/notch_scan.json")))
ear = json.load(open(os.path.join(BASE, "v34_work/face/ear_scan.json")))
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
# Build per-asset target boxes (original candidate bboxes, no margin)
targets = defaultdict(list)
for a, keys in FACE_SPEC.items():
    for k in keys:
        for c in notch[a]["clusters"][k]:
            targets[a].append(c["bbox"])
for a, keys in EAR_SPEC.items():
    for k in keys:
        for c in ear[a]["clusters"][k]:
            targets[a].append(c["bbox"])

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

for asset, boxes in sorted(targets.items()):
    im = Image.open(os.path.join(ASSETS, f"mascot_{asset}_transparent.webp"))
    hits = 0
    for f in range(im.n_frames):
        im.seek(f)
        fr = np.asarray(im.convert("RGBA")).astype(int)
        eb, gold = eye_boxes(fr)
        iris = ndimage.binary_dilation(gold, iterations=3) if gold.any() else gold
        for thr, athr in [(235, 60), (232, 40)]:
            bright = (fr[..., :3].min(axis=2) >= thr) & (fr[..., 3] >= athr)
            lab, m = ndimage.label(bright)
            if m == 0:
                continue
            for i, sl in enumerate(ndimage.find_objects(lab), start=1):
                comp = lab[sl] == i
                sz = int(comp.sum())
                if sz < 12:
                    continue
                if iris[sl][comp].any():
                    continue
                cx = (sl[1].start + sl[1].stop) / 2
                cy = (sl[0].start + sl[0].stop) / 2
                if any(bx0 - 4 <= cx <= bx1 + 4 and by0 - 4 <= cy <= by1 + 4 for (bx0, by0, bx1, by1) in boxes):
                    hits += 1
    print(f"  {asset}: residual candidates in confirmed clusters = {hits}", flush=True)
print("verify done")
