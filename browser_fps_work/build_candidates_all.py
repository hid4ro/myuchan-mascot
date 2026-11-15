import os, sys
import numpy as np
from PIL import Image
from collections import Counter

ASSETS = os.path.expanduser("~/workspace/mascot-apk/animation_assets")
TARGETS = [
    "mascot_normal1_transparent.webp",
    "mascot_departure_transparent.webp",
    "mascot_idle_transparent.webp",
    "mascot_transfer_transparent.webp",
    "mascot_battery_transparent.webp",
    "mascot_normal2_transparent.webp",
    "mascot_idle_tailsway_transparent.webp",
    "mascot_idle_paw_transparent.webp",
]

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
    return [base + (1 if (j + 1) * rem // count > j * rem // count else 0) for j in range(count)]

for fn in TARGETS:
    src = os.path.join(ASSETS, fn)
    im = Image.open(src)
    n = im.n_frames
    frames, durs = [], []
    for i in range(n):
        im.seek(i)
        frames.append(im.convert("RGBA").copy())
        durs.append(im.info.get('duration', 0))
    modal = Counter(d for d in durs if d > 0).most_common(1)[0][0]
    total = sum(d if d > 0 else modal for d in durs)
    seq = []
    for i in range(n):
        seq.append(frames[i])
        seq.append(midpoint(frames[i], frames[(i + 1) % n]))
    out = os.path.join(ASSETS, fn.replace("_transparent.webp", "_smooth_candidate.webp"))
    new_durs = durations_for(total, len(seq))
    seq[0].save(out, format="WEBP", save_all=True, append_images=seq[1:],
                duration=new_durs, loop=0, quality=80, method=4)
    print(f"{fn}: {n}f/{total}ms -> {len(seq)}f {os.path.basename(out)} ({os.path.getsize(out)} bytes)", flush=True)
print("ALL DONE")
