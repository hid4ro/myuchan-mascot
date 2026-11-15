"""General defringe for mascot transparent assets (v3.5.3).

Two fixes, both local and color-conservative, in the same math family as
browser_redraw_work/defringe_r3.py and feather_stage2b.py:

1) Remnant blobs: opaque near-white background leftovers inside concave
   notches (lower-body zone). Detected with the exact defringe_r3 seed
   logic; the blob becomes a feathered transparent hole whose rim carries
   local fur color instead of white (alpha reduced, RGB blended to fur
   reference).

2) Edge fringe: semi-transparent pixels adjacent to the opaque core whose
   stored color is near-white while the local solid interior is NOT
   near-white (mat white contamination). RGB is blended toward the local
   solid-fur reference through a soft mask; ALPHA IS NOT TOUCHED, so the
   silhouette and the v3.5.2 size fit are preserved exactly.

Re-encode: quality=80, method=4, loop=0 (unify_variants.py parameters),
per-frame durations copied from the source file.

Usage: defringe_general.py IN.webp OUT.webp [--report REPORT.json]
"""
import json
import sys

import numpy as np
from PIL import Image
from scipy import ndimage

ZONE_Y = 440


# ---- shared: local solid-fur reference (premultiplied local average) ----
def fur_reference(a):
    alpha = a[..., 3].astype(np.float32)
    rgb = a[..., :3].astype(np.float32)
    mn = rgb.min(axis=2)
    solid_fur = ((alpha > 200) & (mn < 215)).astype(np.float32)
    ref = np.zeros_like(rgb)
    for c in range(3):
        num = ndimage.gaussian_filter(rgb[..., c] * solid_fur, sigma=5,
                                      mode="nearest")
        den = ndimage.gaussian_filter(solid_fur, sigma=5, mode="nearest")
        ref[..., c] = np.where(den > 0.02, num / np.maximum(den, 1e-6), 177.0)
    return ref


# ---- 1) remnant blobs (defringe_r3 logic) --------------------------------
def detect_seed(a):
    alpha = a[..., 3]
    rgb = a[..., :3]
    mn = rgb.min(axis=2)
    rng = rgb.max(axis=2) - mn
    seed = np.zeros(alpha.shape, bool)

    def keep(mask, min_size, min_meanmin=None):
        m = mask.copy()
        m[:ZONE_Y, :] = False
        lab, n = ndimage.label(m)
        out = np.zeros_like(m)
        for i in range(1, n + 1):
            c = lab == i
            if c.sum() < min_size:
                continue
            if min_meanmin is not None and mn[c].mean() < min_meanmin:
                continue
            out |= c
        return out

    seed |= keep((alpha > 180) & (mn > 238) & (rng < 22), 15)
    seed |= keep((alpha > 180) & (mn > 232) & (rng < 26), 8, min_meanmin=242.5)
    return seed


def grow_blob(seed, a):
    alpha = a[..., 3]
    rgb = a[..., :3]
    mn = rgb.min(axis=2)
    rng = rgb.max(axis=2) - mn
    rim = (alpha > 40) & (mn > 215) & (rng < 30)
    grown = seed | (rim & ndimage.binary_dilation(seed, iterations=2))
    grown |= ndimage.binary_dilation(seed, iterations=1) & (alpha > 0)
    return grown


def fix_blob(a, ref, seed=None):
    if seed is None:
        seed = detect_seed(a)
    if not seed.any():
        return a, 0
    grown = grow_blob(seed, a)
    ys, xs = np.where(grown)
    y0, y1 = max(0, ys.min() - 12), min(a.shape[0], ys.max() + 13)
    x0, x1 = max(0, xs.min() - 12), min(a.shape[1], xs.max() + 13)
    win = a[y0:y1, x0:x1].astype(np.float32)
    ms = ndimage.gaussian_filter(grown[y0:y1, x0:x1].astype(np.float32),
                                 sigma=1.0, mode="nearest")
    ms = np.clip(ms, 0.0, 1.0)
    r = ref[y0:y1, x0:x1]
    for c in range(3):
        win[..., c] = win[..., c] * (1 - ms) + r[..., c] * ms
    win[..., 3] = win[..., 3] * (1 - ms)
    out = a.copy()
    out[y0:y1, x0:x1] = np.clip(win, 0, 255).astype(np.uint8)
    return out, int(seed.sum())


# ---- 2) edge fringe --------------------------------------------------------
def edge_suspect_mask(a):
    alpha = a[..., 3].astype(np.float32)
    rgb = a[..., :3].astype(np.float32)
    mn = rgb.min(axis=2)
    rng = rgb.max(axis=2) - mn
    solid = alpha >= 200
    w = solid.astype(np.float32)
    den = ndimage.gaussian_filter(w, sigma=6, mode="nearest")
    mins = np.minimum(
        ndimage.gaussian_filter(rgb[..., 0] * w, sigma=6, mode="nearest"),
        np.minimum(
            ndimage.gaussian_filter(rgb[..., 1] * w, sigma=6, mode="nearest"),
            ndimage.gaussian_filter(rgb[..., 2] * w, sigma=6, mode="nearest"),
        ),
    )
    ref_min = np.where(den > 0.25, mins / np.maximum(den, 1e-6), 255.0)
    near_solid = ndimage.binary_dilation(solid, iterations=2)
    band = (alpha >= 8) & (alpha < 250) & near_solid
    return band & (mn > 230) & (rng < 30) & (ref_min < 220)


def fix_edge(a, ref):
    sus = edge_suspect_mask(a)
    n = int(sus.sum())
    if n == 0:
        return a, 0
    soft = ndimage.gaussian_filter(
        ndimage.binary_dilation(sus, iterations=1).astype(np.float32),
        sigma=1.0, mode="nearest")
    soft = np.clip(soft, 0.0, 1.0)
    # apply only where it matters: suspect pixels and their immediate rim
    zone = ndimage.binary_dilation(sus, iterations=2)
    ms = np.where(zone, soft, 0.0)
    out = a.astype(np.float32)
    for c in range(3):
        out[..., c] = out[..., c] * (1 - ms) + ref[..., c] * ms
    return np.clip(out, 0, 255).astype(np.uint8), n


def fix_frame(a, mode="both"):
    nblob = nedge = 0
    if mode in ("both", "blob"):
        seed = detect_seed(a)
        if seed.any():
            ref = fur_reference(a)
            a, nblob = fix_blob(a, ref, seed)
    if mode in ("both", "edge"):
        ref = fur_reference(a)
        a, nedge = fix_edge(a, ref)
    return a, nblob, nedge


def main():
    src, dst = sys.argv[1], sys.argv[2]
    report_path = None
    if "--report" in sys.argv:
        report_path = sys.argv[sys.argv.index("--report") + 1]
    mode = "both"
    if "--mode" in sys.argv:
        mode = sys.argv[sys.argv.index("--mode") + 1]
    im = Image.open(src)
    n = im.n_frames
    durations = []
    frames, report = [], []
    for fi in range(n):
        im.seek(fi)
        durations.append(im.info.get("duration", 83))
        a = np.array(im.convert("RGBA"))
        fixed, nblob, nedge = fix_frame(a, mode)
        if nblob or nedge:
            report.append({"frame": fi, "blob_px": nblob, "edge_px": nedge})
        frames.append(Image.fromarray(fixed, "RGBA"))
        if (fi + 1) % 60 == 0:
            print(f"[{fi+1}/{n}] processed", flush=True)
    quality = 80
    for a in sys.argv:
        if a.startswith("--quality="):
            quality = int(a.split("=")[1])
    frames[0].save(dst, format="WEBP", save_all=True,
                   append_images=frames[1:], duration=durations, loop=0,
                   quality=quality, method=4)
    print("fixed frames:", report)
    print("saved", dst)
    if report_path:
        with open(report_path, "w") as fh:
            json.dump({"src": src, "dst": dst, "frames": report}, fh, indent=1)


if __name__ == "__main__":
    main()
