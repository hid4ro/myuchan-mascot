#!/usr/bin/env python
"""r4 composite builder (corrected structure):
default hold (adopted idle asset frames, 780x779) -> 8f crossfade ->
a2 pose hold (single-image generation raw take2, color-matched + scale-normalized)
-> 8f crossfade -> default hold ending exactly on idle frame 0 (ENDING LOCK by construction).
Outputs r4_take1.mp4 / r4_take2.mp4 at 780x779, 24fps, white background."""
import os, subprocess
import numpy as np
from PIL import Image, ImageFilter

D = os.path.expanduser("~/workspace/mascot-apk/spot_anim")
AD = os.path.expanduser("~/workspace/mascot-apk/animation_assets")
W, H = 780, 779
TARGET_MEAN = np.array((182.1, 163.4, 193.2))  # mascot_noear_padded.png char-masked mean
TARGET_SAT = 0.186

def char_mask(img):
    mx = img.max(axis=2); mn = img.min(axis=2)
    return (mx < 245) | ((mx - mn) > 18)

def bbox_of(mask):
    ys, xs = np.where(mask)
    return xs.min(), ys.min(), xs.max(), ys.max()

# --- idle asset frames (RGBA, 780x779) composited on white ---
idle_webp = Image.open(os.path.join(AD, "mascot_idle_transparent.webp"))
idle_frames = []
for i in range(18):
    idle_webp.seek(i)
    fr = idle_webp.convert("RGBA")
    bg = Image.new("RGBA", (W, H), (255, 255, 255, 255))
    bg.alpha_composite(fr)
    idle_frames.append(bg.convert("RGB"))
idle0 = np.asarray(idle_frames[0]).astype(np.float32)
a0 = np.asarray(Image.open(os.path.join(AD, "mascot_idle_transparent.webp")).convert("RGBA"))  # placeholder
# alpha bbox of idle frame 0 from the webp itself
idle_webp.seek(0)
alpha = np.asarray(idle_webp.convert("RGBA"))[:, :, 3]
ib = bbox_of(alpha > 16)
IDLE_BBOX_H = ib[3] - ib[1] + 1
IDLE_BOTTOM = ib[3]
IDLE_CX = (ib[0] + ib[2]) / 2.0
print("idle frame0 alpha bbox:", ib, "H:", IDLE_BBOX_H, "bottom:", IDLE_BOTTOM, "cx:", IDLE_CX)

# --- pose raw frames ---
pose_dir = os.path.join(D, "r4_raw_take2_frames")
pose_files = sorted(f for f in os.listdir(pose_dir) if f.endswith(".png"))
pose_raw = [np.asarray(Image.open(os.path.join(pose_dir, f)).convert("RGB")).astype(np.float32) for f in pose_files]

def segment_stats(frames):
    means, sats = [], []
    for f in frames[::6]:
        m = char_mask(f); px = f[m]
        means.append(px.mean(axis=0))
        mx = px.max(axis=1); mn = px.min(axis=1)
        sats.append(float(((mx - mn) / np.maximum(mx, 1)).mean()))
    return np.array(means).mean(axis=0), float(np.mean(sats))

def color_match(frames):
    mean_rgb, sat = segment_stats(frames)
    desat = TARGET_SAT / sat
    gains = TARGET_MEAN / mean_rgb
    print("pose segment mean_rgb:", np.round(mean_rgb, 1), "sat:", round(sat, 3), "desat factor:", round(desat, 3), "gains:", np.round(gains, 3))
    out = []
    for f in frames:
        gray = f.mean(axis=2, keepdims=True)
        adj = gray + (f - gray) * desat
        adj = adj * gains
        m = char_mask(f).astype(np.float32)
        mblur = np.asarray(Image.fromarray((m * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(2))).astype(np.float32) / 255.0
        wgt = mblur[:, :, None]
        out.append(np.clip(f * (1 - wgt) + adj * wgt, 0, 255))
    return out

def normalize_pose(frames):
    # median char bbox over the segment
    hs, bots, cxs = [], [], []
    for f in frames[::6]:
        b = bbox_of(char_mask(f))
        hs.append(b[3] - b[1] + 1); bots.append(b[3]); cxs.append((b[0] + b[2]) / 2.0)
    mh, mbot, mcx = float(np.median(hs)), float(np.median(bots)), float(np.median(cxs))
    scale = IDLE_BBOX_H / mh
    print("pose median bbox h:", mh, "bottom:", mbot, "cx:", mcx, "scale:", round(scale, 4))
    out = []
    for f in frames:
        im = Image.fromarray(np.clip(f, 0, 255).astype(np.uint8))
        nw, nh = int(round(960 * scale)), int(round(960 * scale))
        im = im.resize((nw, nh), Image.LANCZOS)
        canvas = Image.new("RGB", (W, H), (255, 255, 255))
        dx = int(round(IDLE_CX - mcx * scale))
        dy = int(round(IDLE_BOTTOM - mbot * scale))
        canvas.paste(im, (dx, dy))
        out.append(canvas)
    return out

def crossfade(a, b, n=8):
    res = []
    for k in range(1, n + 1):
        t = k / (n + 1)
        res.append(Image.blend(a, b, t))
    return res

def build(tag, pose_slice):
    pose_frames = color_match(pose_raw[pose_slice[0]:pose_slice[1]])
    pose_frames = normalize_pose(pose_frames)
    opening = [idle_frames[i] for i in list(range(0, 18)) + list(range(16, 0, -1))]   # 34f, starts f0
    ending = [idle_frames[i] for i in list(range(1, 18)) + list(range(16, -1, -1))]   # 34f, ends f0
    seq = []
    seq += opening
    seq += crossfade(opening[-1], pose_frames[0])
    seq += pose_frames
    seq += crossfade(pose_frames[-1], ending[0])
    seq += ending
    seq_dir = os.path.join(D, f"r4c_{tag}_seq")
    os.makedirs(seq_dir, exist_ok=True)
    for f in os.listdir(seq_dir):
        os.remove(os.path.join(seq_dir, f))
    for k, im in enumerate(seq):
        im.save(os.path.join(seq_dir, f"s{k:04d}.png"))
    out = os.path.join(D, f"r4_{tag}.mp4")
    subprocess.run(["ffmpeg", "-y", "-v", "error", "-framerate", "24", "-i", os.path.join(seq_dir, "s%04d.png"),
                    "-c:v", "libx264", "-pix_fmt", "yuv444p", "-crf", "16", "-movflags", "+faststart", out], check=True)
    print(tag, "total frames:", len(seq), "pose window:", pose_slice, "->", out)

if __name__ == "__main__":
    build("take1", (33, 117))    # pose-only take2 frames f034..f117
    build("take2", (140, 224))   # pose-only take2 frames f141..f224
