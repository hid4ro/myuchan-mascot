#!/usr/bin/env python
"""Spot r5 takes QC (streaming, low-memory): sheets + numeric measures.
Same metrics as qc_spot.py: color vs original, gold-eye counts, start/end MAD,
effective fps, bbox stability. Frames are processed one at a time from disk.
"""
import json, math, os
import numpy as np
from PIL import Image

BASE = os.path.expanduser("~/workspace/mascot-apk/spot_anim")
ORIG_MEAN_RGB = (182.1, 163.4, 193.2)

def frame_files(d):
    return sorted(f for f in os.listdir(d) if f.startswith("f") and f.endswith(".png"))

def load(d, fn):
    return np.asarray(Image.open(os.path.join(d, fn)).convert("RGB")).astype(np.float32)

def char_mask(img):
    mx = img.max(axis=2); mn = img.min(axis=2)
    return (mx < 245) | ((mx - mn) > 18)

def gold_count(img):
    r, g, b = img[:, :, 0], img[:, :, 1], img[:, :, 2]
    m = (r > 140) & (g > 80) & (g < 205) & (b < 105) & ((r - b) > 70)
    return int(m.sum())

def bbox(img):
    m = char_mask(img)
    ys, xs = np.where(m)
    return [int(xs.min()), int(ys.min()), int(xs.max()), int(ys.max())]

def analyze(d, files):
    n = len(files)
    res = {"frames": n}
    means, sats = [], []
    golds = []
    first_gray = None; last_gray = None
    small = []
    bb = {}
    for i, fn in enumerate(files):
        img = load(d, fn)
        if i % 10 == 0:
            m = char_mask(img)
            px = img[m]
            means.append(px.mean(axis=0))
            mx = px.max(axis=1); mn = px.min(axis=1)
            sats.append(float(((mx - mn) / np.maximum(mx, 1)).mean()))
        golds.append(gold_count(img))
        g = img.mean(axis=2)
        if i == 0: first_gray = g
        if i == n - 1: last_gray = g
        if i in (0, n // 2, n - 1): bb[i] = bbox(img)
        im = Image.fromarray(img.astype(np.uint8)).convert("L").resize((96, 96))
        small.append(np.asarray(im).astype(np.float32))
        del img
    means = np.array(means)
    mean_rgb = means.mean(axis=0)
    res["mean_rgb"] = [round(float(x), 1) for x in mean_rgb]
    res["color_dist_vs_orig"] = round(float(np.linalg.norm(mean_rgb - np.array(ORIG_MEAN_RGB))), 1)
    res["mean_saturation"] = round(float(np.mean(sats)), 3)
    res["sat_range"] = [round(float(np.min(sats)), 3), round(float(np.max(sats)), 3)]
    base = golds[0]
    low_runs = []; run = None
    for i, gv in enumerate(golds):
        if base > 0 and gv < 0.25 * base:
            if run is None: run = [i + 1, i + 1]
            else: run[1] = i + 1
        else:
            if run: low_runs.append(run); run = None
    if run: low_runs.append(run)
    res["gold_f001"] = base
    res["gold_last"] = golds[-1]
    res["gold_low_runs(<25%)"] = low_runs
    res["gold_min"] = int(min(golds))
    diff = np.abs(first_gray - last_gray)
    res["start_end_MAD"] = round(float(diff.mean()), 2)
    res["start_end_diff>30_pct"] = round(float((diff > 30).mean() * 100), 2)
    def eff_fps(seq, total_s):
        poses = 1; longest = 1; cur = 1
        for i in range(1, len(seq)):
            mad = float(np.abs(seq[i] - seq[i - 1]).mean())
            if mad < 1.0:
                cur += 1; longest = max(longest, cur)
            else:
                poses += 1; cur = 1
        return poses / total_s, longest
    total_s = n / 24.0
    ef, lh = eff_fps(small, total_s)
    res["eff_fps_raw"] = round(ef, 2)
    res["longest_hold_frames_raw"] = lh
    ef12, _ = eff_fps(small[::2], total_s)
    res["eff_fps_12fps_sim"] = round(ef12, 2)
    res["bbox_f001"] = bb[0]
    res["bbox_mid"] = bb[n // 2]
    res["bbox_last"] = bb[n - 1]
    return res, golds

def make_sheets(d, files, tag):
    n = len(files)
    idx = list(range(0, n, 2))
    tw = 160; cols = 10; rows = math.ceil(len(idx) / cols)
    sheet = Image.new("RGB", (cols * tw, rows * tw), (255, 255, 255))
    for k, i in enumerate(idx):
        im = Image.open(os.path.join(d, files[i])).convert("RGB").resize((tw, tw))
        sheet.paste(im, ((k % cols) * tw, (k // cols) * tw))
    sheet.save(os.path.join(BASE, f"qc_sheet_all_{tag}.png"))
    idx = list(range(0, n, 4))
    cw, ch = 470, 500; tw2 = 188
    cols2 = 10; rows2 = math.ceil(len(idx) / cols2)
    th2 = int(tw2 * ch / cw)
    sheet2 = Image.new("RGB", (cols2 * tw2, rows2 * th2), (255, 255, 255))
    for k, i in enumerate(idx):
        im = Image.open(os.path.join(d, files[i])).convert("RGB").crop((245, 60, 245 + cw, 60 + ch)).resize((tw2, th2))
        sheet2.paste(im, ((k % cols2) * tw2, (k // cols2) * th2))
    sheet2.save(os.path.join(BASE, f"qc_sheet_face_{tag}.png"))
    orig = Image.open(os.path.expanduser("~/workspace/mascot-apk/animation_assets/mascot_noear_padded.png")).convert("RGB").resize((320, 320))
    comp = Image.new("RGB", (320 * 4, 320), (255, 255, 255))
    comp.paste(orig, (0, 0))
    for j, i in enumerate([0, n // 2, n - 1]):
        im = Image.open(os.path.join(d, files[i])).convert("RGB").resize((320, 320))
        comp.paste(im, (320 * (j + 1), 0))
    comp.save(os.path.join(BASE, f"qc_compare_{tag}.png"))
    def face(im):
        return im.resize((960, 960)).crop((245, 60, 715, 560)).resize((282, 300))
    comp2 = Image.new("RGB", (282 * 4, 300), (255, 255, 255))
    comp2.paste(face(orig), (0, 0))
    for j, i in enumerate([0, n // 2, n - 1]):
        im = Image.open(os.path.join(d, files[i])).convert("RGB")
        comp2.paste(face(im), (282 * (j + 1), 0))
    comp2.save(os.path.join(BASE, f"qc_facecmp_{tag}.png"))

if __name__ == "__main__":
    out = {}; golds_all = {}
    for tag in ["r5_take1", "r5_take2"]:
        d = os.path.join(BASE, f"{tag}_frames")
        files = frame_files(d)
        res, golds = analyze(d, files)
        golds_all[tag] = golds
        make_sheets(d, files, tag)
        out[tag] = res
        print(tag, json.dumps(res, ensure_ascii=False, indent=1), flush=True)
    with open(os.path.join(BASE, "qc_numbers_r5.json"), "w") as fh:
        json.dump(out, fh, ensure_ascii=False, indent=1)
    with open(os.path.join(BASE, "qc_gold_r5.json"), "w") as fh:
        json.dump(golds_all, fh, ensure_ascii=False)
