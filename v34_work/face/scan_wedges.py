#!/usr/bin/env python3
"""Scan all mascot assets for flat bright 'background sliver' components in
the head region (y < 580): candidate rembg leftovers in concave notches
(beside the eyes, ear base, hairline gaps).

Core: min(R,G,B) >= 240 and alpha > 150. Component size >= 12.
Recorded per component: size, bbox, centroid, RGB mean/std (flatness),
channel spread of the mean (neutrality), ring stats (transparent fraction,
dark fraction of opaque ring pixels).
Usage: scan_wedges.py <out.json> <file1.webp> [...]
"""
import json
import sys

import numpy as np
from PIL import Image
from scipy import ndimage

MIN_COMP = 12
HEAD_Y = 580


def scan_frame(fr):
    a = fr[..., 3].astype(int)
    minc = fr[..., :3].min(axis=2)
    white = (minc >= 240) & (a > 150)
    white[HEAD_Y:] = False
    if not white.any():
        return []
    lab, n = ndimage.label(white)
    if n == 0:
        return []
    out = []
    for i, sl in enumerate(ndimage.find_objects(lab), start=1):
        comp = lab[sl] == i
        size = int(comp.sum())
        if size < MIN_COMP:
            continue
        rgb = fr[sl][..., :3][comp].astype(float)
        mean = rgb.mean(axis=0)
        std = rgb.std(axis=0)
        y0 = max(sl[0].start - 2, 0)
        y1 = min(sl[0].stop + 2, fr.shape[0])
        x0 = max(sl[1].start - 2, 0)
        x1 = min(sl[1].stop + 2, fr.shape[1])
        comp_p = lab[y0:y1, x0:x1] == i
        dil = ndimage.binary_dilation(comp_p, structure=np.ones((3, 3), bool))
        ring = dil & ~comp_p
        sub = fr[y0:y1, x0:x1]
        ring_a = sub[..., 3][ring]
        ring_minc = sub[..., :3].min(axis=2)[ring]
        transp_frac = float((ring_a < 128).mean()) if ring_a.size else 0.0
        op = ring_a >= 128
        dark_frac = float((ring_minc[op] < 200).mean()) if op.any() else 0.0
        ys, xs = np.nonzero(lab == i)
        out.append(
            {
                "size": size,
                "bbox": [int(sl[1].start), int(sl[0].start), int(sl[1].stop), int(sl[0].stop)],
                "cx": round(float(xs.mean()), 1),
                "cy": round(float(ys.mean()), 1),
                "mean": [round(float(v), 1) for v in mean],
                "std": [round(float(v), 1) for v in std],
                "spread": round(float(mean.max() - mean.min()), 1),
                "ring_transp": round(transp_frac, 2),
                "ring_dark": round(dark_frac, 2),
            }
        )
    return out


def main():
    out_path = sys.argv[1]
    files = sys.argv[2:]
    result = {}
    for path in files:
        im = Image.open(path)
        n = im.n_frames
        hits = {}
        for f in range(n):
            im.seek(f)
            fr = np.asarray(im.convert("RGBA"))
            blobs = scan_frame(fr)
            if blobs:
                hits[f] = blobs
        result[path] = {"frames": n, "hits": hits}
        nb = sum(len(v) for v in hits.values())
        print(f"{path}: hit_frames={len(hits)} blobs={nb}", flush=True)
    with open(out_path, "w") as fh:
        json.dump(result, fh, indent=1)
    print("wrote", out_path)


if __name__ == "__main__":
    main()
