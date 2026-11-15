"""Defringe fix for mascot_browser_redraw_transparent.webp.

Problem: in a few frames, patches of the original white background enclosed in
concave notches (mainly the tail curl) survived rembg as fully opaque
near-white areas. On a dark/colored background they show as stark white
blobs/fringes at the tail. The user spotted them; the transparency QC missed
them because it only measured the outer edge band.

Fix (local only, per affected frame):
  1. Seed = clusters of opaque near-white pixels in the lower-body zone
     (y>=440) matching the remnant signature (two threshold classes).
  2. Grow the seed into the adjacent whitish blended rim.
  3. Soft mask Ms = gaussian(seed_grown, sigma=1.0); alpha *= (1-Ms) and
     RGB is blended toward the local solid-fur reference color by Ms
     (premultiplied-style local average, same math family as
     feather_stage2b.py). The patch becomes a feathered transparent hole
     whose remaining rim carries fur color, not white.
  4. Re-encode with the exact unify_variants.py parameters
     (quality=80, method=4, duration=83, loop=0). Frame count, canvas and
     ping-pong order are untouched.

Usage: defringe_r3.py IN.webp OUT.webp
"""
import sys
import numpy as np
from PIL import Image
from scipy import ndimage

SRC, DST = sys.argv[1], sys.argv[2]
ZONE_Y = 420  # lowered from 440: chest wedge starts at y=434; face fur clusters are y<300, still protected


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

    # class A: strict per-pixel purity, >=15px (catches f53-57, f85, f94)
    seed |= keep((alpha > 180) & (mn > 238) & (rng < 22), 15)
    # class B: slightly looser pixels, cluster purity by mean (catches the
    # softer instances of the main patch)
    seed |= keep((alpha > 180) & (mn > 232) & (rng < 26), 8, min_meanmin=242.5)
    return seed


def grow(seed, a):
    alpha = a[..., 3]
    rgb = a[..., :3]
    mn = rgb.min(axis=2)
    rng = rgb.max(axis=2) - mn
    rim = (alpha > 40) & (mn > 215) & (rng < 30)
    grown = seed | (rim & ndimage.binary_dilation(seed, iterations=2))
    grown |= ndimage.binary_dilation(seed, iterations=1) & (alpha > 0)
    return grown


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


def fix_frame(a):
    seed = detect_seed(a)
    if not seed.any():
        return a, 0
    grown = grow(seed, a)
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
    return out, int(seed.sum())


def main():
    im = Image.open(SRC)
    n = im.n_frames
    frames, report = [], []
    for fi in range(n):
        im.seek(fi)
        a = np.array(im.convert("RGBA"))
        fixed, nseed = fix_frame(a)
        if nseed:
            report.append((fi, nseed))
        frames.append(Image.fromarray(fixed, "RGBA"))
        if (fi + 1) % 60 == 0:
            print(f"[{fi+1}/{n}] processed", flush=True)
    frames[0].save(DST, format="WEBP", save_all=True, append_images=frames[1:],
                   duration=83, loop=0, quality=80, method=4)
    print("fixed frames (index, seed px):", report)
    print("saved", DST)


if __name__ == "__main__":
    main()
