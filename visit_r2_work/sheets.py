#!/usr/bin/env python3
"""Build QC contact sheets for visit_r2."""
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw

W = Path.home() / "workspace/mascot-apk/visit_r2_work"
FR = W / "frames"
SRC = Path.home() / "workspace/mascot-apk/animation_assets/mascot_noear_padded.png"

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

# all frames, every 2nd
sheet(list(range(1, 241, 2)), None, 128, 12, "qc_sheet_all.png")
# face zoom every 4th: face region approx x280-720 y330-640 -> make square-ish crop
sheet(list(range(1, 241, 4)), (270, 320, 730, 780), 128, 10, "qc_sheet_face.png")
# nose zoom every 4th: tight crop around muzzle center (497, 500)
sheet(list(range(1, 241, 4)), (387, 400, 607, 620), 160, 10, "qc_sheet_nose.png")
# blink closeups: full face at 1-frame steps around the two dips
sheet(list(range(15, 27)) + list(range(218, 231)), (270, 320, 730, 780), 128, 9, "qc_sheet_blinks.png")

# compare: source / f001 / f060 / f120 / f180 / f240
src = Image.open(SRC).convert("RGB").resize((320, 320))
tiles = [("source", src)] + [(f"f{i:03d}", load(i).resize((320, 320))) for i in (1, 60, 120, 180, 240)]
S = Image.new("RGB", (len(tiles) * 320, 320 + 18), "white")
d = ImageDraw.Draw(S)
for k, (lab, im) in enumerate(tiles):
    S.paste(im, (k * 320, 18))
    d.text((k * 320 + 4, 3), lab, fill="black")
S.save(W / "qc_compare.png")
print("qc_compare.png", S.size)

# endpose: f001 vs f240 face zoom + diff
f1, f2 = load(1), load(240)
crop = (270, 320, 730, 780)
a, b = f1.crop(crop).resize((320, 320)), f2.crop(crop).resize((320, 320))
diff = np.abs(np.asarray(f1).astype(int) - np.asarray(f2).astype(int))
print(f"f001 vs f240 full-frame mean abs diff: {diff.mean():.2f}, pct px >30: {(diff.max(axis=2) > 30).mean()*100:.1f}%")
S = Image.new("RGB", (640, 320 + 18), "white")
d = ImageDraw.Draw(S)
S.paste(a, (0, 18)); S.paste(b, (320, 18))
d.text((4, 3), "f001", fill="black"); d.text((324, 3), "f240", fill="black")
S.save(W / "qc_endpose.png")
print("qc_endpose.png", S.size)
