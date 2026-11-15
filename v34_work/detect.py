#!/usr/bin/env python3
"""White-blob detector for mascot transparent webp assets.

Final criteria (validated 2026-11-15 against the original inspection counts
and by visual inspection of marked frames):
- pure-white core: R,G,B >= 246 and alpha > 128
- component size >= 10 px
- "surrounded ratio" (fraction of the component's surrounding ring pixels
  that are opaque) > 0.55
- component bounding-box bottom y1 > 460 (lower-body / tail zone; the
  character's own white head fur sits at cy<=330 and must never be flagged)
Usage: detect.py <out.json> <file1.webp> [file2.webp ...]
"""
import json
import struct
import sys

import numpy as np
from PIL import Image
from scipy import ndimage

MIN_COMP = 10  # ignore specks smaller than this
MIN_BBOX_Y1 = 460  # blob must reach into the lower-body / tail zone


def anmf_durations(path):
    """True per-frame durations from ANMF chunks (PIL misreports the last
    frame's duration as 0)."""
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


def detect_frame(rgba: np.ndarray):
    """Return list of blob dicts for one RGBA frame (H,W,4 uint8)."""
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
    blobs = []
    objs = ndimage.find_objects(lab)
    for i, sl in enumerate(objs, start=1):
        comp = lab[sl] == i
        size = int(comp.sum())
        if size < MIN_COMP:
            continue
        dilated = ndimage.binary_dilation(comp, structure=np.ones((3, 3), bool))
        ring = dilated & ~comp
        if ring.sum() == 0:
            continue
        # ring coordinates in the full frame
        sub_a = a[sl]
        # build ring alpha values: need ring mapped onto the slice grid;
        # dilation was computed on the slice, but true ring may extend
        # outside the slice by 1px. Pad approach: recompute on padded slice.
        blobs.append(
            {
                "size": size,
                "bbox": [int(sl[1].start), int(sl[0].start), int(sl[1].stop), int(sl[0].stop)],
                "_sl": sl,
                "_label": i,
            }
        )
    # surrounded ratio computed properly with padding per component
    out = []
    for b in blobs:
        sl = b.pop("_sl")
        i = b.pop("_label")
        y0 = max(sl[0].start - 1, 0)
        y1 = min(sl[0].stop + 1, rgba.shape[0])
        x0 = max(sl[1].start - 1, 0)
        x1 = min(sl[1].stop + 1, rgba.shape[1])
        comp = lab[y0:y1, x0:x1] == i
        dilated = ndimage.binary_dilation(comp, structure=np.ones((3, 3), bool))
        ring = dilated & ~comp
        ring_a = a[y0:y1, x0:x1][ring]
        ratio = float((ring_a > 128).mean()) if ring_a.size else 0.0
        b["ratio"] = round(ratio, 3)
        ys, xs = np.nonzero(lab == i)
        b["cy"] = round(float(ys.mean()), 1)
        b["cx"] = round(float(xs.mean()), 1)
        if ratio > 0.55 and b["bbox"][3] > MIN_BBOX_Y1:
            out.append(b)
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
            blobs = detect_frame(frame)
            if blobs:
                hits[f] = blobs
        result[path] = {
            "frames": n,
            "durations": durations,
            "total_ms": sum(durations),
            "hit_frames": len(hits),
            "max_blob": max((b["size"] for bs in hits.values() for b in bs), default=0),
            "hits": hits,
        }
        print(
            f"{path}: frames={n} hit_frames={len(hits)} max_blob={result[path]['max_blob']}",
            flush=True,
        )
    with open(out_path, "w") as fh:
        json.dump(result, fh, indent=1)
    print("wrote", out_path)


if __name__ == "__main__":
    main()
