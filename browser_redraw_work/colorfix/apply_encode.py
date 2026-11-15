import json, subprocess, sys
import numpy as np
from pathlib import Path
sys.path.insert(0, ".")
from correct_lib import make_correct

W = Path.home() / "workspace/mascot-apk"
SRC = W / "animation_assets/muse_gen/browser_main_redraw.mp4"
OUT = W / "animation_assets/muse_gen/browser_main_redraw_colorfix.mp4"
params = json.loads(Path("tuned_params.json").read_text())
corr = make_correct(params["hue_shift"], params["fv"], params["vv"], params["gains"])
print("params:", params)

Wpx = Hpx = 960
dec = subprocess.Popen(["ffmpeg", "-v", "error", "-i", str(SRC), "-f", "rawvideo", "-pix_fmt", "rgb24", "-"],
                       stdout=subprocess.PIPE)
enc = subprocess.Popen(["ffmpeg", "-y", "-v", "error", "-f", "rawvideo", "-pix_fmt", "rgb24",
                        "-s", f"{Wpx}x{Hpx}", "-r", "24", "-i", "-",
                        "-c:v", "libx264", "-crf", "16", "-preset", "medium", "-pix_fmt", "yuv420p",
                        "-r", "24", "-movflags", "+faststart", str(OUT)], stdin=subprocess.PIPE)
n = 0
while True:
    buf = dec.stdout.read(Wpx * Hpx * 3)
    if len(buf) < Wpx * Hpx * 3:
        break
    frame = np.frombuffer(buf, dtype=np.uint8).reshape(Hpx, Wpx, 3).astype(float)
    out = corr(frame).astype(np.uint8)
    enc.stdin.write(out.tobytes())
    n += 1
enc.stdin.close(); enc.wait(); dec.wait()
print("frames processed:", n, "enc rc:", enc.returncode)
