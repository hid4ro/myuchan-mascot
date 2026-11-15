"""Raw-verified residue removal for tailsway remake masters (final/).

A pixel is treated as background residue only when BOTH hold:
  - master side: alpha>150 and bright-neutral (minc>=243, range<=16)
  - raw side:    the same footprint in the source video frame is background
                 (minc>250, range<8), dilated by 2px for matte bleed
Components >=12px are kept. The confirmed mask is grown into the adjacent
whitish rim (defringe_r3 grow, but constrained to the raw-bg dilation zone),
then removed with the defringe soft-hole math (gaussian soft mask, alpha
scaled, RGB blended toward the local solid-fur reference). Alpha-only in
effect: no global color change. Run BEFORE feather_stage2b + unify.
"""
import json
import os

import numpy as np
from PIL import Image
from scipy import ndimage

RT = os.path.expanduser("~/workspace/mascot-apk/remake_tailsway")
BASE = os.path.join(RT, "frames_tailsway_remake")
FINAL = os.path.join(BASE, "final")
CROP = (237, 104)

files = sorted(f for f in os.listdir(FINAL) if f.endswith(".png"))
raws = sorted(f for f in os.listdir(os.path.join(BASE, "raw")) if f.endswith(".png"))
assert len(files) == len(raws) == 120


def fur_reference(a):
    alpha = a[..., 3].astype(np.float32)
    rgb = a[..., :3].astype(np.float32)
    mn = rgb.min(axis=2)
    solid_fur = ((alpha > 200) & (mn < 215)).astype(np.float32)
    ref = np.zeros_like(rgb)
    for c in range(3):
        num = ndimage.gaussian_filter(rgb[..., c] * solid_fur, sigma=5, mode="nearest")
        den = ndimage.gaussian_filter(solid_fur, sigma=5, mode="nearest")
        ref[..., c] = np.where(den > 0.02, num / np.maximum(den, 1e-6), 177.0)
    return ref


report = []
total_removed = 0
for idx, (fn, rf) in enumerate(zip(files, raws)):
    a = np.asarray(Image.open(os.path.join(FINAL, fn)).convert("RGBA"))
    raw = np.asarray(Image.open(os.path.join(BASE, "raw", rf)).convert("RGB")).astype(int)
    # raw bg map cropped to master footprint
    rsub = raw[CROP[1]:CROP[1] + a.shape[0], CROP[0]:CROP[0] + a.shape[1]]
    rmin = rsub.min(axis=2)
    rrng = rsub.max(axis=2) - rmin
    raw_bg = (rmin > 250) & (rrng < 8)
    raw_bg_d = ndimage.binary_dilation(raw_bg, iterations=2)

    alpha = a[..., 3]
    rgb = a[..., :3].astype(int)
    minc = rgb.min(axis=2)
    rng = rgb.max(axis=2) - minc
    cand = (alpha > 150) & (minc >= 243) & (rng <= 16) & raw_bg_d
    lab, nc = ndimage.label(cand, structure=np.ones((3, 3), int))
    mask = np.zeros(cand.shape, bool)
    kept = 0
    for i, sl in enumerate(ndimage.find_objects(lab), start=1):
        comp = lab[sl] == i
        if int(comp.sum()) >= 12:
            mask[sl] |= comp
            kept += int(comp.sum())
    if kept == 0:
        continue
    # grow into adjacent whitish rim, constrained to raw-bg dilation zone
    rim = (alpha > 40) & (minc > 215) & (rng < 30)
    grown = mask | (rim & ndimage.binary_dilation(mask, iterations=2) & raw_bg_d)
    grown |= ndimage.binary_dilation(mask, iterations=1) & (alpha > 0) & raw_bg_d

    ys, xs = np.where(grown)
    y0, y1 = max(0, ys.min() - 12), min(a.shape[0], ys.max() + 13)
    x0, x1 = max(0, xs.min() - 12), min(a.shape[1], xs.max() + 13)
    win = a[y0:y1, x0:x1].astype(np.float32)
    ms = ndimage.gaussian_filter(grown[y0:y1, x0:x1].astype(np.float32), sigma=1.0, mode="nearest")
    ms = np.clip(ms, 0.0, 1.0)
    ref = fur_reference(a)[y0:y1, x0:x1]
    for c in range(3):
        win[..., c] = win[..., c] * (1 - ms) + ref[..., c] * ms
    win[..., 3] = win[..., 3] * (1 - ms)
    out = a.copy()
    out[y0:y1, x0:x1] = np.clip(win, 0, 255).astype(np.uint8)
    Image.fromarray(out, "RGBA").save(os.path.join(FINAL, fn))
    removed = int((alpha - out[..., 3] > 100).sum())
    total_removed += removed
    report.append({"frame": fn, "seed_px": kept, "grown_px": int(grown.sum()),
                   "alpha_removed_px": removed})
    print(f"{fn}: seed={kept} grown={int(grown.sum())} removed={removed}", flush=True)

print(f"frames fixed: {len(report)}, total alpha-removed px: {total_removed}")
json.dump(report, open(os.path.join(RT, "qc_fix_report.json"), "w"), indent=1)
print("DONE fix")
