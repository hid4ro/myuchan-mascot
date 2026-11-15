"""Surgical head-sliver removal for tailsway remake masters (final/).

Only the 17 visually confirmed RESIDUE instances from verify_residue.py
(ear-notch group + eye-side group) are touched. For each instance, the
strict-signature component (alpha>180, minc>=248, range<=10) matching the
recorded bbox is re-detected in final/ and removed with the defringe soft
hole math (grow <=2px into whitish rim, gaussian soft mask, alpha scaled,
RGB blended to local fur reference). Everything else is left untouched.
"""
import json
import os

import numpy as np
from PIL import Image
from scipy import ndimage

RT = os.path.expanduser("~/workspace/mascot-apk/remake_tailsway")
BASE = os.path.join(RT, "frames_tailsway_remake")
FINAL = os.path.join(BASE, "final")

# (master_idx, bbox [x0,y0,x1,y1]) from qc_residue_verify.json RESIDUE list
INSTANCES = [
    (19, [400, 168, 418, 185]), (28, [379, 234, 384, 248]),
    (35, [365, 153, 395, 181]), (44, [413, 168, 427, 182]),
    (44, [391, 251, 398, 263]), (45, [387, 249, 394, 262]),
    (55, [390, 252, 396, 264]), (56, [392, 252, 398, 267]),
    (57, [414, 169, 426, 182]), (58, [389, 251, 394, 264]),
    (59, [398, 162, 411, 174]), (60, [382, 152, 403, 175]),
    (61, [364, 146, 395, 181]), (70, [416, 168, 424, 179]),
    (100, [373, 251, 378, 259]), (103, [358, 220, 362, 227]),
    (118, [370, 224, 374, 230]),
]

files = sorted(f for f in os.listdir(FINAL) if f.endswith(".png"))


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


by_frame = {}
for idx, bbox in INSTANCES:
    by_frame.setdefault(idx, []).append(bbox)

report = []
for idx, bboxes in sorted(by_frame.items()):
    fn = files[idx]
    a = np.array(Image.open(os.path.join(FINAL, fn)).convert("RGBA"))
    alpha = a[..., 3]
    rgb = a[..., :3].astype(int)
    minc = rgb.min(axis=2)
    rng = rgb.max(axis=2) - minc
    cand = (alpha > 180) & (minc >= 248) & (rng <= 10)
    lab, nc = ndimage.label(cand, structure=np.ones((3, 3), int))
    objs = ndimage.find_objects(lab)
    changed = False
    for bbox in bboxes:
        # select component with max overlap with recorded bbox
        best, best_ov = None, 0
        for i, sl in enumerate(objs, start=1):
            ox = max(0, min(sl[1].stop, bbox[2]) - max(sl[1].start, bbox[0]))
            oy = max(0, min(sl[0].stop, bbox[3]) - max(sl[0].start, bbox[1]))
            ov = ox * oy
            if ov > best_ov:
                best, best_ov = i, ov
        if best is None:
            print(f"{fn}: NO component near {bbox} - skipped")
            continue
        seed = lab == best
        rim = (alpha > 40) & (minc > 215) & (rng < 30)
        grown = seed | (rim & ndimage.binary_dilation(seed, iterations=2))
        grown |= ndimage.binary_dilation(seed, iterations=1) & (alpha > 0)
        ys, xs = np.where(grown)
        y0, y1 = max(0, ys.min() - 12), min(a.shape[0], ys.max() + 13)
        x0, x1 = max(0, xs.min() - 12), min(a.shape[1], xs.max() + 13)
        win = a[y0:y1, x0:x1].astype(np.float32)
        ms = ndimage.gaussian_filter(grown[y0:y1, x0:x1].astype(np.float32),
                                     sigma=1.0, mode="nearest")
        ms = np.clip(ms, 0.0, 1.0)
        ref = fur_reference(a)[y0:y1, x0:x1]
        for c in range(3):
            win[..., c] = win[..., c] * (1 - ms) + ref[..., c] * ms
        win[..., 3] = win[..., 3] * (1 - ms)
        a[y0:y1, x0:x1] = np.clip(win, 0, 255).astype(np.uint8)
        changed = True
        report.append({"frame": fn, "bbox": bbox, "seed_px": int(seed.sum()),
                       "grown_px": int(grown.sum())})
        print(f"{fn}: fixed comp seed={int(seed.sum())} grown={int(grown.sum())} at {bbox}")
    if changed:
        Image.fromarray(a, "RGBA").save(os.path.join(FINAL, fn))

json.dump(report, open(os.path.join(RT, "qc_headfix_report.json"), "w"), indent=1)
print(f"DONE head fix: {len(report)} instances")
