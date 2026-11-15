#!/usr/bin/env python3
"""Region-based remnant clearing for mascot assets.

For each asset, REGIONS are the union of confirmed remnant-cluster
candidate bboxes (from notch_scan.json / ear_scan.json) expanded by a
margin. In every frame, bright components (min RGB >= 232, alpha >= 40,
size 6..1000) whose centroid lies in a region and which do NOT touch the
iris mask (gold dilated 3px) are cleared: alpha = 0, plus fringe growth
(2 steps into min >= 225 & alpha >= 30) and a 1px feather ring
(whitish only, alpha *= 0.4). RGB is never modified. Frames whose
cleared size exceeds 3x the asset median (or 1000px) are flagged and
SKIPPED for manual review. Animated WebP is re-encoded with exact ANMF
durations (PIL misreports the last frame's duration as 0).

Usage: fix_face2.py <regions.json> [--apply]
regions.json: {asset: [[x0,y0,x1,y1], ...]}
Without --apply: dry run (report only).
"""
import json
import os
import shutil
import struct
import sys

import numpy as np
from PIL import Image
from scipy import ndimage

BASE = os.path.expanduser("~/workspace/mascot-apk")
ASSETS = os.path.join(BASE, "animation_assets")
BACKUP = os.path.join(BASE, "v34_work/backup")
STRUCT = np.ones((3, 3), bool)


def parse_durations(path):
    data = open(path, "rb").read()
    assert data[:4] == b"RIFF" and data[8:12] == b"WEBP"
    pos = 12
    durs = []
    while pos + 8 <= len(data):
        fourcc = data[pos:pos + 4]
        size = struct.unpack("<I", data[pos + 4:pos + 8])[0]
        if fourcc == b"ANMF" and size >= 16:
            durs.append(struct.unpack("<I", data[pos + 20:pos + 23] + b"\x00")[0])
        pos += 8 + size + (size & 1)
    return durs


def regions_from_clusters(scan_paths, spec):
    """spec: {asset: (which, [cluster keys])}; which in {'notch','ear'}"""
    scans = {}
    for name, p in scan_paths.items():
        scans[name] = json.load(open(p))
    regions = {}
    for asset, (which, keys) in spec.items():
        for key in keys:
            boxes = [c["bbox"] for c in scans[which][asset]["clusters"][key]]
            x0 = max(min(b[0] for b in boxes) - 6, 0)
            y0 = max(min(b[1] for b in boxes) - 6, 0)
            x1 = min(max(b[2] for b in boxes) + 6, 780)
            y1 = min(max(b[3] for b in boxes) + 6, 779)
            regions.setdefault(asset, []).append([x0, y0, x1, y1])
    return regions


def iris_mask(fr):
    R, G, B, a = fr[..., 0], fr[..., 1], fr[..., 2], fr[..., 3]
    gold = (R > 140) & (G > 90) & (B < 110) & ((R.astype(int) - B.astype(int)) > 70) & (a > 128)
    return ndimage.binary_dilation(gold, iterations=3)


def clear_frame(fr, regs):
    """fr: int RGBA array. Returns (new_fr, cleared_px)."""
    out = fr.copy()
    bright = (fr[..., :3].min(axis=2) >= 232) & (fr[..., 3] >= 40)
    if not bright.any():
        return out, 0
    lab, m = ndimage.label(bright)
    iris = iris_mask(fr)
    in_reg = np.zeros(bright.shape, bool)
    for (x0, y0, x1, y1) in regs:
        in_reg[y0:y1, x0:x1] = True
    kill = np.zeros(bright.shape, bool)
    for i, sl in enumerate(ndimage.find_objects(lab), start=1):
        comp = lab[sl] == i
        sz = int(comp.sum())
        if sz < 6 or sz > 1500:
            continue
        cx = (sl[1].start + sl[1].stop) / 2
        cy = (sl[0].start + sl[0].stop) / 2
        if not in_reg[int(cy), int(cx)]:
            continue
        if iris[sl][comp].any():
            continue
        kill[sl] |= comp
    if not kill.any():
        return out, 0
    # fringe growth within regions expanded by 4px
    grow_zone = np.zeros(bright.shape, bool)
    for (x0, y0, x1, y1) in regs:
        grow_zone[max(y0 - 4, 0):y1 + 4, max(x0 - 4, 0):x1 + 4] = True
    cand = (fr[..., :3].min(axis=2) >= 225) & (fr[..., 3] >= 30) & grow_zone & ~kill
    cur = kill.copy()
    for _ in range(2):
        dil = ndimage.binary_dilation(cur, structure=STRUCT)
        new = dil & cand & ~cur
        if not new.any():
            break
        cur |= new
    cleared = int(cur.sum())
    out[..., 3] = np.where(cur, 0, out[..., 3])
    # feather ring: whitish pixels adjacent to cleared area
    ring = ndimage.binary_dilation(cur, structure=STRUCT) & ~cur
    whitish = fr[..., :3].min(axis=2) >= 225
    feather = ring & whitish & (out[..., 3] > 0)
    out[..., 3] = np.where(feather, (out[..., 3] * 0.4).astype(out.dtype), out[..., 3])
    return out, cleared


def process(asset, regs, apply):
    path = os.path.join(ASSETS, f"mascot_{asset}_transparent.webp")
    durs = parse_durations(path)
    im = Image.open(path)
    n = im.n_frames
    assert len(durs) == n, (asset, len(durs), n)
    frames = []
    per_frame = []
    for f in range(n):
        im.seek(f)
        fr = np.asarray(im.convert("RGBA")).astype(int)
        nf, cleared = clear_frame(fr, regs)
        frames.append(nf)
        per_frame.append(cleared)
    nz = [c for c in per_frame if c > 0]
    med = float(np.median(nz)) if nz else 0
    flagged = [f for f, c in enumerate(per_frame) if c > max(3 * med, 1000) and c > 0]
    total = sum(per_frame)
    print(f"{asset}: frames_with_clears={len(nz)}/{n} total_px={total} median={med:.0f} flagged={flagged}", flush=True)
    if flagged:
        print(f"  !! {asset} has flagged frames {flagged} — NOT written. Review needed.")
        return {"asset": asset, "per_frame": per_frame, "flagged": flagged, "written": False}
    if apply and total > 0:
        os.makedirs(BACKUP, exist_ok=True)
        bak = os.path.join(BACKUP, f"mascot_{asset}_transparent.webp.pre_face")
        if not os.path.exists(bak):
            shutil.copy2(path, bak)
        pil_frames = [Image.fromarray(fr.astype(np.uint8), "RGBA") for fr in frames]
        pil_frames[0].save(path, format="WEBP", save_all=True,
                           append_images=pil_frames[1:], duration=durs,
                           loop=0, quality=80, method=4)
        print(f"  wrote {asset} (backup: {os.path.basename(bak)})", flush=True)
    return {"asset": asset, "per_frame": per_frame, "flagged": [], "written": bool(apply and total > 0)}


def main():
    spec = json.load(open(sys.argv[1]))
    apply = "--apply" in sys.argv
    regions = {}
    for asset, regs in spec.items():
        regions[asset] = regs
    report = {}
    for asset, regs in regions.items():
        report[asset] = process(asset, regs, apply)
    out = os.path.join(BASE, "v34_work/face/fix_report.json")
    json.dump(report, open(out, "w"), indent=1)
    print("report:", out)


if __name__ == "__main__":
    main()
