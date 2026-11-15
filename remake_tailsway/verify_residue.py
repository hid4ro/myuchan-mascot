"""Strict background-residue verification for tailsway remake masters.

Detection on final_feathered masters (612x792, crop offset (237,104) into the
960x960 raw frames). A candidate = connected component of pixels matching a
STRICT background signature (alpha>180, minc>=248, range<=10). Each candidate
is verified against the corresponding raw video frame: if the same footprint
in the raw frame is background-white (minc>250, range<8) for >80% of its
pixels, it is confirmed residue (rembg kept background); if the raw shows
fur, it is legitimate pale fur and must be kept.
"""
import json
import os

import numpy as np
from PIL import Image
from scipy import ndimage

RT = os.path.expanduser("~/workspace/mascot-apk/remake_tailsway")
BASE = os.path.join(RT, "frames_tailsway_remake")
CROP = (237, 104)  # from assemble build_meta crop box origin

masters = sorted(f for f in os.listdir(os.path.join(BASE, "final_feathered"))
                 if f.endswith(".png"))
raws = sorted(f for f in os.listdir(os.path.join(BASE, "raw")) if f.endswith(".png"))
assert len(masters) == len(raws) == 120

results = []
for idx, (mf, rf) in enumerate(zip(masters, raws)):
    m = np.asarray(Image.open(os.path.join(BASE, "final_feathered", mf)).convert("RGBA"))
    alpha = m[:, :, 3]
    rgb = m[:, :, :3].astype(int)
    minc = rgb.min(axis=2)
    rng = rgb.max(axis=2) - minc
    cand = (alpha > 180) & (minc >= 248) & (rng <= 10)
    if not cand.any():
        continue
    lab, nc = ndimage.label(cand, structure=np.ones((3, 3), int))
    raw = np.asarray(Image.open(os.path.join(BASE, "raw", rf)).convert("RGB")).astype(int)
    rmin = raw.min(axis=2)
    rrng = raw.max(axis=2) - rmin
    raw_bg = (rmin > 250) & (rrng < 8)
    for i, sl in enumerate(ndimage.find_objects(lab), start=1):
        comp = lab[sl] == i
        size = int(comp.sum())
        if size < 15:
            continue
        # footprint in raw coords
        ys, xs = np.nonzero(lab == i)
        ry, rx = ys + CROP[1], xs + CROP[0]
        bg_frac = float(raw_bg[ry, rx].mean())
        px = rgb[sl][comp]
        results.append({
            "master_idx": idx, "size": size,
            "bbox_master": [int(xs.min()), int(ys.min()), int(xs.max()) + 1, int(ys.max()) + 1],
            "rgb_mean": [round(float(v), 1) for v in px.mean(axis=0)],
            "raw_bg_frac": round(bg_frac, 3),
            "verdict": "RESIDUE" if bg_frac > 0.8 else ("fur" if bg_frac < 0.2 else "mixed"),
        })

res = [r for r in results if r["verdict"] == "RESIDUE"]
mix = [r for r in results if r["verdict"] == "mixed"]
fur = [r for r in results if r["verdict"] == "fur"]
print(f"candidates>=15px: {len(results)}  RESIDUE: {len(res)}  mixed: {len(mix)}  fur: {len(fur)}")
for r in res:
    print("RESIDUE", json.dumps(r))
for r in mix:
    print("MIXED  ", json.dumps(r))
json.dump({"residue": res, "mixed": mix, "fur_count": len(fur)},
          open(os.path.join(RT, "qc_residue_verify.json"), "w"), indent=1)
print("saved qc_residue_verify.json")
