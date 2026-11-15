#!/usr/bin/env python3
"""Region-based remnant clearing v3 — per-mode thresholds.

Regions carry a mode:
- "face": components from bright = (min RGB >= 232, alpha >= 40),
  size 6..1500 (isolated notch wedges / veils, separated by skin/lines).
- "ear": components from bright = (min RGB >= 235, alpha >= 60),
  size 6..300 (silhouette-edge specks; stricter threshold so they do not
  merge into the bright fur edge mass).
Selection: centroid inside a region of the same mode, component must not
touch the iris mask (gold dilated 3px). Clearing: alpha = 0 + fringe
growth (face: 2 steps into min>=225 & a>=30; ear: 1 step into
min>=230 & a>=50, inside region+4px) + 1px feather ring (whitish only,
alpha *= 0.4). RGB never modified. Frames with clears above
max(4x median, 1600) are flagged and the asset is NOT written.
Re-encode: exact ANMF durations, q80.

Usage: fix_face3.py <regions.json> [--apply]
regions.json: {asset: [[x0,y0,x1,y1,"face"|"ear"], ...]}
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
MODES = {
    "face": {"thr": 232, "athr": 40, "cap": 1500, "grow_thr": 225, "grow_athr": 30, "steps": 2},
    "ear": {"thr": 235, "athr": 60, "cap": 900, "grow_thr": 230, "grow_athr": 50, "steps": 1},
}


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


def iris_mask(fr):
    R, G, B, a = fr[..., 0], fr[..., 1], fr[..., 2], fr[..., 3]
    gold = (R > 140) & (G > 90) & (B < 110) & ((R.astype(int) - B.astype(int)) > 70) & (a > 128)
    return ndimage.binary_dilation(gold, iterations=3)


def clear_frame(fr, regs):
    out = fr.copy()
    iris = iris_mask(fr)
    edge = ndimage.binary_dilation(fr[..., 3] < 40, iterations=4)
    kill = np.zeros(fr.shape[:2], bool)
    grow_jobs = []
    for mode, P in MODES.items():
        mregs = [r for r in regs if r[4] == mode]
        if not mregs:
            continue
        bright = (fr[..., :3].min(axis=2) >= P["thr"]) & (fr[..., 3] >= P["athr"])
        if not bright.any():
            continue
        lab, _ = ndimage.label(bright)
        in_reg = np.zeros(bright.shape, bool)
        for (x0, y0, x1, y1, _) in mregs:
            in_reg[y0:y1, x0:x1] = True
        mode_kill = np.zeros(bright.shape, bool)
        for i, sl in enumerate(ndimage.find_objects(lab), start=1):
            comp = lab[sl] == i
            sz = int(comp.sum())
            if sz < 6 or sz > P["cap"]:
                continue
            cx = (sl[1].start + sl[1].stop) / 2
            cy = (sl[0].start + sl[0].stop) / 2
            if not in_reg[int(cy), int(cx)]:
                continue
            if iris[sl][comp].any():
                continue
            if mode == "ear" and edge[sl][comp].mean() < 0.25:
                continue  # must hug the silhouette, as in the ear scan
            mode_kill[sl] |= comp
        if mode_kill.any():
            kill |= mode_kill
            zone = np.zeros(bright.shape, bool)
            for (x0, y0, x1, y1, _) in mregs:
                zone[max(y0 - 4, 0):y1 + 4, max(x0 - 4, 0):x1 + 4] = True
            grow_jobs.append((mode_kill, P, zone))
    if not kill.any():
        return out, 0
    cur = kill.copy()
    for mode_kill, P, zone in grow_jobs:
        cand = (fr[..., :3].min(axis=2) >= P["grow_thr"]) & (fr[..., 3] >= P["grow_athr"]) & zone & ~cur
        mk = mode_kill.copy()
        for _ in range(P["steps"]):
            dil = ndimage.binary_dilation(mk, structure=STRUCT)
            new = dil & cand & ~mk
            if not new.any():
                break
            mk |= new
        cur |= mk
    cleared = int(cur.sum())
    out[..., 3] = np.where(cur, 0, out[..., 3])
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
        frames.append(nf.astype(np.uint8))
        per_frame.append(cleared)
        del fr, nf
    nz = [c for c in per_frame if c > 0]
    med = float(np.median(nz)) if nz else 0
    flagged = [f for f, c in enumerate(per_frame) if c > max(4 * med, 1600)]
    total = sum(per_frame)
    print(f"{asset}: frames_with_clears={len(nz)}/{n} total_px={total} median={med:.0f} flagged={flagged}", flush=True)
    if flagged:
        print(f"  !! {asset} flagged {flagged} — NOT written.")
        return {"asset": asset, "per_frame": per_frame, "flagged": flagged, "written": False}
    if apply and total > 0:
        os.makedirs(BACKUP, exist_ok=True)
        bak = os.path.join(BACKUP, f"mascot_{asset}_transparent.webp.pre_face")
        if not os.path.exists(bak):
            shutil.copy2(path, bak)
        pil_frames = [Image.fromarray(fr, "RGBA") for fr in frames]
        pil_frames[0].save(path, format="WEBP", save_all=True,
                           append_images=pil_frames[1:], duration=durs,
                           loop=0, quality=80, method=4)
        print(f"  wrote {asset}", flush=True)
    return {"asset": asset, "per_frame": per_frame, "flagged": [], "written": bool(apply and total > 0)}


def main():
    regions = json.load(open(sys.argv[1]))
    apply = "--apply" in sys.argv
    report = {}
    for asset, regs in regions.items():
        report[asset] = process(asset, regs, apply)
    out = os.path.join(BASE, "v34_work/face/fix_report_supp.json")
    json.dump(report, open(out, "w"), indent=1)
    print("report:", out)


if __name__ == "__main__":
    main()
