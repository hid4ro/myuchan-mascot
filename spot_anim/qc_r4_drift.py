#!/usr/bin/env python
"""r4 raw takes drift analysis: per-frame MAD vs keyframe a2, gold-eye counts,
color stats. Used to choose the faithful segment for ping-pong construction."""
import json, os, sys
import numpy as np
from PIL import Image

D = os.path.expanduser("~/workspace/mascot-apk/spot_anim")
ORIG_MEAN_RGB = (182.1, 163.4, 193.2)  # mascot_noear_padded.png
ORIG_SAT = 0.186

def char_mask(img):
    mx = img.max(axis=2); mn = img.min(axis=2)
    return (mx < 245) | ((mx - mn) > 18)

def gold_count(img):
    r, g, b = img[:, :, 0], img[:, :, 1], img[:, :, 2]
    m = (r > 140) & (g > 80) & (g < 205) & (b < 105) & ((r - b) > 70)
    return int(m.sum())

def load_frames(d):
    files = sorted(f for f in os.listdir(d) if f.startswith("f") and f.endswith(".png"))
    return [np.asarray(Image.open(os.path.join(d, f)).convert("RGB")).astype(np.float32) for f in files]

def main(tag):
    d = os.path.join(D, f"r4_raw_{tag}_frames")
    frames = load_frames(d)
    n = len(frames)
    a2 = np.asarray(Image.open(os.path.join(D, "r3_keyframe_a2.png")).convert("RGB").resize((960, 960))).astype(np.float32)
    a2g = np.asarray(Image.open(os.path.join(D, "r3_keyframe_a2.png")).convert("L").resize((240, 240))).astype(np.float32)
    mads, mads_small = [], []
    for f in frames:
        mads.append(float(np.abs(f - a2).mean()))
        fs = np.asarray(Image.fromarray(f.astype(np.uint8)).convert("L").resize((240, 240))).astype(np.float32)
        mads_small.append(float(np.abs(fs - a2g).mean()))
    golds = [gold_count(f) for f in frames]
    # color stats every 10th frame
    means, sats = [], []
    for i in range(0, n, 10):
        img = frames[i]; m = char_mask(img); px = img[m]
        means.append(px.mean(axis=0))
        mx = px.max(axis=1); mn = px.min(axis=1)
        sats.append(float(((mx - mn) / np.maximum(mx, 1)).mean()))
    mean_rgb = np.array(means).mean(axis=0)
    dist = float(np.linalg.norm(mean_rgb - np.array(ORIG_MEAN_RGB)))
    base = golds[0]
    low_runs = []; run = None
    for i, gv in enumerate(golds):
        if base > 0 and gv < 0.25 * base:
            if run is None: run = [i + 1, i + 1]
            else: run[1] = i + 1
        else:
            if run: low_runs.append(run); run = None
    if run: low_runs.append(run)
    out = {
        "frames": n,
        "mean_rgb": [round(float(x), 1) for x in mean_rgb],
        "color_dist_vs_orig": round(dist, 1),
        "mean_saturation": round(float(np.mean(sats)), 3),
        "sat_range": [round(float(np.min(sats)), 3), round(float(np.max(sats)), 3)],
        "gold_f001": base, "gold_low_runs(<25%)": low_runs, "gold_min": int(min(golds)),
        "mad_vs_a2_first": round(mads[0], 2),
        "mad_vs_a2_by_24": {str(i + 1): round(mads[i], 2) for i in range(0, n, 24)},
        "mad_small_vs_a2_by_24": {str(i + 1): round(mads_small[i], 2) for i in range(0, n, 24)},
        "mad_vs_a2_max_first120": round(max(mads[:120]), 2),
        "mad_vs_a2_max_first72": round(max(mads[:72]), 2),
    }
    print(tag, json.dumps(out, ensure_ascii=False, indent=1))
    return out

if __name__ == "__main__":
    res = {}
    for tag in ["take1", "take2"]:
        res[tag] = main(tag)
    with open(os.path.join(D, "qc_numbers_r4_raw.json"), "w") as fh:
        json.dump(res, fh, ensure_ascii=False, indent=1)
