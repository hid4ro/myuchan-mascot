import json, sys
import numpy as np
from PIL import Image

sys.path.insert(0, "/home/hatch/workspace/mascot-apk/browser_redraw_work/colorfix")
from measure_lib import char_stats, src_mask, fit_background, video_mask

FRAMES = sys.argv[1]           # frames dir
OUT = sys.argv[2]              # json out
SRC = "/home/hatch/workspace/mascot-apk/animation_assets/mascot_noear_padded.png"

# --- source baseline with same lib ---
src = np.asarray(Image.open(SRC).convert("RGB"))
sm = src_mask(src)
base = char_stats(src[sm].astype(float))
print("SOURCE baseline:", json.dumps(base))

def load(i):
    return np.asarray(Image.open(f"{FRAMES}/f{i:04d}.png").convert("RGB"))

# --- color stats every 10 frames ---
stats = []
for i in range(1, 241, 10):
    fr = load(i)
    bg = fit_background(fr)
    m = video_mask(fr, bg)
    st = char_stats(fr[m].astype(float))
    st["frame"] = i
    stats.append(st)
    print(i, st["mean_rgb"], st["mean_hsv"])

# --- gold pixel tracking (same method as measure_t2) ---
import colorsys
def hsv_arr(a):
    a = a / 255.0
    r, g, b = a[..., 0], a[..., 1], a[..., 2]
    mx = a.max(-1); mn = a.min(-1); d = mx - mn
    h = np.zeros_like(mx)
    m = (mx == r) & (d > 0); h[m] = ((g - b)[m] / d[m]) % 6
    m = (mx == g) & (d > 0); h[m] = (b - r)[m] / d[m] + 2
    m = (mx == b) & (d > 0); h[m] = (r - g)[m] / d[m] + 4
    return h * 60.0, np.where(mx > 0, d / np.maximum(mx, 1e-9), 0), mx

gold_counts = []
for i in range(1, 241):
    fr = load(i).astype(float)
    H, W, _ = fr.shape
    face = fr[int(H*0.38):int(H*0.62), int(W*0.28):int(W*0.72)]
    h, s, v = hsv_arr(face)
    gold = (h > 18) & (h < 55) & (s > 0.45) & (v > 0.35)
    gold_counts.append(int(gold.sum()))

g0 = gold_counts[0]
low_runs = []
run = None
for idx, c in enumerate(gold_counts):
    low = c < g0 * 0.25
    if low and run is None:
        run = [idx + 1, idx + 1]
    elif low:
        run[1] = idx + 1
    elif run:
        low_runs.append(tuple(run)); run = None
if run: low_runs.append(tuple(run))
print("gold f001:", g0, "min:", min(gold_counts))
print("gold low runs (<25% of f001):", low_runs)

# --- start/end diff ---
a = load(1).astype(float); b = load(240).astype(float)
diff = np.abs(a - b)
print("start/end mean abs diff:", round(float(diff.mean()), 2),
      "frac>30:", round(float((diff > 30).mean()), 4))

json.dump({"source": base, "stats": stats, "gold_counts": gold_counts,
           "gold_low_runs": low_runs,
           "start_end": {"mean_abs_diff": round(float(diff.mean()), 2),
                         "frac_gt30": round(float((diff > 30).mean()), 4)}},
          open(OUT, "w"), ensure_ascii=False, indent=1)
print("saved", OUT)
