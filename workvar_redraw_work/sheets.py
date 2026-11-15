#!/usr/bin/env python3
"""QC contact sheets for typing redraw. Based on tailgaze_r3 sheets.py,
plus reversed-order and ping-pong fold sheets, and per-frame tracked
nose zooms for the R-B spike frames."""
import json
from pathlib import Path
from PIL import Image, ImageDraw

W = Path.home() / "workspace/mascot-apk/workvar_redraw_work"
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

sheet(list(range(1, N + 1, 2)), None, 128, 12, "qc_sheet_all.png")
fx0 = max(0, ex0 - 90); fy0 = max(0, ey0 - 130)
fx1 = min(960, ex1 + 90); fy1 = min(960, ncy + 190)
side = max(fx1 - fx0, fy1 - fy0)
fx1 = min(960, fx0 + side); fy1 = min(960, fy0 + side)
sheet(list(range(1, N + 1, 4)), (fx0, fy0, fx1, fy1), 128, 10, "qc_sheet_face.png")
sheet(list(range(1, N + 1, 4)), (ncx - 110, ncy - 100, ncx + 110, ncy + 120), 160, 10, "qc_sheet_nose.png")
sheet(list(range(1, N + 1, 6)), None, 192, 8, "qc_sheet_motion.png")

g = meas["gold_counts"]
thr = g[0] * 0.25
low = [i + 1 for i, v in enumerate(g) if v < thr]
if low:
    idx = set()
    for i in low:
        for j in range(max(1, i - 4), min(N, i + 4) + 1):
            idx.add(j)
    sheet(sorted(idx), (fx0, fy0, fx1, fy1), 128, 9, "qc_sheet_blinks.png")

# early low-gold run closeup: f010-f055 face, every 2f
sheet(list(range(10, 56, 2)), (fx0, fy0, fx1, fy1), 144, 8, "qc_sheet_early.png")

# reversed sheet: full body every 10f in reverse order (ping-pong return leg)
sheet(list(range(N, 0, -10)), None, 192, 8, "qc_sheet_reversed.png")
# ping-pong fold: forward every 20f then backward every 20f
fold = list(range(1, N + 1, 20)) + list(range(N - 10, 0, -20))
sheet(fold, None, 192, 8, "qc_sheet_pingpong.png")

# tracked nose zooms at R-B spike frames + controls
stats = {s["frame"]: s for s in meas["nose_stats"]}
spikes = [f for f, s in stats.items() if s["dark12_RminusB"] > 30]
picks = sorted(set([1, 30, 60, 120, 200, 240] + spikes[::3]))[:24]
tile = 160
S = Image.new("RGB", (6 * tile, ((len(picks) + 5) // 6) * (tile + 16)), "white")
d = ImageDraw.Draw(S)
for k, i in enumerate(picks):
    cx, cy = stats[i]["centroid"]
    im = load(i).crop((max(0, cx - 80), max(0, cy - 80), min(960, cx + 80), min(960, cy + 80))).resize((tile, tile))
    x, y = (k % 6) * tile, (k // 6) * (tile + 16)
    S.paste(im, (x, y + 16))
    d.text((x + 4, y + 3), f"f{i:03d} RB={stats[i]['dark12_RminusB']}", fill="black")
S.save(W / "qc_sheet_nose_tracked.png")
print("qc_sheet_nose_tracked.png", S.size, "picks:", picks)

# compare + endpose (same as base script)
src = Image.open(SRC).convert("RGB").resize((320, 320))
picks2 = [1, N // 4, N // 2, (3 * N) // 4, N]
tiles = [("source", src)] + [(f"f{i:03d}", load(i).resize((320, 320))) for i in picks2]
S = Image.new("RGB", (len(tiles) * 320, 320 + 18), "white")
d = ImageDraw.Draw(S)
for k, (lab, im) in enumerate(tiles):
    S.paste(im, (k * 320, 18))
    d.text((k * 320 + 4, 3), lab, fill="black")
S.save(W / "qc_compare.png")
print("qc_compare.png", S.size)

f1, fl = load(1), load(N)
a, b = f1.crop((fx0, fy0, fx1, fy1)).resize((320, 320)), fl.crop((fx0, fy0, fx1, fy1)).resize((320, 320))
S = Image.new("RGB", (640, 320 + 18), "white")
d = ImageDraw.Draw(S)
S.paste(a, (0, 18)); S.paste(b, (320, 18))
d.text((4, 3), "f001", fill="black"); d.text((324, 3), f"f{N:03d}", fill="black")
S.save(W / "qc_endpose.png")
print("qc_endpose.png", S.size)
