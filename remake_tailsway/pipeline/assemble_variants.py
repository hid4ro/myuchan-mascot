"""Stage 2 for the 2026-11-14 variant takes: rgba/ -> final/ (union-bbox crop)
-> white-blob cleanup (connected components, alpha only) -> final_feathered/
(premultiplied-space Gaussian radius 1.0 edge feather).

Mirrors the established pipeline used for frames_idle_noear / frames_working_noear:
- union bbox over alpha>10, margin 8 px (build_webp.py / assemble.py)
- tail white-blob fix: components of alpha detached from the main body whose
  pixels are near-white background get their alpha cleared (alpha only)
- feather: premultiply -> GaussianBlur(1.0) on all 4 channels -> un-premultiply
"""
import os, sys, json
import numpy as np
from PIL import Image, ImageFilter
from scipy import ndimage

BASE = sys.argv[1]
RGBA = os.path.join(BASE, "rgba")
FINAL = os.path.join(BASE, "final")
FEATHERED = os.path.join(BASE, "final_feathered")
os.makedirs(FINAL, exist_ok=True)
os.makedirs(FEATHERED, exist_ok=True)

files = sorted(f for f in os.listdir(RGBA) if f.endswith(".png"))
assert len(files) == 120, len(files)
frames = [Image.open(os.path.join(RGBA, f)).convert("RGBA") for f in files]
W, H = frames[0].size
print(f"{BASE}: native {W}x{H}, {len(frames)} frames", flush=True)

# --- union bbox of alpha>10, margin 8 (same as existing pipeline) ---
x0, y0, x1, y1 = W, H, 0, 0
ratios = []
for fr in frames:
    a = np.asarray(fr)[:, :, 3]
    ratios.append(float((a > 10).mean()))
    ys, xs = np.where(a > 10)
    x0 = min(x0, int(xs.min())); x1 = max(x1, int(xs.max()))
    y0 = min(y0, int(ys.min())); y1 = max(y1, int(ys.max()))
print(f"union bbox raw: {x0} {y0} {x1} {y1}; opaque ratio min/max: {min(ratios):.3f}/{max(ratios):.3f}", flush=True)
M = 8
cx0 = max(0, x0 - M); cy0 = max(0, y0 - M)
cx1 = min(W - 1, x1 + M); cy1 = min(H - 1, y1 + M)
cw, ch = cx1 - cx0 + 1, cy1 - cy0 + 1
print(f"canvas: {cw}x{ch} crop box: {(cx0, cy0, cx1 + 1, cy1 + 1)}", flush=True)

cropped = [fr.crop((cx0, cy0, cx1 + 1, cy1 + 1)) for fr in frames]

# --- white-blob cleanup: detached near-white components (background trapped
# inside the tail curl etc.). Largest alpha component = the body; any other
# component whose pixels are overwhelmingly near-white (all RGB > 245) and
# small relative to the body is background residue -> clear its alpha only.
blob_report = []
STRUCT = np.ones((3, 3), dtype=int)  # 8-connectivity
for idx, fr in enumerate(cropped):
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
            continue  # too big to be residue; leave it (report only)
        rgb = arr[:, :, :3][cmask]
        near_white = float(((rgb[:, 0] > 245) & (rgb[:, 1] > 245) & (rgb[:, 2] > 245)).mean())
        if near_white > 0.9:
            arr[:, :, 3][cmask] = 0
            cleared += size
            blob_report.append({"frame": files[idx], "component_px": size,
                                "near_white_frac": round(near_white, 3)})
    if cleared:
        cropped[idx] = Image.fromarray(arr, "RGBA")
        print(f"  blob cleanup {files[idx]}: cleared {cleared} px", flush=True)
print(f"blob cleanup: {len(blob_report)} components cleared", flush=True)

for f, fr in zip(files, cropped):
    fr.save(os.path.join(FINAL, f))
print(f"saved final frames: {len(cropped)}", flush=True)

# --- feather: premultiplied Gaussian radius 1.0 ---
def feather(img):
    a = np.asarray(img).astype(np.float32)
    alpha = a[:, :, 3]
    a01 = alpha / 255.0
    chans = [a[:, :, c] * a01 for c in range(3)] + [alpha]
    blurred = []
    for chn in chans:
        ci = Image.fromarray(chn, mode="F")
        blurred.append(np.asarray(ci.filter(ImageFilter.GaussianBlur(1.0))).astype(np.float32))
    al = np.clip(blurred[3], 0.0, 255.0)
    rgb = np.zeros_like(a[:, :, :3])
    for c in range(3):
        pmc = np.clip(blurred[c], 0.0, al)
        rgb[:, :, c] = np.where(al > 1e-3, pmc * 255.0 / np.maximum(al, 1e-3), 0.0)
    out = np.dstack([np.clip(rgb, 0, 255), al]).astype(np.uint8)
    return Image.fromarray(out, "RGBA")

for f, fr in zip(files, cropped):
    feather(fr).save(os.path.join(FEATHERED, f))
print(f"saved feathered frames: {len(cropped)}", flush=True)

meta = {"canvas_native": [cw, ch], "crop_box": [cx0, cy0, cx1 + 1, cy1 + 1],
        "opaque_ratio_min": min(ratios), "opaque_ratio_max": max(ratios),
        "blob_cleanup": blob_report}
with open(os.path.join(BASE, "build_meta_variants.json"), "w") as fp:
    json.dump(meta, fp, indent=2)
print("DONE stage2", BASE, flush=True)
