#!/usr/bin/env python
"""r4 ping-pong builder: take raw frames 0..N-1 (faithful segment), assemble
[0..N-1, N-2..1] so first==last frame, resize to 780x779, encode mp4."""
import os, subprocess, sys
import numpy as np
from PIL import Image

D = os.path.expanduser("~/workspace/mascot-apk/spot_anim")
W, H = 780, 779

def build(tag, n_forward):
    src_dir = os.path.join(D, f"r4_raw_{tag}_frames")
    seq_dir = os.path.join(D, f"r4_{tag}_seq")
    os.makedirs(seq_dir, exist_ok=True)
    for f in os.listdir(seq_dir):
        os.remove(os.path.join(seq_dir, f))
    files = sorted(f for f in os.listdir(src_dir) if f.endswith(".png"))
    idx = list(range(0, n_forward)) + list(range(n_forward - 2, 0, -1))
    for k, i in enumerate(idx):
        im = Image.open(os.path.join(src_dir, files[i])).convert("RGB").resize((W, H), Image.LANCZOS)
        im.save(os.path.join(seq_dir, f"s{k:04d}.png"))
    out = os.path.join(D, f"r4_{tag}.mp4")
    cmd = ["ffmpeg", "-y", "-v", "error", "-framerate", "24", "-i", os.path.join(seq_dir, "s%04d.png"),
           "-c:v", "libx264", "-pix_fmt", "yuv444p", "-crf", "16", "-movflags", "+faststart", out]
    subprocess.run(cmd, check=True)
    print(tag, "forward_frames:", n_forward, "total_frames:", len(idx), "->", out)

if __name__ == "__main__":
    build("take1", int(sys.argv[1]))
    build("take2", int(sys.argv[2]))
