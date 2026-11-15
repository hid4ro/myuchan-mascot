"""White-fringe audit for mascot transparent animation assets (v3.5.3 prep).

Two fringe families are measured per sampled frame:

A) Remnant blobs (same signature as browser_redraw_work/defringe_r3.py):
   opaque near-white clusters in the lower-body zone (y>=440) that are
   actually leftover background inside concave notches.

B) Edge fringe (matte contamination): semi-transparent pixels adjacent to
   the opaque core whose color is near-white while the local solid interior
   is NOT near-white (so legit white hair is excluded via the local
   reference). On dark backgrounds these draw a white halo on the outline.

Usage:
  audit_fringe.py OUT.json FILE.webp [FILE.webp ...]
  audit_fringe.py OUT.json --dir DIR --glob 'mascot_*_transparent.webp'
Sampling: every 6th frame (all frames when n_frames <= 64).
"""
import json
import sys
import glob as globmod
import os

import numpy as np
from PIL import Image
from scipy import ndimage

ZONE_Y = 440  # blob search zone (below chin), same as defringe_r3.py


# ---------- A) remnant blobs (defringe_r3 detect_seed, verbatim logic) ----
def blob_seed(a):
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
        sizes = []
        for i in range(1, n + 1):
            c = lab == i
            if c.sum() < min_size:
                continue
            if min_meanmin is not None and mn[c].mean() < min_meanmin:
                continue
            out |= c
            sizes.append(int(c.sum()))
        return out, sizes

    seedA, sizesA = keep((alpha > 180) & (mn > 238) & (rng < 22), 15)
    seedB, sizesB = keep((alpha > 180) & (mn > 232) & (rng < 26), 8,
                         min_meanmin=242.5)
    seed = seedA | seedB
    return seed, sizesA + sizesB


# ---------- B) edge fringe -------------------------------------------------
def edge_suspects(a):
    alpha = a[..., 3].astype(np.float32)
    rgb = a[..., :3].astype(np.float32)
    mn = rgb.min(axis=2)
    rng = rgb.max(axis=2) - mn
    solid = alpha >= 200
    # local interior reference: premultiplied gaussian average of solid px
    w = solid.astype(np.float32)
    den = ndimage.gaussian_filter(w, sigma=6, mode="nearest")
    ref_min = np.full(alpha.shape, 255.0, np.float32)
    ok = den > 0.25
    if ok.any():
        mins = np.minimum(
            ndimage.gaussian_filter(rgb[..., 0] * w, sigma=6, mode="nearest"),
            np.minimum(
                ndimage.gaussian_filter(rgb[..., 1] * w, sigma=6, mode="nearest"),
                ndimage.gaussian_filter(rgb[..., 2] * w, sigma=6, mode="nearest"),
            ),
        )
        ref_min = np.where(ok, mins / np.maximum(den, 1e-6), 255.0)
    near_solid = ndimage.binary_dilation(solid, iterations=2)
    band = (alpha >= 8) & (alpha < 250) & near_solid
    suspect = band & (mn > 230) & (rng < 30) & (ref_min < 220)
    return suspect


def audit_file(path, step=6):
    im = Image.open(path)
    n = im.n_frames
    idxs = list(range(n)) if n <= 64 else list(range(0, n, step))
    blob_px = 0
    blob_clusters = []
    blob_frames = 0
    edge_counts = []
    worst_edge = (-1, -1)  # (frame, count)
    worst_blob = (-1, -1)
    for fi in idxs:
        im.seek(fi)
        a = np.array(im.convert("RGBA"))
        seed, sizes = blob_seed(a)
        spx = int(seed.sum())
        blob_px += spx
        if sizes:
            blob_clusters.extend(sizes)
            blob_frames += 1
            if spx > worst_blob[1]:
                worst_blob = (fi, spx)
        sus = edge_suspects(a)
        c = int(sus.sum())
        edge_counts.append(c)
        if c > worst_edge[1]:
            worst_edge = (fi, c)
    ec = np.array(edge_counts, dtype=np.float64)
    return {
        "file": os.path.basename(path),
        "frames_total": n,
        "frames_sampled": len(idxs),
        "blob_seed_px_sampled_total": blob_px,
        "blob_clusters": len(blob_clusters),
        "blob_max_cluster_px": max(blob_clusters) if blob_clusters else 0,
        "blob_frames_hit": blob_frames,
        "blob_worst_frame": worst_blob[0],
        "blob_worst_frame_px": worst_blob[1],
        "edge_suspect_px_avg": float(ec.mean()) if len(ec) else 0.0,
        "edge_suspect_px_max": int(ec.max()) if len(ec) else 0,
        "edge_worst_frame": worst_edge[0],
        "edge_frames_hit": int((ec > 0).sum()),
    }


def main():
    out_path = sys.argv[1]
    args = sys.argv[2:]
    files = []
    if args and args[0] == "--dir":
        d, pat = args[1], args[3]
        files = sorted(globmod.glob(os.path.join(d, pat)))
    else:
        files = args
    results = []
    for f in files:
        r = audit_file(f)
        results.append(r)
        print(f"{r['file']}: blob_px={r['blob_seed_px_sampled_total']} "
              f"clusters={r['blob_clusters']} max={r['blob_max_cluster_px']} "
              f"edge_avg={r['edge_suspect_px_avg']:.1f} "
              f"edge_max={r['edge_suspect_px_max']} "
              f"edge_frames={r['edge_frames_hit']}/{r['frames_sampled']}",
              flush=True)
    with open(out_path, "w") as fh:
        json.dump(results, fh, indent=1, ensure_ascii=False)
    print("saved", out_path)


if __name__ == "__main__":
    main()
