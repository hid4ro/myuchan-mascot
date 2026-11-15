#!/usr/bin/env python3
"""Definitive remnant detection via raw-frame ground truth.

Per asset: fit WebP->raw affine (scale+translate) by alpha-IoU against the
rgba frames; frame correspondence is ping-pong (verified by IoU in pilot).
A WebP pixel is a remnant seed if it is bright (min RGB >= 232, alpha >= 60)
and maps to raw background eroded by 7x7 (raw min-channel >= 250) — i.e.
it sits deep inside a background region of the raw frame, not merely near
a hair-strand edge. Seeds (components >= 15px) confirm a remnant; the full
remnant region is the seed's connected bright component plus fringe growth.

Tier-B candidates: bright flat cores (min RGB >= 246, alpha > 150,
size >= 20, per-channel std <= 5) whose centroid maps to raw background
(3x3 erosion) but which produced no strong seed — exported for visual
review, NOT auto-cleared.

Usage: detect_remnants.py <out.json> <asset:frames_dir> [...]
"""
import json
import os
import sys

import numpy as np
from PIL import Image
from scipy import ndimage

ASSETS = os.path.expanduser("~/workspace/mascot-apk/animation_assets")
STRUCT3 = np.ones((3, 3), bool)
STRUCT7 = np.ones((7, 7), bool)


def fit_affine(wa, ra):
    def bbox(a):
        ys, xs = np.nonzero(a > 128)
        return xs.min(), ys.min(), xs.max(), ys.max()

    wb = bbox(wa); rb = bbox(ra)
    S = ((wb[2] - wb[0]) / (rb[2] - rb[0]) + (wb[3] - wb[1]) / (rb[3] - rb[1])) / 2
    Tx = wb[0] - S * rb[0]
    Ty = wb[1] - S * rb[1]
    H, W = wa.shape
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float64)

    def iou(S, Tx, Ty):
        rx = np.round((xx - Tx) / S).astype(int)
        ry = np.round((yy - Ty) / S).astype(int)
        ok = (rx >= 0) & (rx < ra.shape[1]) & (ry >= 0) & (ry < ra.shape[0])
        mapped = np.zeros(wa.shape, bool)
        mapped[ok] = ra[ry[ok], rx[ok]] > 128
        w = wa > 128
        return (mapped & w).sum() / max((mapped | w).sum(), 1)

    best = (iou(S, Tx, Ty), S, Tx, Ty)
    for _ in range(3):
        improved = False
        for dS in (-0.004, -0.002, 0.002, 0.004):
            for cand in [(best[1] + dS, best[2], best[3])]:
                v = iou(*cand)
                if v > best[0]:
                    best = (v, *cand); improved = True
        for dT in (-3, -1.5, 1.5, 3):
            for cand in [(best[1], best[2] + dT, best[3]), (best[1], best[2], best[3] + dT)]:
                v = iou(*cand)
                if v > best[0]:
                    best = (v, *cand); improved = True
        if not improved:
            break
    return best  # (iou, S, Tx, Ty)


def pingpong_index(f, U):
    return f if f < U else 2 * U - 2 - f


def process(asset, frames_dir):
    webp_path = os.path.join(ASSETS, f"mascot_{asset}_transparent.webp")
    im = Image.open(webp_path)
    n = im.n_frames
    raw_files = sorted(os.listdir(os.path.join(frames_dir, "raw")))
    rgba_files = sorted(os.listdir(os.path.join(frames_dir, "rgba")))
    U = len(raw_files)
    rgba0 = np.asarray(Image.open(os.path.join(frames_dir, "rgba", rgba_files[0])).convert("RGBA"))[..., 3]
    im.seek(0)
    wa0 = np.asarray(im.convert("RGBA"))[..., 3]
    iou0, S, Tx, Ty = fit_affine(wa0, rgba0)

    H, W = wa0.shape
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float64)
    rx = np.round((xx - Tx) / S).astype(int)
    ry = np.round((yy - Ty) / S).astype(int)
    ok = (rx >= 0) & (rx < 960) & (ry >= 0) & (ry < 960)

    bg_cache = {}

    def bg_masks(u):
        if u not in bg_cache:
            rgb = np.asarray(Image.open(os.path.join(frames_dir, "raw", raw_files[u])).convert("RGB")).astype(int)
            bg = rgb.min(axis=2) >= 250
            bg_cache[u] = (
                ndimage.binary_erosion(bg, structure=STRUCT3),
                ndimage.binary_erosion(bg, structure=STRUCT7),
            )
        return bg_cache[u]

    frames_out = {}
    tier_b = []
    for f in range(n):
        im.seek(f)
        fr = np.asarray(im.convert("RGBA")).astype(int)
        u = pingpong_index(f, U)
        bg3, bg7 = bg_masks(u)
        map3 = np.zeros((H, W), bool); map3[ok] = bg3[ry[ok], rx[ok]]
        map7 = np.zeros((H, W), bool); map7[ok] = bg7[ry[ok], rx[ok]]
        bright = (fr[..., :3].min(axis=2) >= 232) & (fr[..., 3] >= 60)
        if not bright.any():
            continue
        seed = bright & map7
        lab, m = ndimage.label(seed)
        seeds = []
        for i, sl in enumerate(ndimage.find_objects(lab), start=1):
            if int((lab[sl] == i).sum()) >= 15:
                seeds.append(i)
        cleared_comps = []
        if seeds:
            blab, _ = ndimage.label(bright)
            keep_labels = set()
            for i in seeds:
                ys, xs = np.nonzero(lab == i)
                keep_labels.add(int(blab[ys[0], xs[0]]))
            for kl in keep_labels:
                sl = ndimage.find_objects(blab == kl)
                sz = int((blab == kl).sum())
                cleared_comps.append({"size": sz, "bbox": [int(sl[0][1].start), int(sl[0][0].start), int(sl[0][1].stop), int(sl[0][0].stop)]})
        if cleared_comps:
            frames_out[f] = cleared_comps
        # tier-B: flat bright cores mapping to bg3 without strong seed
        core = (fr[..., :3].min(axis=2) >= 246) & (fr[..., 3] > 150)
        if core.any():
            clab, cm = ndimage.label(core)
            seed_labels = set()
            if seeds:
                for i in seeds:
                    ys, xs = np.nonzero(lab == i)
                    seed_labels.add(int(clab[ys[0], xs[0]]))
            for i, sl in enumerate(ndimage.find_objects(clab), start=1):
                if i in seed_labels:
                    continue
                comp = clab[sl] == i
                sz = int(comp.sum())
                if sz < 20:
                    continue
                rgb = fr[sl][..., :3][comp].astype(float)
                if (rgb.std(axis=0) > 5).any():
                    continue
                ys, xs = np.nonzero(clab == i)
                cy, cx = float(ys.mean()), float(xs.mean())
                if map3[int(round(cy)), int(round(cx))]:
                    tier_b.append({"frame": f, "size": sz,
                                   "bbox": [int(sl[1].start), int(sl[0].start), int(sl[1].stop), int(sl[0].stop)],
                                   "cx": round(cx, 1), "cy": round(cy, 1)})
    return {"iou0": round(float(iou0), 4), "S": round(float(S), 4), "T": [round(float(Tx), 1), round(float(Ty), 1)],
            "frames": frames_out, "tier_b": tier_b}


def main():
    out_path = sys.argv[1]
    pairs = [a.split(":") for a in sys.argv[2:]]
    result = {}
    for asset, fd in pairs:
        r = process(asset, os.path.join(ASSETS, fd))
        result[asset] = r
        nc = sum(len(v) for v in r["frames"].values())
        print(f"{asset}: IoU0={r['iou0']} clear_frames={len(r['frames'])} clear_comps={nc} tierB={len(r['tier_b'])}", flush=True)
    with open(out_path, "w") as fh:
        json.dump(result, fh, indent=1)
    print("wrote", out_path)


if __name__ == "__main__":
    main()
