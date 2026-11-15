import sys, json, subprocess, os
import numpy as np
from PIL import Image

mp4 = sys.argv[1]
workdir = sys.argv[2]
os.makedirs(workdir, exist_ok=True)

# decode all frames
subprocess.run(["ffmpeg", "-y", "-v", "error", "-i", mp4,
                os.path.join(workdir, "f%04d.png")], check=True)
files = sorted(f for f in os.listdir(workdir) if f.startswith("f") and f.endswith(".png"))
frames = [Image.open(os.path.join(workdir, f)).convert("RGB") for f in files]
n = len(frames)
fps = 24.0
total_s = n / fps
print(f"frames={n} size={frames[0].size} total_s={total_s:.2f}")

# --- effective fps: same method as browser_fps_work/measure.py ---
small = [np.asarray(f.resize((96, 96), Image.BILINEAR).convert("L"), dtype=np.float32) for f in frames]
diffs = np.array([float(np.mean(np.abs(small[i] - small[i-1]))) for i in range(1, n)])
THRESH = 1.0
runs = []
cur = 1
for d in diffs:
    if d < THRESH:
        cur += 1
    else:
        runs.append(cur); cur = 1
runs.append(cur)
runs = np.array(runs)
eff_fps = len(runs) / total_s
print(f"near-hold pairs (MAD<1.0): {int(np.sum(diffs < THRESH))} / {n-1}")
print(f"diff stats: min={diffs.min():.3f} median={np.median(diffs):.3f} max={diffs.max():.3f}")
print(f"hold runs: max={runs.max()} mean={runs.mean():.2f}; runs>=3: {int(np.sum(runs>=3))}")
print(f"distinct poses: {len(runs)} -> EFFECTIVE FPS = {eff_fps:.2f}")

# longest near-still stretch in seconds
print(f"longest hold: {runs.max()/fps:.2f}s")

# --- start/end frame difference ---
se = float(np.mean(np.abs(small[0] - small[-1])))
print(f"start/end MAD (96x96 gray): {se:.3f}")

# --- color: character pixels (non near-white) mean RGB + saturation ---
def char_stats(im):
    a = np.asarray(im).astype(np.float32)
    mask = a.sum(axis=2) < 720  # exclude near-white background
    px = a[mask]
    mean_rgb = px.mean(axis=0)
    mx = px.max(axis=1); mn = px.min(axis=1)
    sat = np.where(mx > 0, (mx - mn) / np.maximum(mx, 1), 0)
    return mean_rgb, float(sat.mean()), int(mask.sum())

src = Image.open("/home/hatch/workspace/mascot-apk/animation_assets/mascot_noear_padded.png").convert("RGB")
s_rgb, s_sat, s_n = char_stats(src)
print(f"source art: meanRGB={s_rgb.round(1)} sat={s_sat:.3f} charpx={s_n}")
for idx in [0, n//3, n//2, 2*n//3, n-1]:
    rgb, sat, cnt = char_stats(frames[idx])
    dist = float(np.linalg.norm(rgb - s_rgb))
    print(f"frame {idx}: meanRGB={rgb.round(1)} sat={sat:.3f} color_dist={dist:.1f}")

# --- frame sheet: every 10th frame, grid 6x4 ---
sheet_frames = list(range(0, n, 10))
cols = 6
rows = (len(sheet_frames) + cols - 1) // cols
tw, th = 320, 320
sheet = Image.new("RGB", (cols*tw, rows*th), "white")
for k, idx in enumerate(sheet_frames):
    sheet.paste(frames[idx].resize((tw, th)), ((k % cols)*tw, (k // cols)*th))
sheet.save(os.path.join(workdir, "sheet.png"))
print("sheet saved:", os.path.join(workdir, "sheet.png"))

# face crops at several timestamps for blink/cheek check
for idx in [0, n//4, n//2, 3*n//4, n-1]:
    w, h = frames[idx].size
    crop = frames[idx].crop((int(w*0.22), int(h*0.18), int(w*0.78), int(h*0.62)))
    crop = crop.resize((crop.width*1, crop.height*1))
    crop.save(os.path.join(workdir, f"face_{idx:04d}.png"))
print("face crops saved")

json.dump({"eff_fps": float(eff_fps), "poses": int(len(runs)),
           "median_diff": float(np.median(diffs)), "max_hold_frames": int(runs.max()),
           "start_end_mad": se},
          open(os.path.join(workdir, "qc_numbers.json"), "w"), indent=1)
