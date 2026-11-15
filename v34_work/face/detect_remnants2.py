#!/usr/bin/env python3
"""Remnant detection v2 — raw ground truth + face-band restriction.

Auto-clear candidates: bright WebP pixels (min RGB >= 232, alpha >= 60)
mapping to strict raw background (min-channel >= 252, eroded 7x7), in
components of size 15..600 whose centroid lies in the face band
(eye_top-40 .. eye_bottom+110; eyes from gold-iris clusters, per-asset
median fallback). Everything else that seeds is exported as tier-B for
visual review (never auto-cleared).

Usage: detect_remnants2.py <out.json> <asset:frames_dir> [...]
"""
import json
import os
import sys

import numpy as np
from PIL import Image
from scipy import ndimage

ASSETS = os.path.expanduser("~/workspace/mascot-apk/animation_assets")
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
            v = iou(best[1] + dS, best[2], best[3])
            if v > best[0]:
                best = (v, best[1] + dS, best[2], best[3]); improved = True
        for dT in (-3, -1.5, 1.5, 3):
            for cand in [(best[1], best[2] + dT, best[3]), (best[1], best[2], best[3] + dT)]:
                v = iou(*cand)
                if v > best[0]:
                    best = (v, *cand); improved = True
        if not improved:
            break
    return best


def pingpong_index(f, U):
    return f if f < U else 2 * U - 2 - f


def eye_band(fr):
    R, G, B, a = fr[..., 0], fr[..., 1], fr[..., 2], fr[..., 3]
    gold = (R > 140) & (G > 90) & (B < 110) & ((R.astype(int) - B.astype(int)) > 70) & (a > 128)
    if gold.sum() < 40:
        return None
    ys = np.nonzero(gold.any(axis=1))[0]
    return int(ys.min()) - 40, int(ys.max()) + 110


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

    # asset-median eye band fallback
    bands = []
    for f in range(0, n, 12):
        im.seek(f)
        b = eye_band(np.asarray(im.convert("RGBA")).astype(int))
        if b:
            bands.append(b)
    med_band = (int(np.median([b[0] for b in bands])), int(np.median([b[1] for b in bands]))) if bands else (280, 520)

    bg_cache = {}

    def bg7(u):
        if u not in bg_cache:
            rgb = np.asarray(Image.open(os.path.join(frames_dir, "raw", raw_files[u])).convert("RGB")).astype(int)
            bg_cache[u] = ndimage.binary_erosion(rgb.min(axis=2) >= 252, structure=STRUCT7)
        return bg_cache[u]

    frames_out = {}
    tier_b = []
    for f in range(n):
        im.seek(f)
        fr = np.asarray(im.convert("RGBA")).astype(int)
        u = pingpong_index(f, U)
        mapped = np.zeros((H, W), bool)
        mapped[ok] = bg7(u)[ry[ok], rx[ok]]
        bright = (fr[..., :3].min(axis=2) >= 232) & (fr[..., 3] >= 60)
        if not bright.any():
            continue
        band = eye_band(fr) or med_band
        seed = bright & mapped
        lab, m = ndimage.label(seed)
        if m == 0:
            continue
        blab, _ = ndimage.label(bright)
        seen = set()
        for i, sl in enumerate(ndimage.find_objects(lab), start=1):
            sz = int((lab[sl] == i).sum())
            if sz < 15:
                continue
            ys, xs = np.nonzero(lab[sl] == i)
            gy, gx = sl[0].start + ys[0], sl[1].start + xs[0]
            kl = int(blab[gy, gx])
            if kl in seen:
                continue
            seen.add(kl)
            ksl = ndimage.find_objects(blab == kl)[0]
            ksz = int((blab == kl).sum())
            cy = (ksl[0].start + ksl[0].stop) / 2
            rec = {"size": ksz, "bbox": [int(ksl[1].start), int(ksl[0].start), int(ksl[1].stop), int(ksl[0].stop)],
                   "seed": sz}
            if band[0] <= cy <= band[1] and ksz <= 600:
                frames_out.setdefault(f, []).append(rec)
            else:
                tier_b.append({"frame": f, **rec})
    return {"iou0": round(float(iou0), 4), "frames": frames_out, "tier_b": tier_b}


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
