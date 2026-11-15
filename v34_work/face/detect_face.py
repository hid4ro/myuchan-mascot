#!/usr/bin/env python3
"""Exploratory face-zone white-blob scan for mascot transparent webp assets.

Collects ALL pure-white components (R,G,B >= 246, alpha > 128) of size >= 5
whose bbox intersects the face band y in [40, 520] (whole face area: beside
both eyes, between the eyes and the forelock, hairline). Records per
component: size, bbox, centroid, surrounded-by-opaque ring ratio, ring mean
RGB (opaque ring pixels only), and fraction of ring that is transparent.
Classification is NOT done here; candidates are judged by visual inspection.
Usage: detect_face.py <out.json> <file1.webp> [file2.webp ...]
"""
import json
import struct
import sys

import numpy as np
from PIL import Image
from scipy import ndimage

MIN_COMP = 5
BAND_Y0, BAND_Y1 = 40, 520


def anmf_durations(path):
    data = open(path, "rb").read()
    assert data[:4] == b"RIFF" and data[8:12] == b"WEBP"
    pos = 12
    durs = []
    while pos + 8 <= len(data):
        fourcc = data[pos : pos + 4]
        size = struct.unpack("<I", data[pos + 4 : pos + 8])[0]
        if fourcc == b"ANMF":
            chunk = data[pos + 8 : pos + 8 + size]
            durs.append(chunk[12] | (chunk[13] << 8) | (chunk[14] << 16))
        pos += 8 + size + (size & 1)
    return durs


def scan_frame(rgba):
    a = rgba[..., 3]
    white = (
        (rgba[..., 0] >= 246)
        & (rgba[..., 1] >= 246)
        & (rgba[..., 2] >= 246)
        & (a > 128)
    )
    if not white.any():
        return []
    lab, n = ndimage.label(white)
    if n == 0:
        return []
    out = []
    objs = ndimage.find_objects(lab)
    for i, sl in enumerate(objs, start=1):
        y0b, y1b = sl[0].start, sl[0].stop
        if y1b < BAND_Y0 or y0b > BAND_Y1:
            continue
        comp = lab[sl] == i
        size = int(comp.sum())
        if size < MIN_COMP:
            continue
        y0 = max(y0b - 1, 0)
        y1 = min(y1b + 1, rgba.shape[0])
        x0 = max(sl[1].start - 1, 0)
        x1 = min(sl[1].stop + 1, rgba.shape[1])
        comp_p = lab[y0:y1, x0:x1] == i
        dilated = ndimage.binary_dilation(comp_p, structure=np.ones((3, 3), bool))
        ring = dilated & ~comp_p
        sub = rgba[y0:y1, x0:x1]
        ring_a = sub[..., 3][ring]
        opaque = ring_a > 128
        ratio = float(opaque.mean()) if ring_a.size else 0.0
        if opaque.any():
            ring_rgb = sub[..., :3][ring][opaque].mean(axis=0).round(1).tolist()
        else:
            ring_rgb = None
        ys, xs = np.nonzero(lab == i)
        out.append(
            {
                "size": size,
                "bbox": [int(sl[1].start), int(y0b), int(sl[1].stop), int(y1b)],
                "cx": round(float(xs.mean()), 1),
                "cy": round(float(ys.mean()), 1),
                "ratio": round(ratio, 3),
                "ring_rgb": ring_rgb,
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
        durations = anmf_durations(path)
        assert len(durations) == n, (path, len(durations), n)
        hits = {}
        for f in range(n):
            im.seek(f)
            frame = np.asarray(im.convert("RGBA"))
            blobs = scan_frame(frame)
            if blobs:
                hits[f] = blobs
        result[path] = {
            "frames": n,
            "hit_frames": len(hits),
            "n_blobs": sum(len(v) for v in hits.values()),
            "max_blob": max((b["size"] for bs in hits.values() for b in bs), default=0),
            "hits": hits,
        }
        print(
            f"{path}: frames={n} hit_frames={len(hits)} blobs={result[path]['n_blobs']} max={result[path]['max_blob']}",
            flush=True,
        )
    with open(out_path, "w") as fh:
        json.dump(result, fh, indent=1)
    print("wrote", out_path)


if __name__ == "__main__":
    main()
