#!/usr/bin/env python3
"""Ground-truth remnant detection: a WebP pixel is a background remnant if
it is bright and present (alpha >= 60) in the WebP but the corresponding
pixel in the RAW source frame is flat studio background (3x3 min-channel
>= 248). Alignment WebP->raw is a scale+translate affine fitted per asset
by maximizing alpha-silhouette IoU against the rgba frames (same 960
canvas as raw). Frame correspondence is ping-pong, verified by IoU.
Usage: rawtest.py <asset_name> <frames_dir>   (pilot / single asset)
"""
import json
import os
import sys

import numpy as np
from PIL import Image
from scipy import ndimage

ASSETS = os.path.expanduser("~/workspace/mascot-apk/animation_assets")


def load_webp_alpha(path):
    im = Image.open(path)
    n = im.n_frames
    alphas = []
    for f in range(n):
        im.seek(f)
        alphas.append(np.asarray(im.convert("RGBA"))[..., 3])
    return alphas


def load_dir_alpha(d, sub):
    files = sorted(os.listdir(os.path.join(d, sub)))
    return [np.asarray(Image.open(os.path.join(d, sub, f)).convert("RGBA"))[..., 3] for f in files]


def load_dir_rgb(d, sub):
    files = sorted(os.listdir(os.path.join(d, sub)))
    return [np.asarray(Image.open(os.path.join(d, sub, f)).convert("RGB")) for f in files]


def fit_affine(wa, ra):
    """Return (S, Tx, Ty) with webp_coord = S * raw_coord + T, fitted by IoU."""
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
        inter = (mapped & w).sum()
        union = (mapped | w).sum()
        return inter / union if union else 0.0

    best = (iou(S, Tx, Ty), S, Tx, Ty)
    for _ in range(3):
        improved = False
        for dS in (-0.004, -0.002, 0.002, 0.004):
            for dT in (-3, -1.5, 1.5, 3):
                for cand in [(best[1] + dS, best[2], best[3]), (best[1], best[2] + dT, best[3]), (best[1], best[2], best[3] + dT)]:
                    v = iou(*cand)
                    if v > best[0]:
                        best = (v, *cand); improved = True
        if not improved:
            break
    return best  # (iou, S, Tx, Ty)


def pingpong_index(f, U):
    if f < U:
        return f
    return 2 * U - 2 - f


def main():
    asset = sys.argv[1]
    frames_dir = os.path.join(ASSETS, sys.argv[2])
    webp_path = os.path.join(ASSETS, f"mascot_{asset}_transparent.webp")
    im = Image.open(webp_path)
    n = im.n_frames
    rgba_alphas = load_dir_alpha(frames_dir, "rgba")
    U = len(rgba_alphas)
    webp_alphas = load_webp_alpha(webp_path)
    iou0, S, Tx, Ty = fit_affine(webp_alphas[0], rgba_alphas[0])
    print(f"{asset}: U={U} N={n} affine S={S:.4f} T=({Tx:.1f},{Ty:.1f}) IoU0={iou0:.4f}")

    # verify frame correspondence by IoU on sampled frames
    H, W = webp_alphas[0].shape
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float64)
    rx = np.round((xx - Tx) / S).astype(int)
    ry = np.round((yy - Ty) / S).astype(int)
    ok = (rx >= 0) & (rx < 960) & (ry >= 0) & (ry < 960)

    def frame_iou(f):
        u = pingpong_index(f, U)
        ra = rgba_alphas[u]
        mapped = np.zeros((H, W), bool)
        mapped[ok] = ra[ry[ok], rx[ok]] > 128
        w = webp_alphas[f] > 128
        return (mapped & w).sum() / max((mapped | w).sum(), 1)

    for f in [0, 40, 97, 119, 120, 180, 237]:
        if f < n:
            print(f"  frame {f} (src {pingpong_index(f, U)}): IoU={frame_iou(f):.4f}")


if __name__ == "__main__":
    main()
