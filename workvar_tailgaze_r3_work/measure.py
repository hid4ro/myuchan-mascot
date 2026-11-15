#!/usr/bin/env python3
"""tailgaze_r3 QC measurement (same method as visit_r2/r3):
- gold iris pixel counts per frame (eye region fixed from f001 bbox)
- nose color: darkest cluster near f001 nose position, R-B / R-G per frame (ALL frames)
- character bbox + silhouette area per frame (motion / clipping check)
- f001 vs f_last full-frame diff
Outputs measure.json in workvar_tailgaze_r3_work.
"""
import json
from pathlib import Path
import numpy as np
from PIL import Image

W = Path.home() / "workspace/mascot-apk/workvar_tailgaze_r3_work"
FRAMES = W / "frames"
SRC = Path.home() / "workspace/mascot-apk/animation_assets/mascot_noear_padded.png"
OUT = W / "measure.json"

def gold_mask(arr):
    r = arr[..., 0].astype(int); g = arr[..., 1].astype(int); b = arr[..., 2].astype(int)
    return (r > 140) & (g > 80) & (g < 205) & (b < 105) & ((r - b) > 70)

def nonwhite(arr):
    return (arr[..., 0] < 245) | (arr[..., 1] < 245) | (arr[..., 2] < 245)

def char_bbox(arr):
    ys, xs = np.nonzero(nonwhite(arr))
    if len(xs) == 0:
        return None
    return [int(xs.min()), int(ys.min()), int(xs.max()), int(ys.max())]

files = sorted(FRAMES.glob("f*.png"))
frames = [np.asarray(Image.open(f).convert("RGB")) for f in files]
print(f"frames: {len(frames)} size: {frames[0].shape}")
H, Wd = frames[0].shape[:2]

# --- gold iris bbox from f001, fixed eye region
m0 = gold_mask(frames[0])
ys, xs = np.nonzero(m0)
gx0, gy0, gx1, gy1 = int(xs.min()), int(ys.min()), int(xs.max()), int(ys.max())
print(f"f001 gold bbox: x {gx0}-{gx1}, y {gy0}-{gy1}, count {int(m0.sum())}")
ex0, ey0, ex1, ey1 = max(0, gx0 - 15), max(0, gy0 - 12), gx1 + 15, gy1 + 12

gold_counts = []
for arr in frames:
    sub = arr[ey0:ey1 + 1, ex0:ex1 + 1]
    gold_counts.append(int(gold_mask(sub).sum()))

# --- nose locate in f001: darkest small cluster below eyes, centered
f0 = frames[0]
cx = (gx0 + gx1) // 2
sx0, sx1 = cx - 90, cx + 90
sy0, sy1 = gy1, gy1 + 110
win = f0[sy0:sy1, sx0:sx1].astype(int)
lum = win.sum(axis=2)
idx = np.argsort(lum.ravel())[:12]
ys, xs = np.unravel_index(idx, lum.shape)
ncx, ncy = int(xs.mean()) + sx0, int(ys.mean()) + sy0
print(f"nose centroid in f001: ({ncx}, {ncy})")
nose_rgb_f001 = f0[max(0, ncy-2):ncy+3, max(0, ncx-2):ncx+3].reshape(-1, 3).mean(axis=0)
print(f"nose 5x5 mean RGB f001: {nose_rgb_f001}")

# --- source nose for reference
src = np.asarray(Image.open(SRC).convert("RGB"))
ms = gold_mask(src)
ys, xs = np.nonzero(ms)
sgx0, sgy0, sgx1, sgy1 = int(xs.min()), int(ys.min()), int(xs.max()), int(ys.max())
scx = (sgx0 + sgx1) // 2
swin = src[sgy1:sgy1 + 180, scx - 150:scx + 150].astype(int)
slum = swin.sum(axis=2)
sidx = np.argsort(slum.ravel())[:20]
sys_, sxs = np.unravel_index(sidx, slum.shape)
sncx, sncy = int(sxs.mean()) + scx - 150, int(sys_.mean()) + sgy1
nose_rgb_src = src[max(0, sncy-3):sncy+4, max(0, sncx-3):sncx+4].reshape(-1, 3).mean(axis=0)
print(f"source nose centroid: ({sncx}, {sncy}) RGB mean: {nose_rgb_src}")

# --- per-frame nose tracking (all frames)
nose_stats = []
R = 26
for i, arr in enumerate(frames):
    wx0, wy0 = max(0, ncx - R), max(0, ncy - R)
    win = arr[wy0:ncy + R + 1, wx0:ncx + R + 1].astype(int)
    lum = win.sum(axis=2)
    idx = np.argsort(lum.ravel())[:12]
    ys, xs = np.unravel_index(idx, lum.shape)
    px = win.reshape(-1, 3)[idx]
    mean = px.mean(axis=0)
    nose_stats.append({
        "frame": i + 1,
        "dark12_mean_rgb": [round(float(v), 1) for v in mean],
        "dark12_RminusB": round(float(mean[0] - mean[2]), 1),
        "dark12_RminusG": round(float(mean[0] - mean[1]), 1),
        "centroid": [int(xs.mean()) + wx0, int(ys.mean()) + wy0],
    })

bboxes = [char_bbox(a) for a in frames]
silhouette = [int(nonwhite(a).sum()) for a in frames]

# f001 vs last frame diff
d = np.abs(frames[0].astype(int) - frames[-1].astype(int))
enddiff = {"mean_abs": round(float(d.mean()), 3),
           "pct_px_over30": round(float((d.max(axis=2) > 30).mean() * 100), 2)}
print(f"f001 vs f{len(frames)}: {enddiff}")

# consecutive-frame motion magnitude (mean abs diff) to quantify liveliness
motion = []
prev = frames[0].astype(int)
for arr in frames[1:]:
    a = arr.astype(int)
    motion.append(round(float(np.abs(a - prev).mean()), 3))
    prev = a

clip_frames = [i + 1 for i, b in enumerate(bboxes)
               if b and (b[0] <= 2 or b[1] <= 2 or b[2] >= Wd - 3 or b[3] >= H - 3)]

data = {
    "n_frames": len(frames),
    "gold_eye_region": [ex0, ey0, ex1, ey1],
    "gold_counts": gold_counts,
    "nose_f001": {"centroid": [ncx, ncy], "rgb_5x5_mean": [round(float(v), 1) for v in nose_rgb_f001]},
    "nose_source": {"centroid": [sncx, sncy], "rgb_mean": [round(float(v), 1) for v in nose_rgb_src]},
    "nose_stats": nose_stats,
    "bboxes": bboxes,
    "silhouette_area": silhouette,
    "motion_mean_abs": motion,
    "end_diff": enddiff,
    "clip_frames": clip_frames,
}
OUT.write_text(json.dumps(data, indent=1))
g = np.array(gold_counts)
print(f"gold: f001={g[0]} min={g.min()} max={g.max()} frames_below_25pct={int((g < g[0]*0.25).sum())} frames_zero={int((g==0).sum())}")
low_runs = []
run = 0
for v in g < g[0] * 0.25:
    run = run + 1 if v else 0
    low_runs.append(run)
print(f"longest sub-25% run: {max(low_runs) if low_runs else 0}")
ns = np.array([s["dark12_RminusB"] for s in nose_stats])
print(f"nose dark12 R-B (all frames): f001={ns[0]:.1f} min={ns.min():.1f} max={ns.max():.1f} mean={ns.mean():.1f}")
sa = np.array(silhouette)
print(f"silhouette area: f001={sa[0]} min={sa.min()} max={sa.max()} mean={sa.mean():.0f}")
mo = np.array(motion)
print(f"motion mean-abs-diff: mean={mo.mean():.2f} max={mo.max():.2f} (frame {int(mo.argmax())+1}->{int(mo.argmax())+2})")
print(f"bbox f001={bboxes[0]} fmid={bboxes[len(bboxes)//2]} flast={bboxes[-1]} clip_frames={clip_frames}")
print("written", OUT)
