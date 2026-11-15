#!/usr/bin/env python3
"""Build QC contact sheets for browser_wait. Nose crop center is read from
measure.json (f001 nose centroid) so the zoom tracks the actual nose."""
import json
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw

W = Path.home() / "workspace/mascot-apk/browser_var_work/wait_r2_take2"
FR = W / "frames"
SRC = Path.home() / "workspace/mascot-apk/animation_assets/mascot_noear_padded.png"
N = len(sorted(FR.glob("f*.png")))
meas = json.loads((W / "measure.json").read_text())
ncx, ncy = meas["nose_f001"]["centroid"]
ex0, ey0, ex1, ey1 = meas["gold_eye_region"]
print(f"frames={N} nose=({ncx},{ncy}) eye_region={meas['gold_eye_region']}")

def load(i):
    return Image.open(FR / f"f{i:03d}.png").convert("RGB")

def sheet(indices, crop, tile, cols, out, label_h=16):
    rows = (len(indices) + cols - 1) // cols
    S = Image.new("RGB", (cols * tile, rows * (tile + label_h)), "white")
    d = ImageDraw.Draw(S)
    for k, i in enumerate(indices):
        im = load(i)
        if crop:
            im = im.crop(crop)
        im = im.resize((tile, tile))
        x, y = (k % cols) * tile, (k // cols) * (tile + label_h)
        S.paste(im, (x, y + label_h))
        d.text((x + 4, y + 3), f"f{i:03d}", fill="black")
    S.save(W / out)
    print(out, S.size)

step_all = 2
sheet(list(range(1, N + 1, step_all)), None, 128, 12, "qc_sheet_all.png")
# face sheet: generous crop around eyes+nose from measure
fx0 = max(0, ex0 - 90); fy0 = max(0, ey0 - 130)
fx1 = min(960, ex1 + 90); fy1 = min(960, ncy + 190)
side = max(fx1 - fx0, fy1 - fy0)
fx1 = min(960, fx0 + side); fy1 = min(960, fy0 + side)
sheet(list(range(1, N + 1, 4)), (fx0, fy0, fx1, fy1), 128, 10, "qc_sheet_face.png")
# nose zoom every 4th: 220x220 around nose centroid
sheet(list(range(1, N + 1, 4)), (ncx - 110, ncy - 100, ncx + 110, ncy + 120), 160, 10, "qc_sheet_nose.png")
# motion sheet: full body every 8th, bigger tiles for movement reading
sheet(list(range(1, N + 1, 8)), None, 192, 8, "qc_sheet_motion.png")

# blink closeups: frames where gold < 25% of f001, +-4 frames around each run
g = meas["gold_counts"]
thr = g[0] * 0.25
low = [i + 1 for i, v in enumerate(g) if v < thr]
if low:
    idx = set()
    for i in low:
        for j in range(max(1, i - 4), min(N, i + 4) + 1):
            idx.add(j)
    sheet(sorted(idx), (fx0, fy0, fx1, fy1), 128, 9, "qc_sheet_blinks.png")
else:
    print("no sub-25% frames; blink sheet skipped")

# compare: source / f001 / mid samples / f_last
src = Image.open(SRC).convert("RGB").resize((320, 320))
picks = [1, N // 4, N // 2, (3 * N) // 4, N]
tiles = [("source", src)] + [(f"f{i:03d}", load(i).resize((320, 320))) for i in picks]
S = Image.new("RGB", (len(tiles) * 320, 320 + 18), "white")
d = ImageDraw.Draw(S)
for k, (lab, im) in enumerate(tiles):
    S.paste(im, (k * 320, 18))
    d.text((k * 320 + 4, 3), lab, fill="black")
S.save(W / "qc_compare.png")
print("qc_compare.png", S.size)

# endpose: f001 vs f_last face zoom
f1, fl = load(1), load(N)
a, b = f1.crop((fx0, fy0, fx1, fy1)).resize((320, 320)), fl.crop((fx0, fy0, fx1, fy1)).resize((320, 320))
S = Image.new("RGB", (640, 320 + 18), "white")
d = ImageDraw.Draw(S)
S.paste(a, (0, 18)); S.paste(b, (320, 18))
d.text((4, 3), "f001", fill="black"); d.text((324, 3), f"f{N:03d}", fill="black")
S.save(W / "qc_endpose.png")
print("qc_endpose.png", S.size)
