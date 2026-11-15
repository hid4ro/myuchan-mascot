import os
import numpy as np
from PIL import Image

ASSETS = os.path.expanduser("~/workspace/mascot-apk/animation_assets")
SRC = os.path.join(ASSETS, "mascot_browser_transparent.webp")

im = Image.open(SRC)
n = im.n_frames
frames = []
for i in range(n):
    im.seek(i)
    frames.append(im.convert("RGBA").copy())
print(f"decoded {len(frames)} frames, size={frames[0].size}")

def to_pm(img):
    a = np.asarray(img).astype(np.float32)
    alpha = a[:, :, 3:4] / 255.0
    return a[:, :, :3] * alpha, a[:, :, 3]

def from_pm(pm_rgb, alpha):
    al = np.clip(alpha, 0, 255)
    a4 = (al / 255.0)[:, :, None]
    rgb = np.where(a4 > 1e-6, pm_rgb / np.maximum(a4, 1e-6), 0.0)
    out = np.dstack([np.clip(rgb, 0, 255), al]).astype(np.uint8)
    return Image.fromarray(out, "RGBA")

def midpoint(fa, fb):
    pm_a, a_a = to_pm(fa)
    pm_b, a_b = to_pm(fb)
    return from_pm(pm_a * 0.5 + pm_b * 0.5, a_a * 0.5 + a_b * 0.5)

def durations_for(total_ms, count):
    base = total_ms // count
    rem = total_ms - base * count
    durs = []
    for j in range(count):
        d = base + (1 if (j + 1) * rem // count > j * rem // count else 0)
        durs.append(d)
    assert sum(durs) == total_ms
    return durs

# ---- candidate 1: 2x interpolation, same total duration ----
seq = []
for i in range(n):
    seq.append(frames[i])
    seq.append(midpoint(frames[i], frames[(i + 1) % n]))
durs = durations_for(19671, len(seq))
out1 = os.path.join(ASSETS, "mascot_browser_smooth_candidate.webp")
seq[0].save(out1, format="WEBP", save_all=True, append_images=seq[1:],
            duration=durs, loop=0, quality=80, method=4)
print(f"smooth candidate: {len(seq)} frames -> {out1} ({os.path.getsize(out1)} bytes)")

# ---- candidate 2: 2x speed, same frames ----
durs2 = durations_for(19671 // 2, n)
out2 = os.path.join(ASSETS, "mascot_browser_2x_candidate.webp")
frames[0].save(out2, format="WEBP", save_all=True, append_images=frames[1:],
               duration=durs2, loop=0, quality=80, method=4)
print(f"2x candidate: {n} frames -> {out2} ({os.path.getsize(out2)} bytes)")
