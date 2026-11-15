#!/usr/bin/env python
"""r4 final composite QC: numbers + sheets.
Structure of finals (168f): opening idle 0-33 | crossfade 34-41 | pose 42-125 |
crossfade 126-133 | ending idle 134-167 (last frame = idle frame 0)."""
import json, math, os
import numpy as np
from PIL import Image

D = os.path.expanduser("~/workspace/mascot-apk/spot_anim")
AD = os.path.expanduser("~/workspace/mascot-apk/animation_assets")
ORIG_MEAN = np.array((182.1, 163.4, 193.2)); A2_MEAN = np.array((178.9, 162.4, 193.6))

def char_mask(img):
    mx = img.max(axis=2); mn = img.min(axis=2)
    return (mx < 245) | ((mx - mn) > 18)

def gold_count(img):
    r, g, b = img[:, :, 0], img[:, :, 1], img[:, :, 2]
    return int(((r > 140) & (g > 80) & (g < 205) & (b < 105) & ((r - b) > 70)).sum())

def load(d):
    files = sorted(f for f in os.listdir(d) if f.endswith(".png"))
    return [np.asarray(Image.open(os.path.join(d, f)).convert("RGB")).astype(np.float32) for f in files]

# idle frame0 on white (ground truth for start/end)
webp = Image.open(os.path.join(AD, "mascot_idle_transparent.webp")); webp.seek(0)
bg = Image.new("RGBA", (780, 779), (255, 255, 255, 255)); bg.alpha_composite(webp.convert("RGBA"))
IDLE0 = bg.convert("RGB")
IDLE0_ARR = np.asarray(IDLE0).astype(np.float32)
ORIG = Image.open(os.path.join(AD, "mascot_noear_padded.png")).convert("RGB")
A2 = Image.open(os.path.join(D, "r3_keyframe_a2.png")).convert("RGB")

def stats(frames, idxs):
    means, sats = [], []
    for i in idxs:
        f = frames[i]; m = char_mask(f); px = f[m]
        means.append(px.mean(axis=0))
        mx = px.max(axis=1); mn = px.min(axis=1)
        sats.append(float(((mx - mn) / np.maximum(mx, 1)).mean()))
    mrgb = np.array(means).mean(axis=0)
    return {"mean_rgb": [round(float(x), 1) for x in mrgb],
            "dist_vs_orig": round(float(np.linalg.norm(mrgb - ORIG_MEAN)), 1),
            "dist_vs_a2": round(float(np.linalg.norm(mrgb - A2_MEAN)), 1),
            "sat": round(float(np.mean(sats)), 3)}

def analyze(tag):
    frames = load(os.path.join(D, f"r4_{tag}_frames"))
    n = len(frames)
    golds = [gold_count(f) for f in frames]
    base = golds[0]; low = []; run = None
    for i, gv in enumerate(golds):
        if base > 0 and gv < 0.25 * base:
            if run is None: run = [i + 1, i + 1]
            else: run[1] = i + 1
        else:
            if run: low.append(run); run = None
    if run: low.append(run)
    res = {
        "frames": n,
        "mad_first_vs_idle0": round(float(np.abs(frames[0] - IDLE0_ARR).mean()), 3),
        "mad_last_vs_idle0": round(float(np.abs(frames[-1] - IDLE0_ARR).mean()), 3),
        "gold_first": base, "gold_last": golds[-1], "gold_low_runs(<25%)": low,
        "pose_zone_stats(42-125)": stats(frames, range(42, 126, 6)),
        "bookend_stats(0-33,134-167)": stats(frames, list(range(0, 34, 6)) + list(range(134, 168, 6))),
    }
    # all-frames sheet every 4th
    idx = list(range(0, n, 4)); tw = 156; cols = 11; rows = math.ceil(len(idx) / cols)
    sheet = Image.new("RGB", (cols * tw, rows * tw), (255, 255, 255))
    for k, i in enumerate(idx):
        sheet.paste(Image.fromarray(frames[i].astype(np.uint8)).resize((tw, tw)), ((k % cols) * tw, (k // cols) * tw))
    sheet.save(os.path.join(D, f"qc_sheet_all_r4_{tag}.png"))
    # ending compare: idle0 / first / last / orig(padded)
    comp = Image.new("RGB", (320 * 4, 320), (255, 255, 255))
    comp.paste(IDLE0.resize((320, 320)), (0, 0))
    comp.paste(Image.fromarray(frames[0].astype(np.uint8)).resize((320, 320)), (320, 0))
    comp.paste(Image.fromarray(frames[-1].astype(np.uint8)).resize((320, 320)), (640, 0))
    comp.paste(ORIG.resize((320, 320)), (960, 0))
    comp.save(os.path.join(D, f"qc_compare_r4_{tag}.png"))
    # ending face zoom: idle0 face vs last-frame face (upper-center region)
    def face(im): return im.crop((230, 0, 620, 330)).resize((468, 396))
    fz = Image.new("RGB", (468 * 3, 396), (255, 255, 255))
    fz.paste(face(IDLE0), (0, 0))
    fz.paste(face(Image.fromarray(frames[0].astype(np.uint8))), (468, 0))
    fz.paste(face(Image.fromarray(frames[-1].astype(np.uint8))), (936, 0))
    fz.save(os.path.join(D, f"qc_zoom_r4_{tag}_face_end.png"))
    # leg sheet: a2 legs + pose-zone samples (final indices 50, 70, 90, 110, 124)
    def leg(im): return im.crop((170, 400, 640, 779))
    strip = Image.new("RGB", (352 * 6, 284), (255, 255, 255))
    strip.paste(A2.crop((350, 830, 1250, 1600)).resize((352, 284)), (0, 0))
    for j, i in enumerate([50, 70, 90, 110, 124]):
        strip.paste(leg(Image.fromarray(frames[i].astype(np.uint8))).resize((352, 284)), (352 * (j + 1), 0))
    strip.save(os.path.join(D, f"qc_leg_r4_{tag}.png"))
    # pose identity sheet: a2 full + pose mid frames
    ps = Image.new("RGB", (320 * 4, 320), (255, 255, 255))
    ps.paste(A2.resize((320, 320)), (0, 0))
    for j, i in enumerate([50, 84, 118]):
        ps.paste(Image.fromarray(frames[i].astype(np.uint8)).resize((320, 320)), (320 * (j + 1), 0))
    ps.save(os.path.join(D, f"qc_pose_r4_{tag}.png"))
    print(tag, json.dumps(res, ensure_ascii=False, indent=1))
    return res

if __name__ == "__main__":
    out = {t: analyze(t) for t in ["take1", "take2"]}
    with open(os.path.join(D, "qc_numbers_r4.json"), "w") as fh:
        json.dump(out, fh, ensure_ascii=False, indent=1)
