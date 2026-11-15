#!/usr/bin/env python
"""Spot pose takes QC: sheets + numeric measures, following past workflow.
- color stats vs original (mask = non-white pixels)
- golden-eye pixel count per frame (blink detection)
- start/end MAD, effective fps (MAD method, raw + 12fps sim)
- character bbox stability
"""
import json, math, os, sys
import numpy as np
from PIL import Image

ORIG_MEAN_RGB = (182.1, 163.4, 193.2)  # mascot_noear_padded.png, r3 report
ORIG_SAT = 0.186

def load_frames(d):
    files = sorted(f for f in os.listdir(d) if f.startswith("f") and f.endswith(".png"))
    return [np.asarray(Image.open(os.path.join(d, f)).convert("RGB")).astype(np.float32) for f in files], files

def char_mask(img):
    # background is near-white; character = pixels notably darker or saturated
    mx = img.max(axis=2); mn = img.min(axis=2)
    return (mx < 245) | ((mx - mn) > 18)

def gold_count(img):
    r, g, b = img[:, :, 0], img[:, :, 1], img[:, :, 2]
    m = (r > 140) & (g > 80) & (g < 205) & (b < 105) & ((r - b) > 70)
    return int(m.sum())

def analyze(d):
    frames, files = load_frames(d)
    n = len(frames)
    res = {"frames": n}
    # color stats on every 10th frame
    means, sats = [], []
    for i in range(0, n, 10):
        img = frames[i]; m = char_mask(img)
        px = img[m]
        means.append(px.mean(axis=0))
        # saturation approx: (max-min)/max per pixel, averaged
        mx = px.max(axis=1); mn = px.min(axis=1)
        sats.append(float(((mx - mn) / np.maximum(mx, 1)).mean()))
    means = np.array(means)
    mean_rgb = means.mean(axis=0)
    dist = float(np.linalg.norm(mean_rgb - np.array(ORIG_MEAN_RGB)))
    res["mean_rgb"] = [round(float(x), 1) for x in mean_rgb]
    res["color_dist_vs_orig"] = round(dist, 1)
    res["mean_saturation"] = round(float(np.mean(sats)), 3)
    res["sat_range"] = [round(float(np.min(sats)), 3), round(float(np.max(sats)), 3)]
    # gold counts (blinks)
    golds = [gold_count(f) for f in frames]
    base = golds[0]
    low_runs = []
    run = None
    for i, gv in enumerate(golds):
        if base > 0 and gv < 0.25 * base:
            if run is None: run = [i + 1, i + 1]
            else: run[1] = i + 1
        else:
            if run: low_runs.append(run); run = None
    if run: low_runs.append(run)
    res["gold_f001"] = base
    res["gold_low_runs(<25%)"] = low_runs
    res["gold_min"] = int(min(golds))
    # start/end MAD
    a = frames[0].mean(axis=2); b = frames[-1].mean(axis=2)
    diff = np.abs(a - b)
    res["start_end_MAD"] = round(float(diff.mean()), 2)
    res["start_end_diff>30_pct"] = round(float((diff > 30).mean() * 100), 2)
    # effective fps: 96x96 gray, consecutive MAD, merge MAD<1.0 holds
    small = []
    for f in frames:
        im = Image.fromarray(f.astype(np.uint8)).convert("L").resize((96, 96))
        small.append(np.asarray(im).astype(np.float32))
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
    ef12, lh12 = eff_fps(small[::2], total_s)
    res["eff_fps_12fps_sim"] = round(ef12, 2)
    res["longest_hold_frames_12sim"] = lh12
    # bbox stability (first, mid, last)
    def bbox(img):
        m = char_mask(img)
        ys, xs = np.where(m)
        return [int(xs.min()), int(ys.min()), int(xs.max()), int(ys.max())]
    res["bbox_f001"] = bbox(frames[0])
    res["bbox_f120"] = bbox(frames[n // 2])
    res["bbox_f240"] = bbox(frames[-1])
    return res, frames

def make_sheets(d, frames, tag):
    n = len(frames)
    # all-frames sheet: every 2nd frame
    idx = list(range(0, n, 2))
    tw = 160; cols = 10; rows = math.ceil(len(idx) / cols)
    sheet = Image.new("RGB", (cols * tw, rows * tw), (255, 255, 255))
    for k, i in enumerate(idx):
        im = Image.fromarray(frames[i].astype(np.uint8)).resize((tw, tw))
        sheet.paste(im, ((k % cols) * tw, (k // cols) * tw))
    sheet.save(os.path.join(d, "..", f"qc_sheet_all_r3_{tag}.png"))
    # face sheet: crop top-center region, every 4th frame
    idx = list(range(0, n, 4))
    cw, ch = 720, 540  # wide crop to cover front + profile face positions
    tw2 = 188
    cols2 = 10; rows2 = math.ceil(len(idx) / cols2)
    sheet2 = Image.new("RGB", (cols2 * tw2, rows2 * int(tw2 * ch / cw)), (255, 255, 255))
    th2 = int(tw2 * ch / cw)
    for k, i in enumerate(idx):
        im = Image.fromarray(frames[i].astype(np.uint8)).crop((100, 40, 100 + cw, 40 + ch)).resize((tw2, th2))
        sheet2.paste(im, ((k % cols2) * tw2, (k // cols2) * th2))
    sheet2.save(os.path.join(d, "..", f"qc_sheet_face_r3_{tag}.png"))
    # endpose compare: orig / f001 / f120 / f240
    orig = Image.open(os.path.expanduser("~/workspace/mascot-apk/animation_assets/mascot_noear_padded.png")).convert("RGB").resize((320, 320))
    comp = Image.new("RGB", (320 * 4, 320), (255, 255, 255))
    comp.paste(orig, (0, 0))
    for j, i in enumerate([0, n // 2, n - 1]):
        comp.paste(Image.fromarray(frames[i].astype(np.uint8)).resize((320, 320)), (320 * (j + 1), 0))
    comp.save(os.path.join(d, "..", f"qc_compare_r3_{tag}.png"))


def extra_sheets(frames, tag):
    import os
    from PIL import Image
    import numpy as np
    D = os.path.expanduser("~/workspace/mascot-apk/spot_anim")
    n = len(frames)
    kf = Image.open(os.path.join(D, "r3_keyframe_a2.png")).convert("RGB").resize((320, 320))
    # find pose frame: use middle frame f{n//2}
    comp = Image.new("RGB", (320 * 3, 320), (255, 255, 255))
    comp.paste(kf, (0, 0))
    comp.paste(Image.fromarray(frames[n // 2].astype(np.uint8)).resize((320, 320)), (320, 0))
    comp.paste(Image.fromarray(frames[int(n * 0.62)].astype(np.uint8)).resize((320, 320)), (640, 0))
    comp.save(os.path.join(D, f"qc_keyframe_r3_{tag}.png"))
    # leg zooms: pose frames lower-right quadrant
    for label, i in [("posemid", n // 2), ("poselate", int(n * 0.62))]:
        im = Image.fromarray(frames[i].astype(np.uint8)).crop((430, 430, 960, 960)).resize((424, 424))
        im.save(os.path.join(D, f"qc_zoom_r3_{tag}_leg_{label}.png"))
    # end zoom: face region of last frame and first frame
    for label, i in [("first", 0), ("end", n - 1)]:
        im = Image.fromarray(frames[i].astype(np.uint8)).crop((100, 40, 820, 580)).resize((480, 360))
        im.save(os.path.join(D, f"qc_zoom_r3_{tag}_face_{label}.png"))

_orig_main = __name__ == "__main__"
if __name__ == "__main__":
    out = {}
    import sys
    for tag in [sys.argv[1]]:
        d = os.path.expanduser(f"~/workspace/mascot-apk/spot_anim/r3_{tag}_frames")
        res, frames = analyze(d)
        make_sheets(d, frames, tag)
        extra_sheets(frames, tag)
        out[tag] = res
        print(tag, json.dumps(res, ensure_ascii=False, indent=1))
    with open(os.path.expanduser("~/workspace/mascot-apk/spot_anim/qc_numbers_r3_video.json"), "w") as fh:
        json.dump(out, fh, ensure_ascii=False, indent=1)
