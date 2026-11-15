"""Stage 2 for drag8 phases: rgba/ -> final/ (white-blob cleanup, alpha only)
-> final_feathered/ (premultiplied Gaussian sigma=1.0 edge feather).

Same math as assemble_variants.py / feather_stage2b.py, but frame-count
agnostic and WITHOUT the union-bbox crop: drag phases keep native 960x960
coordinates so unify_drag.py can apply ONE shared transform (anchored on
the release phase's last frame = default pose) to all three phases.

Usage: assemble_drag.py BASE
"""
import os, sys, json
import numpy as np
from PIL import Image
from scipy import ndimage

BASE = sys.argv[1]
RGBA = os.path.join(BASE, "rgba")
FINAL = os.path.join(BASE, "final")
FEATHERED = os.path.join(BASE, "final_feathered")
os.makedirs(FINAL, exist_ok=True)
os.makedirs(FEATHERED, exist_ok=True)

files = sorted(f for f in os.listdir(RGBA) if f.endswith(".png"))
frames = [Image.open(os.path.join(RGBA, f)).convert("RGBA") for f in files]
W, H = frames[0].size
print(f"{BASE}: native {W}x{H}, {len(frames)} frames", flush=True)

ratios = [float((np.asarray(fr)[:, :, 3] > 10).mean()) for fr in frames]
print(f"opaque ratio min/max: {min(ratios):.3f}/{max(ratios):.3f}", flush=True)

# --- white-blob cleanup (same rule as assemble_variants.py) ---
blob_report = []
STRUCT = np.ones((3, 3), dtype=int)
for idx, fr in enumerate(frames):
    arr = np.asarray(fr).copy()
    a = arr[:, :, 3]
    mask = a > 10
    lab, n = ndimage.label(mask, structure=STRUCT)
    if n <= 1:
        continue
    sizes = ndimage.sum(mask, lab, range(1, n + 1))
    main = int(np.argmax(sizes)) + 1
    cleared = 0
    for comp in range(1, n + 1):
        if comp == main:
            continue
        cmask = lab == comp
        size = int(cmask.sum())
        if size > 0.05 * sizes[main - 1]:
            continue
        rgb = arr[:, :, :3][cmask]
        near_white = float(((rgb[:, 0] > 245) & (rgb[:, 1] > 245) & (rgb[:, 2] > 245)).mean())
        if near_white > 0.9:
            arr[:, :, 3][cmask] = 0
            cleared += size
            blob_report.append({"frame": files[idx], "component_px": size,
                                "near_white_frac": round(near_white, 3)})
    if cleared:
        frames[idx] = Image.fromarray(arr, "RGBA")
        print(f"  blob cleanup {files[idx]}: cleared {cleared} px", flush=True)
print(f"blob cleanup: {len(blob_report)} components cleared", flush=True)

for f, fr in zip(files, frames):
    fr.save(os.path.join(FINAL, f))
print(f"saved final frames: {len(frames)}", flush=True)

# --- feather: premultiplied Gaussian sigma=1.0 (scipy, as feather_stage2b) ---
def feather(img):
    a = np.asarray(img).astype(np.float32)
    alpha = a[:, :, 3]
    a01 = alpha / 255.0
    chans = [a[:, :, c] * a01 for c in range(3)] + [alpha]
    blurred = [ndimage.gaussian_filter(ch, sigma=1.0, mode="nearest") for ch in chans]
    al = np.clip(blurred[3], 0.0, 255.0)
    rgb = np.zeros_like(a[:, :, :3])
    for c in range(3):
        pmc = np.clip(blurred[c], 0.0, al)
        rgb[:, :, c] = np.where(al > 1e-3, pmc * 255.0 / np.maximum(al, 1e-3), 0.0)
    out = np.dstack([np.clip(rgb, 0, 255), al]).astype(np.uint8)
    return Image.fromarray(out, "RGBA")

for i, (f, fr) in enumerate(zip(files, frames)):
    feather(fr).save(os.path.join(FEATHERED, f))
    if (i + 1) % 40 == 0:
        print(f"  feathered {i+1}/{len(frames)}", flush=True)
print(f"saved feathered frames: {len(frames)}", flush=True)

meta = {"frames": len(frames), "native": [W, H],
        "opaque_ratio_min": min(ratios), "opaque_ratio_max": max(ratios),
        "blob_cleanup": blob_report}
with open(os.path.join(BASE, "build_meta_drag.json"), "w") as fp:
    json.dump(meta, fp, indent=2)
print("DONE stage2", BASE, flush=True)
