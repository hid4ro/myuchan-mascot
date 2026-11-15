#!/usr/bin/env python3
"""visit_r2 QC measurement:
- gold iris pixel counts per frame (eye region fixed from f001 bbox, same method as yawn_r4)
- nose color measurement: locate the nose in the source image (dark dot on muzzle),
  then track a small ROI around the corresponding position in every frame and
  measure pinkness (R-B, R-G) of the darkest cluster / ROI statistics.
- character bbox per frame (non-white pixels) for position/size stability.
Outputs JSON to stdout file.
"""
import json, sys
from pathlib import Path
import numpy as np
from PIL import Image

FRAMES = Path.home() / "workspace/mascot-apk/visit_r2_work/frames"
SRC = Path.home() / "workspace/mascot-apk/animation_assets/mascot_noear_padded.png"
OUT = Path.home() / "workspace/mascot-apk/visit_r2_work/measure.json"

def gold_mask(arr):
    r = arr[..., 0].astype(int); g = arr[..., 1].astype(int); b = arr[..., 2].astype(int)
    return (r > 140) & (g > 80) & (g < 205) & (b < 105) & ((r - b) > 70)

def char_bbox(arr):
    nonwhite = (arr[..., 0] < 245) | (arr[..., 1] < 245) | (arr[..., 2] < 245)
    ys, xs = np.nonzero(nonwhite)
    if len(xs) == 0:
        return None
    return [int(xs.min()), int(ys.min()), int(xs.max()), int(ys.max())]

files = sorted(FRAMES.glob("f*.png"))
frames = []
for f in files:
    frames.append(np.asarray(Image.open(f).convert("RGB")))
print(f"frames: {len(frames)} size: {frames[0].shape}")

# --- gold iris: bbox from f001, then fixed eye region (union of both eyes with margin)
m0 = gold_mask(frames[0])
ys, xs = np.nonzero(m0)
gx0, gy0, gx1, gy1 = int(xs.min()), int(ys.min()), int(xs.max()), int(ys.max())
print(f"f001 gold bbox: x {gx0}-{gx1}, y {gy0}-{gy1}, count {int(m0.sum())}")
# eye region: expand bbox a bit (same spirit as yawn_r4 fixed region)
ex0, ey0, ex1, ey1 = max(0, gx0 - 15), max(0, gy0 - 12), gx1 + 15, gy1 + 12

gold_counts = []
for i, arr in enumerate(frames):
    sub = arr[ey0:ey1 + 1, ex0:ex1 + 1]
    gold_counts.append(int(gold_mask(sub).sum()))

# --- nose: find in SOURCE image first.
src = np.asarray(Image.open(SRC).convert("RGB"))
# The source is 1600x1600; the generated frames are 960x960 with generator reframing.
# Instead of mapping from source, locate the nose in f001 directly:
# the nose is the small dark dot on the muzzle, between/below the eyes.
# Search region: below eye bbox, centered horizontally between the eyes, small window.
f0 = frames[0]
cx = (gx0 + gx1) // 2
# search window: x center +-90, y from eye bottom to +110
sx0, sx1 = cx - 90, cx + 90
sy0, sy1 = gy1, gy1 + 110
win = f0[sy0:sy1, sx0:sx1].astype(int)
lum = win.sum(axis=2)
# darkest small cluster: take the 12 darkest pixels centroid
idx = np.argsort(lum.ravel())[:12]
ys, xs = np.unravel_index(idx, lum.shape)
ncx, ncy = int(xs.mean()) + sx0, int(ys.mean()) + sy0
print(f"nose centroid in f001: ({ncx}, {ncy})")
nose_rgb_f001 = f0[max(0, ncy-2):ncy+3, max(0, ncx-2):ncx+3].reshape(-1, 3).mean(axis=0)
print(f"nose 5x5 mean RGB f001: {nose_rgb_f001}")

# source nose: same procedure on source image gold bbox
ms = gold_mask(src)
ys, xs = np.nonzero(ms)
sgx0, sgy0, sgx1, sgy1 = int(xs.min()), int(ys.min()), int(xs.max()), int(ys.max())
scx = (sgx0 + sgx1) // 2
swin = src[sgy1:sgy1 + 180, scx - 150:scx + 150].astype(int)
slum = swin.sum(axis=2)
sidx = np.argsort(slum.ravel())[:20]
sys_, sxs = np.unravel_index(sidx, slum.shape)
sncx, sncy = int(sxs.mean()) + scx - 150, int(sys_.mean()) + sgy1
nose_rgb_src = src[max(0, sncy-3):sncy+4, max(0, ncx*0+sncy-3):sncy+4]  # placeholder fix below
nose_rgb_src = src[max(0, sncy-3):sncy+4, max(0, sncx-3):sncx+4].reshape(-1, 3).mean(axis=0)
print(f"source nose centroid: ({sncx}, {sncy}) RGB mean: {nose_rgb_src}")

# --- per-frame nose tracking: search small window around f001 nose position for darkest cluster
nose_stats = []
R = 26  # search radius
for i, arr in enumerate(frames):
    wx0, wy0 = max(0, ncx - R), max(0, ncy - R)
    win = arr[wy0:ncy + R + 1, wx0:ncx + R + 1].astype(int)
    lum = win.sum(axis=2)
    idx = np.argsort(lum.ravel())[:12]
    ys, xs = np.unravel_index(idx, lum.shape)
    px = win.reshape(-1, 3)[idx]  # darkest 12 px colors
    mean = px.mean(axis=0)
    nose_stats.append({
        "frame": i + 1,
        "dark12_mean_rgb": [round(float(v), 1) for v in mean],
        "dark12_RminusB": round(float(mean[0] - mean[2]), 1),
        "dark12_RminusG": round(float(mean[0] - mean[1]), 1),
        "centroid": [int(xs.mean()) + wx0, int(ys.mean()) + wy0],
    })

bboxes = [char_bbox(a) for a in frames]

data = {
    "n_frames": len(frames),
    "gold_eye_region": [ex0, ey0, ex1, ey1],
    "gold_counts": gold_counts,
    "nose_f001": {"centroid": [ncx, ncy], "rgb_5x5_mean": [round(float(v), 1) for v in nose_rgb_f001]},
    "nose_source": {"centroid": [sncx, sncy], "rgb_mean": [round(float(v), 1) for v in nose_rgb_src]},
    "nose_stats": nose_stats,
    "bboxes": bboxes,
}
OUT.write_text(json.dumps(data, indent=1))
g = np.array(gold_counts)
print(f"gold: f001={g[0]} min={g.min()} max={g.max()} frames_below_25pct={int((g < g[0]*0.25).sum())}")
ns = np.array([s["dark12_RminusB"] for s in nose_stats])
print(f"nose dark12 R-B: f001={ns[0]:.1f} min={ns.min():.1f} max={ns.max():.1f} mean={ns.mean():.1f}")
print(f"bbox f001={bboxes[0]} fmid={bboxes[len(bboxes)//2]} flast={bboxes[-1]}")
print("written", OUT)
