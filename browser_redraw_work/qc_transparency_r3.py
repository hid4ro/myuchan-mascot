"""Independent QC for mascot_browser_redraw_transparent.webp."""
import json
import numpy as np
from PIL import Image
from scipy import ndimage

PATH = "/home/hatch/workspace/mascot-apk/animation_assets/mascot_browser_redraw_transparent.webp"
SRC_F0 = "/home/hatch/workspace/mascot-apk/animation_assets/frames_browser_redraw_r3/raw/frame_0001.png"

im = Image.open(PATH)
n = im.n_frames
frames, durations = [], []
for i in range(n):
    im.seek(i)
    durations.append(im.info.get("duration"))
    frames.append(np.asarray(im.convert("RGBA")).astype(np.int32))
print(f"frames={n} size={im.size} durations_set={sorted(set(durations))}")

def opaque_stats(a):
    m = a[:, :, 3] > 250
    rgb = a[:, :, :3][m].astype(np.float32)
    mean = rgb.mean(axis=0)
    # saturation in HSV sense: (max-min)/max per pixel, averaged
    mx = rgb.max(axis=1); mn = rgb.min(axis=1)
    sat = np.where(mx > 0, (mx - mn) / np.maximum(mx, 1), 0).mean()
    return tuple(round(float(v), 1) for v in mean), round(float(sat), 3), int(m.sum())

for idx in (0, 60, 119, 180, 237):
    mean, sat, cnt = opaque_stats(frames[idx])
    print(f"frame {idx}: opaque RGB mean={mean} sat={sat} opaque_px={cnt}")

# source mp4 first frame: character region approx = non-background.
# Background color = corner pixels.
src = np.asarray(Image.open(SRC_F0).convert("RGB")).astype(np.int32)
corners = np.concatenate([src[:20, :20].reshape(-1, 3), src[:20, -20:].reshape(-1, 3),
                          src[-20:, :20].reshape(-1, 3), src[-20:, -20:].reshape(-1, 3)])
print("source bg corner mean RGB:", tuple(round(float(v), 1) for v in corners.mean(axis=0)))

# --- fringe / residue checks over ALL frames ---
STRUCT = np.ones((3, 3), dtype=int)
max_detached = 0
worst_white_edge = 0.0
frames_with_residue = 0
for i, a in enumerate(frames):
    alpha = a[:, :, 3]
    mask = alpha > 10
    lab, nc = ndimage.label(mask, structure=STRUCT)
    if nc > 1:
        sizes = ndimage.sum(mask, lab, range(1, nc + 1))
        order = np.argsort(sizes)[::-1]
        detached = int(sum(sizes[j] for j in order[1:]))
        max_detached = max(max_detached, detached)
        if detached > 30:
            frames_with_residue += 1
    # edge band: 10 < alpha < 250; near-white = all RGB > 240
    edge = (alpha > 10) & (alpha < 250)
    if edge.sum() > 0:
        rgb = a[:, :, :3][edge]
        white_frac = float(((rgb > 240).all(axis=1)).mean())
        worst_white_edge = max(worst_white_edge, white_frac)
print(f"detached alpha px: max per frame={max_detached}, frames with >30 detached px={frames_with_residue}")
print(f"edge band near-white fraction: worst frame={worst_white_edge:.4f}")

# fully transparent pixels must not matter, but check alpha==0 coverage sanity
a0 = frames[0][:, :, 3]
print(f"frame0 alpha: ==0 {(a0 == 0).mean():.3f}, 1..249 {((a0 > 0) & (a0 < 250)).mean():.4f}, >=250 {(a0 >= 250).mean():.3f}")

# --- ping-pong structure ---
def mad(x, y):
    return float(np.abs(x - y).mean())
print(f"MAD f0 vs f1       = {mad(frames[0], frames[1]):.3f}")
print(f"MAD f119 vs f120   = {mad(frames[119], frames[120]):.3f}  (turnaround, expect small)")
print(f"MAD f237 vs f1     = {mad(frames[237], frames[1]):.3f}  (expect ~0: pingpong tail == frame1)")
print(f"MAD f237 vs f0     = {mad(frames[237], frames[0]):.3f}  (loop seam, expect ~= f0-f1 step)")
print(f"MAD f118 vs f120   = {mad(frames[118], frames[120]):.3f}  (expect ~0: symmetric around peak)")

# consecutive-step MAD across whole loop: detect dropped/duplicated frames
steps = [mad(frames[i], frames[i + 1]) for i in range(n - 1)] + [mad(frames[-1], frames[0])]
steps = np.array(steps)
print(f"step MAD: min={steps.min():.3f} median={np.median(steps):.3f} max={steps.max():.3f}")
print(f"zero steps (exact duplicates): {int((steps < 0.01).sum())}")
