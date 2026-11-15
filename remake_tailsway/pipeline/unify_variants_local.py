"""Stage 3 for the variant takes: final_feathered/ masters -> shared 780x779
canvas (frame-0 bbox origin matched to the canonical (184,22)-(616,699)),
ping-pong loop, q80/method=4 WebP + dark-bg preview, then fresh-decode QC.

Color math is copied from unify_canvas_pingpong_v2.py (float32 premultiplied
affine, exact inverse un-premultiply). The buggy v1 division is NOT used.

Usage: unify_variants.py BASE OUT_NAME PREVIEW_NAME DARK_R,G,B DURATION_MS
"""
import os, sys, json
import numpy as np
from PIL import Image

ASSETS = os.path.expanduser("~/workspace/mascot-apk/remake_tailsway")
YOUR_FILES = os.path.expanduser("~/workspace/mascot-apk/remake_tailsway")
CW, CH = 780, 779
TARGET_ORIGIN = (184, 22)          # canonical frame-0 bbox origin
TARGET_SIZE = (432, 677)           # canonical frame-0 bbox size (idle)
Q = 80

BASE = sys.argv[1]
OUT_NAME = sys.argv[2]
PREVIEW_NAME = sys.argv[3]
DARK = tuple(int(v) for v in sys.argv[4].split(",")) + (255,)
DURATION = int(sys.argv[5])


def load(folder):
    files = sorted(f for f in os.listdir(folder) if f.endswith(".png"))
    return [Image.open(os.path.join(folder, f)).convert("RGBA") for f in files]


def rgb_mean_opaque(img, thr=250):
    a = np.asarray(img)
    m = a[:, :, 3] > thr
    if m.sum() == 0:
        return None
    return tuple(round(float(v), 1) for v in a[:, :, :3][m].mean(axis=0))


def bbox_alpha(img, thr=10):
    a = np.asarray(img)[:, :, 3]
    ys, xs = np.where(a > thr)
    if len(xs) == 0:
        return None
    return (int(xs.min()), int(ys.min()), int(xs.max()) + 1, int(ys.max()) + 1)


def transform_frame(img, s, t):
    a = np.asarray(img).astype(np.float32)
    alpha = a[:, :, 3]
    a01 = alpha / 255.0
    pm = [a[:, :, c] * a01 for c in range(3)] + [alpha]
    coeff = (1.0 / s, 0.0, -t[0] / s, 0.0, 1.0 / s, -t[1] / s)
    chans = []
    for ch in pm:
        ci = Image.fromarray(ch, mode="F")
        chans.append(np.asarray(
            ci.transform((CW, CH), Image.AFFINE, coeff, resample=Image.BICUBIC)
        ).astype(np.float32))
    al = np.clip(chans[3], 0.0, 255.0)
    rgb = np.zeros((CH, CW, 3), dtype=np.float32)
    for c in range(3):
        pmc = np.clip(chans[c], 0.0, al)
        rgb[:, :, c] = np.where(al > 1e-3, pmc * 255.0 / np.maximum(al, 1e-3), 0.0)
    out = np.dstack([np.clip(rgb, 0, 255), al]).astype(np.uint8)
    return Image.fromarray(out, "RGBA")


masters = load(os.path.join(BASE, "final_feathered"))
assert len(masters) == 120, len(masters)
print(f"masters: {masters[0].size} x120; master f0 RGBmean(a>250)={rgb_mean_opaque(masters[0])}", flush=True)

b0 = bbox_alpha(masters[0])
bw, bh = b0[2] - b0[0], b0[3] - b0[1]
s = (TARGET_SIZE[0] / bw + TARGET_SIZE[1] / bh) / 2.0
# union bbox over all masters (master coords) for the no-clip fit
ub = [10 ** 9, 10 ** 9, -1, -1]
for f in masters:
    b = bbox_alpha(f)
    ub[0] = min(ub[0], b[0]); ub[1] = min(ub[1], b[1])
    ub[2] = max(ub[2], b[2]); ub[3] = max(ub[3], b[3])
# with t = TARGET_ORIGIN - s*(b0 origin), transformed union edges must stay in canvas
limits = []
if b0[0] - ub[0] > 0: limits.append(TARGET_ORIGIN[0] / (b0[0] - ub[0]))
if ub[2] - b0[0] > 0: limits.append((CW - TARGET_ORIGIN[0]) / (ub[2] - b0[0]))
if b0[1] - ub[1] > 0: limits.append(TARGET_ORIGIN[1] / (b0[1] - ub[1]))
if ub[3] - b0[1] > 0: limits.append((CH - TARGET_ORIGIN[1]) / (ub[3] - b0[1]))
s_fit = min(limits) if limits else s
s_used = min(s, s_fit)
if s_used < s:
    print(f"scale reduced for no-clip fit: {s:.6f} -> {s_used:.6f}", flush=True)
t = (TARGET_ORIGIN[0] - s_used * b0[0], TARGET_ORIGIN[1] - s_used * b0[1])
print(f"frame0 master bbox={b0} ({bw}x{bh}); scale={s_used:.6f} offset=({t[0]:.2f},{t[1]:.2f})", flush=True)

unified = [transform_frame(f, s_used, t) for f in masters]
print(f"transformed f0 RGBmean(a>250)={rgb_mean_opaque(unified[0])}", flush=True)

seq = unified + unified[-2:0:-1]
assert len(seq) == 238
out_path = os.path.join(ASSETS, OUT_NAME)
seq[0].save(out_path, format="WEBP", save_all=True, append_images=seq[1:],
            duration=DURATION, loop=0, quality=Q, method=4)
print(f"webp: {out_path} {os.path.getsize(out_path)} bytes, {len(seq)} frames @{DURATION}ms", flush=True)

prev = []
for f in seq:
    bg = Image.new("RGBA", f.size, DARK)
    bg.alpha_composite(f)
    prev.append(bg.convert("RGB"))
prev_path = os.path.join(YOUR_FILES, PREVIEW_NAME)
prev[0].save(prev_path, format="WEBP", save_all=True, append_images=prev[1:],
             duration=DURATION, loop=0, quality=80, method=4)
print(f"preview: {prev_path} {os.path.getsize(prev_path)} bytes", flush=True)

# ---------------- fresh-decode QC of the deliverable ----------------
dec = Image.open(out_path)
n = dec.n_frames
f0b = None
min_margins = [CW, CH, CW, CH]
rgb0 = rgbmid = None
for i in range(n):
    dec.seek(i)
    fr = dec.convert("RGBA")
    b = bbox_alpha(fr)
    if i == 0:
        f0b = b; rgb0 = rgb_mean_opaque(fr)
    if i == n // 2:
        rgbmid = rgb_mean_opaque(fr)
    min_margins[0] = min(min_margins[0], b[0]); min_margins[1] = min(min_margins[1], b[1])
    min_margins[2] = min(min_margins[2], CW - b[2]); min_margins[3] = min(min_margins[3], CH - b[3])
qc = {"file": OUT_NAME, "bytes": os.path.getsize(out_path), "n_frames": n,
      "frame0_bbox": f0b, "canonical_frame0_bbox": (184, 22, 616, 699),
      "rgb_mean_f0": rgb0, "rgb_mean_mid": rgbmid,
      "min_margins_LT RB": min_margins, "scale": s_used, "offset": t,
      "preview_bytes": os.path.getsize(prev_path)}
print("[QC] " + json.dumps(qc), flush=True)
with open(os.path.join(BASE, "qc_" + OUT_NAME.replace(".webp", ".json")), "w") as fp:
    json.dump(qc, fp, indent=2)
print("DONE stage3", OUT_NAME, flush=True)
