"""Independent QC for mascot_spot_transparent.webp (r5 take1 transparency).

Fresh-decode checks (frame count / ping-pong symmetry / corners / margins),
detached-component & ground-shadow scan, white-fringe measurement on dark
composite (with mascot_visit_r5 as reference), effective fps of the masters,
and dark-background + face sheets for visual inspection.
"""
import os, json
import numpy as np
from PIL import Image
from scipy import ndimage

ASSETS = os.path.expanduser("~/workspace/mascot-apk/animation_assets")
OUT = os.path.expanduser("~/workspace/mascot-apk/spot_anim")
DARK = (43, 42, 49)
NAME = "mascot_spot_transparent.webp"
MASTERS = 120


def bbox_alpha(a, thr=10):
    ys, xs = np.where(a > thr)
    if len(xs) == 0:
        return None
    return (int(xs.min()), int(ys.min()), int(xs.max()) + 1, int(ys.max()) + 1)


def load_webp(path):
    dec = Image.open(path)
    frames = []
    for i in range(dec.n_frames):
        dec.seek(i)
        frames.append(dec.convert("RGBA"))
    return frames


frames = load_webp(os.path.join(ASSETS, NAME))
n = len(frames)
res = {"file": NAME, "bytes": os.path.getsize(os.path.join(ASSETS, NAME)),
       "n_frames": n, "expected_frames": 2 * MASTERS - 2,
       "frames_ok": n == 2 * MASTERS - 2, "size": list(frames[0].size)}

ratios, corners_ok, margins = [], True, [780, 779, 780, 779]
for fr in frames:
    a = np.asarray(fr)[:, :, 3]
    ratios.append(float((a > 10).mean()))
    if a[0, 0] or a[0, -1] or a[-1, 0] or a[-1, -1]:
        corners_ok = False
    b = bbox_alpha(a)
    margins[0] = min(margins[0], b[0]); margins[1] = min(margins[1], b[1])
    margins[2] = min(margins[2], 780 - b[2]); margins[3] = min(margins[3], 779 - b[3])
res["opaque_ratio_min"] = round(min(ratios), 4)
res["opaque_ratio_max"] = round(max(ratios), 4)
res["corners_transparent"] = corners_ok
res["frame0_bbox"] = bbox_alpha(np.asarray(frames[0])[:, :, 3])
res["min_margins_LTRB"] = margins

pp = {}
for j in (0, (MASTERS - 2) // 2, MASTERS - 3):
    x = np.asarray(frames[MASTERS + j]).astype(int)
    y = np.asarray(frames[MASTERS - 2 - j]).astype(int)
    pp[f"j{j}"] = round(float(np.abs(x - y).mean()), 3)
res["pingpong_pair_meanabsdiff"] = pp

masters = frames[:MASTERS]

# --- detached components / ground-shadow scan on masters ---
STRUCT = np.ones((3, 3), dtype=int)
detached = []
for i, fr in enumerate(masters):
    a = np.asarray(fr)[:, :, 3]
    mask = a > 10
    lab, nc = ndimage.label(mask, structure=STRUCT)
    if nc <= 1:
        continue
    sizes = ndimage.sum(mask, lab, range(1, nc + 1))
    main = int(np.argmax(sizes)) + 1
    for comp in range(1, nc + 1):
        if comp == main:
            continue
        cm = lab == comp
        ys, xs = np.where(cm)
        detached.append({"frame": i, "px": int(cmask.sum()) if False else int(cm.sum()),
                         "bbox": [int(xs.min()), int(ys.min()), int(xs.max()) + 1, int(ys.max()) + 1],
                         "alpha_mean": round(float(a[cm].mean()), 1)})
res["detached_components"] = detached

# alpha mass in the bottom 40px band below the frame-0 bbox bottom (shadow zone)
b0 = res["frame0_bbox"]
shadow_band = []
for i, fr in enumerate(masters):
    a = np.asarray(fr)[:, :, 3]
    band = a[b0[3]:, :]
    shadow_band.append(float((band > 10).mean()))
res["below_bbox_alpha_frac_max"] = round(max(shadow_band), 4)

# --- white fringe on dark composite: edge pixels (10<alpha<250) near-white ---
def fringe(fr):
    arr = np.asarray(fr).astype(int)
    a = arr[:, :, 3]
    edge = (a > 10) & (a < 250)
    if edge.sum() == 0:
        return 0.0, 0
    rgb = arr[:, :, :3][edge]
    nw = float(((rgb[:, 0] > 245) & (rgb[:, 1] > 245) & (rgb[:, 2] > 245)).mean())
    return round(nw, 4), int(edge.sum())

res["fringe_f0"] = fringe(masters[0])
res["fringe_mid"] = fringe(masters[60])
ref = load_webp(os.path.join(ASSETS, "mascot_visit_r5_transparent.webp"))
res["fringe_ref_visit_r5_f0"] = fringe(ref[0])

# --- effective fps of masters (96x96 gray, MAD<1.0 hold method, 83ms/frame) ---
small = []
for fr in masters:
    g = fr.convert("L").resize((96, 96))
    small.append(np.asarray(g).astype(np.float32))
total_s = MASTERS * 0.083
poses, longest, cur = 1, 1, 1
for i in range(1, len(small)):
    if float(np.abs(small[i] - small[i - 1]).mean()) < 1.0:
        cur += 1; longest = max(longest, cur)
    else:
        poses += 1; cur = 1
res["eff_fps_masters"] = round(poses / total_s, 2)
res["longest_hold_frames"] = longest
res["nominal_fps"] = round(1000 / 83, 2)
res["loop_duration_s"] = round(n * 0.083, 2)

# start/end identity of masters (should both be default pose)
d = np.abs(small[0] - small[-1])
res["master_start_end_MAD_96"] = round(float(d.mean()), 2)

print(json.dumps(res, indent=2), flush=True)
with open(os.path.join(OUT, "qc_spot_transparency_numbers.json"), "w") as f:
    json.dump(res, f, indent=2)

# --- dark-bg sheet: 9 sampled masters on dark, 3x3 ---
idx = [0, 15, 30, 45, 60, 75, 90, 105, 119]
cell = 390
sheet = Image.new("RGB", (cell * 3, cell * 3), DARK)
for k, i in enumerate(idx):
    bg = Image.new("RGBA", masters[i].size, DARK + (255,))
    bg.alpha_composite(masters[i])
    thumb = bg.convert("RGB").resize((cell, int(cell * 779 / 780)))
    sheet.paste(thumb, ((k % 3) * cell, (k // 3) * cell))
sheet.save(os.path.join(OUT, "qc_spot_transparency_dark_sheet.png"))
print("sheet saved", flush=True)

# --- face comparison: spot f0 vs canonical idle f0 (dark bg, face crop) ---
idle = load_webp(os.path.join(ASSETS, "mascot_idle_transparent.webp"))[0]
def face_on_dark(fr):
    bg = Image.new("RGBA", fr.size, DARK + (255,))
    bg.alpha_composite(fr)
    return bg.convert("RGB").crop((130, 0, 670, 420)).resize((540, 420))
comp = Image.new("RGB", (1080, 420), DARK)
comp.paste(face_on_dark(masters[0]), (0, 0))
comp.paste(face_on_dark(idle), (540, 0))
comp.save(os.path.join(OUT, "qc_spot_transparency_face_cmp.png"))
print("face cmp saved", flush=True)
print("QC SCRIPT DONE")
