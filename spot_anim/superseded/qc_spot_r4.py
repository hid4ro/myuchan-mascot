#!/usr/bin/env python
"""r4 final QC: numbers + sheets for the delivered ping-pong takes.
Sheets:
- qc_sheet_all_r4_{tag}.png   : every 4th frame of the final loop
- qc_sheet_face_r4_{tag}.png  : face-region crops, every 6th frame
- qc_compare_r4_{tag}.png     : original / a2 / f_first / f_turn / f_last
- qc_leg_r4_{tag}.png         : a2 leg crop + leg crops from 6 points of the loop
Numbers: color vs orig & vs a2, gold-eye runs, MAD vs a2 across loop, start/end MAD, bbox.
"""
import json, math, os, sys
import numpy as np
from PIL import Image

D = os.path.expanduser("~/workspace/mascot-apk/spot_anim")
ORIG_MEAN_RGB = np.array((182.1, 163.4, 193.2))   # mascot_noear_padded.png
A2_MEAN_RGB = np.array((178.9, 162.4, 193.6))     # r3_keyframe_a2.png (r3 report)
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

def analyze(tag):
    d = os.path.join(D, f"r4_{tag}_frames")
    frames = load_frames(d)
    n = len(frames)
    h, w = frames[0].shape[:2]
    a2 = np.asarray(Image.open(os.path.join(D, "r3_keyframe_a2.png")).convert("RGB").resize((w, h))).astype(np.float32)
    # per-frame MAD vs a2
    mads = [float(np.abs(f - a2).mean()) for f in frames]
    # color stats every 6th frame
    means, sats = [], []
    for i in range(0, n, 6):
        img = frames[i]; m = char_mask(img); px = img[m]
        means.append(px.mean(axis=0))
        mx = px.max(axis=1); mn = px.min(axis=1)
        sats.append(float(((mx - mn) / np.maximum(mx, 1)).mean()))
    mean_rgb = np.array(means).mean(axis=0)
    golds = [gold_count(f) for f in frames]
    base = golds[0]
    low_runs = []; run = None
    for i, gv in enumerate(golds):
        if base > 0 and gv < 0.25 * base:
            if run is None: run = [i + 1, i + 1]
            else: run[1] = i + 1
        else:
            if run: low_runs.append(run); run = None
    if run: low_runs.append(run)
    a = frames[0].mean(axis=2); b = frames[-1].mean(axis=2)
    se_mad = float(np.abs(a - b).mean())
    def bbox(img):
        m = char_mask(img); ys, xs = np.where(m)
        return [int(xs.min()), int(ys.min()), int(xs.max()), int(ys.max())]
    res = {
        "frames": n, "size": [w, h],
        "mean_rgb": [round(float(x), 1) for x in mean_rgb],
        "color_dist_vs_orig": round(float(np.linalg.norm(mean_rgb - ORIG_MEAN_RGB)), 1),
        "color_dist_vs_a2": round(float(np.linalg.norm(mean_rgb - A2_MEAN_RGB)), 1),
        "mean_saturation": round(float(np.mean(sats)), 3),
        "sat_range": [round(float(np.min(sats)), 3), round(float(np.max(sats)), 3)],
        "gold_f001": base, "gold_low_runs(<25%)": low_runs, "gold_min": int(min(golds)),
        "mad_vs_a2_max": round(max(mads), 2), "mad_vs_a2_mean": round(float(np.mean(mads)), 2),
        "start_end_MAD": round(se_mad, 2),
        "bbox_first": bbox(frames[0]), "bbox_turn": bbox(frames[n // 2]), "bbox_last": bbox(frames[-1]),
    }
    # --- sheets ---
    # all-frames sheet every 4th
    idx = list(range(0, n, 4))
    tw = 156; cols = 10; rows = math.ceil(len(idx) / cols)
    sheet = Image.new("RGB", (cols * tw, rows * tw), (255, 255, 255))
    for k, i in enumerate(idx):
        im = Image.fromarray(frames[i].astype(np.uint8)).resize((tw, tw))
        sheet.paste(im, ((k % cols) * tw, (k // cols) * tw))
    sheet.save(os.path.join(D, f"qc_sheet_all_r4_{tag}.png"))
    # face sheet: profile face region (right-center), every 6th frame
    fx0, fy0, fx1, fy1 = int(w * 0.33), int(h * 0.05), w, int(h * 0.62)
    idx = list(range(0, n, 6))
    cw, ch = fx1 - fx0, fy1 - fy0
    tw2 = 200; th2 = int(tw2 * ch / cw); cols2 = 8; rows2 = math.ceil(len(idx) / cols2)
    sheet2 = Image.new("RGB", (cols2 * tw2, rows2 * th2), (255, 255, 255))
    for k, i in enumerate(idx):
        im = Image.fromarray(frames[i].astype(np.uint8)).crop((fx0, fy0, fx1, fy1)).resize((tw2, th2))
        sheet2.paste(im, ((k % cols2) * tw2, (k // cols2) * th2))
    sheet2.save(os.path.join(D, f"qc_sheet_face_r4_{tag}.png"))
    # identity compare: orig / a2 / first / turn / last
    orig = Image.open(os.path.expanduser("~/workspace/mascot-apk/animation_assets/mascot_noear_padded.png")).convert("RGB").resize((320, 320))
    a2im = Image.open(os.path.join(D, "r3_keyframe_a2.png")).convert("RGB").resize((320, 320))
    comp = Image.new("RGB", (320 * 5, 320), (255, 255, 255))
    comp.paste(orig, (0, 0)); comp.paste(a2im, (320, 0))
    for j, i in enumerate([0, n // 2, n - 1]):
        comp.paste(Image.fromarray(frames[i].astype(np.uint8)).resize((320, 320)), (320 * (j + 2), 0))
    comp.save(os.path.join(D, f"qc_compare_r4_{tag}.png"))
    # leg compare: a2 leg crop + 6 loop points, lower-body region
    lx0, ly0, lx1, ly1 = int(w * 0.22), int(h * 0.52), int(w * 0.78), h
    lw = 300; lh = int(lw * (ly1 - ly0) / (lx1 - lx0))
    pts = [0, n // 5, 2 * n // 5, n // 2, 3 * n // 5, 4 * n // 5, n - 1]
    strip = Image.new("RGB", (lw * (len(pts) + 1), lh), (255, 255, 255))
    strip.paste(a2im.crop((int(1600 * 0.22), int(1600 * 0.52), int(1600 * 0.78), 1600)).resize((lw, lh)), (0, 0))
    for j, i in enumerate(pts):
        im = Image.fromarray(frames[i].astype(np.uint8)).crop((lx0, ly0, lx1, ly1)).resize((lw, lh))
        strip.paste(im, (lw * (j + 1), 0))
    strip.save(os.path.join(D, f"qc_leg_r4_{tag}.png"))
    print(tag, json.dumps(res, ensure_ascii=False, indent=1))
    return res

if __name__ == "__main__":
    out = {}
    for tag in ["take1", "take2"]:
        out[tag] = analyze(tag)
    with open(os.path.join(D, "qc_numbers_r4.json"), "w") as fh:
        json.dump(out, fh, ensure_ascii=False, indent=1)
