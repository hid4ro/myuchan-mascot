"""QC + white-residue scan for mascot_idle_tailsway_remake_transparent.webp.

- structure: frames, per-frame duration (PIL frame info), canvas
- effective fps: 96x96 gray MAD, MAD<1.0 = hold (same yardstick as
  browser_fps_work / qc_take.py), full ping-pong + forward half
- seam MADs, consecutive MAD stats, color (opaque RGB mean / saturation)
- head-region sliver scan: scan_wedges.py core (minc>=240 & alpha>150,
  y<580, components >=12px) with flatness / neutrality / ring stats
- lower-body concavity blob scan: defringe_r3.py detect_seed (classes A/B,
  y>=440) over all frames, detection only
"""
import importlib.util
import json
import os
import sys

import numpy as np
from PIL import Image
from scipy import ndimage

RT = os.path.expanduser("~/workspace/mascot-apk/remake_tailsway")
WEBP = os.path.join(RT, "mascot_idle_tailsway_remake_transparent.webp")
DARK = (43, 42, 49)

spec = importlib.util.spec_from_file_location(
    "defringe_r3",
    os.path.expanduser("~/workspace/mascot-apk/browser_redraw_work/defringe_r3.py"))
defr = importlib.util.module_from_spec(spec)
sys.argv = ["defringe_r3.py", "detect-only", "detect-only"]
spec.loader.exec_module(defr)

im = Image.open(WEBP)
n = im.n_frames
frames, durations = [], []
for i in range(n):
    im.seek(i)
    durations.append(im.info.get("duration"))
    frames.append(im.convert("RGBA"))
print(f"frames={n} size={frames[0].size} durations(set)={sorted(set(durations))}")

# ---------- effective fps (dark-bg composite, 96x96 gray MAD) ----------
small = []
for fr in frames:
    bg = Image.new("RGBA", fr.size, DARK + (255,))
    bg.alpha_composite(fr)
    small.append(np.asarray(bg.convert("RGB").resize((96, 96), Image.BILINEAR).convert("L"),
                            dtype=np.float32))


def eff_fps(idxs, total_s):
    d = np.array([float(np.mean(np.abs(small[idxs[k]] - small[idxs[k - 1]])))
                  for k in range(1, len(idxs))])
    runs, cur = [], 1
    for v in d:
        if v < 1.0:
            cur += 1
        else:
            runs.append(cur)
            cur = 1
    runs.append(cur)
    return {"poses": len(runs), "eff_fps": round(len(runs) / total_s, 2),
            "mad_median": round(float(np.median(d)), 3),
            "mad_max": round(float(d.max()), 3),
            "hold_pairs": int((d < 1.0).sum()), "pairs": len(d),
            "max_hold_frames": int(max(runs))}


full = eff_fps(list(range(n)), n * 0.083)
fwd = eff_fps(list(range(120)), 120 * 0.083)
print("EFF full ping-pong:", json.dumps(full))
print("EFF forward 120f  :", json.dumps(fwd))

# ---------- seam / step MADs on RGBA float ----------
def mad_rgba(i, j):
    a = np.asarray(frames[i]).astype(np.float32)
    b = np.asarray(frames[j]).astype(np.float32)
    return round(float(np.mean(np.abs(a - b))), 3)

print(f"seam MADs: f237-f0={mad_rgba(237, 0)} f237-f1={mad_rgba(237, 1)} "
      f"f119-f120={mad_rgba(119, 120)}")

# ---------- color ----------
def color_stats(fr):
    a = np.asarray(fr).astype(np.float32)
    m = a[:, :, 3] > 250
    px = a[:, :, :3][m]
    mx, mn = px.max(axis=1), px.min(axis=1)
    sat = float(np.where(mx > 0, (mx - mn) / np.maximum(mx, 1), 0).mean())
    return [round(float(v), 1) for v in px.mean(axis=0)], round(sat, 3), int(m.sum())

for idx in (0, 60, 119, 180):
    print(f"color f{idx}: RGBmean/sat/px = {color_stats(frames[idx])}")

# ---------- head-region sliver scan (scan_wedges core) ----------
HEAD_Y = 580
MIN_COMP = 12
head_hits = []
for fi, fr in enumerate(frames):
    a = np.asarray(fr)
    alpha = a[:, :, 3].astype(int)
    minc = a[:, :, :3].min(axis=2)
    white = (minc >= 240) & (alpha > 150)
    white[HEAD_Y:] = False
    if not white.any():
        continue
    lab, nc = ndimage.label(white)
    for i, sl in enumerate(ndimage.find_objects(lab), start=1):
        comp = lab[sl] == i
        size = int(comp.sum())
        if size < MIN_COMP:
            continue
        rgb = a[sl][:, :, :3][comp].astype(float)
        mean, std = rgb.mean(axis=0), rgb.std(axis=0)
        head_hits.append({"frame": fi, "size": size,
                          "bbox": [int(sl[1].start), int(sl[0].start),
                                   int(sl[1].stop), int(sl[0].stop)],
                          "rgb_mean": [round(float(v), 1) for v in mean],
                          "rgb_std_max": round(float(std.max()), 1)})
print(f"HEAD sliver candidates (minc>=240,a>150,y<580,>=12px): {len(head_hits)}")
for h in head_hits:
    print("  ", json.dumps(h))

# ---------- lower-body concavity blob scan (defringe detect, no fix) ----------
seed_hits = []
for fi, fr in enumerate(frames):
    a = np.asarray(fr)
    seed = defr.detect_seed(a)
    if seed.any():
        ys, xs = np.where(seed)
        seed_hits.append({"frame": fi, "seed_px": int(seed.sum()),
                          "bbox": [int(xs.min()), int(ys.min()),
                                   int(xs.max()) + 1, int(ys.max()) + 1]})
print(f"LOWER-BODY defringe seeds: {len(seed_hits)} frames")
for h in seed_hits:
    print("  ", json.dumps(h))

json.dump({"eff_full": full, "eff_forward": fwd, "head_hits": head_hits,
           "seed_hits": seed_hits},
          open(os.path.join(RT, "qc_tailsway_remake_scan.json"), "w"), indent=1)
print("scan json saved")
