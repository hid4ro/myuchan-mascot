#!/usr/bin/env python3
"""Remove flat bright background slivers ('wedges') from the head region of
mascot assets. A qualifying component (per frame):
- core: min(R,G,B) >= 240 and alpha > 150, size >= 12, bbox top y < 580
- flat: per-channel RGB std <= 10
- notch context: ring transparent fraction > 0.03 OR ring dark fraction
  (opaque ring pixels with min RGB < 200) > 0.35
  (hair-shine cores are fully surrounded by bright hair and fail both)
Removal mirrors the proven tail fix: clear mask = component + fringe grown
into adjacent near-white opaque pixels (<=2 steps, min RGB >= 238,
alpha >= 180); alpha := 0 in mask; 1px feather ring (whitish only,
min RGB >= 235, alpha *= 0.4). RGB is never modified.
Re-encode: animated WebP q80, frame count/order/durations preserved
(durations parsed from ANMF chunks).
Usage: fix_face.py <file1.webp> [file2.webp ...]
Writes fix_face_stats.json next to this script.
"""
import json
import os
import struct
import sys

import numpy as np
from PIL import Image
from scipy import ndimage

MIN_COMP = 12
HEAD_Y = 580
MAX_STD = 10.0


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


def wedge_mask(fr):
    a = fr[..., 3].astype(int)
    minc = fr[..., :3].min(axis=2)
    white = (minc >= 240) & (a > 150)
    white[HEAD_Y:] = False
    mask = np.zeros(white.shape, bool)
    if not white.any():
        return mask
    lab, n = ndimage.label(white)
    if n == 0:
        return mask
    for i, sl in enumerate(ndimage.find_objects(lab), start=1):
        comp = lab[sl] == i
        size = int(comp.sum())
        if size < MIN_COMP:
            continue
        rgb = fr[sl][..., :3][comp].astype(float)
        if (rgb.std(axis=0) > MAX_STD).any():
            continue
        y0 = max(sl[0].start - 2, 0)
        y1 = min(sl[0].stop + 2, fr.shape[0])
        x0 = max(sl[1].start - 2, 0)
        x1 = min(sl[1].stop + 2, fr.shape[1])
        comp_p = lab[y0:y1, x0:x1] == i
        dil = ndimage.binary_dilation(comp_p, structure=np.ones((3, 3), bool))
        ring = dil & ~comp_p
        sub = fr[y0:y1, x0:x1]
        ring_a = sub[..., 3][ring]
        if ring_a.size == 0:
            continue
        transp_frac = float((ring_a < 128).mean())
        op = ring_a >= 128
        ring_minc = sub[..., :3].min(axis=2)[ring]
        dark_frac = float((ring_minc[op] < 200).mean()) if op.any() else 0.0
        if transp_frac > 0.03 or dark_frac > 0.35:
            mask |= lab == i
    return mask


def clear_frame(fr):
    mask = wedge_mask(fr)
    if not mask.any():
        return fr, 0
    minc = fr[..., :3].min(axis=2)
    growable = (minc >= 238) & (fr[..., 3] >= 180)
    grown = mask.copy()
    for _ in range(2):
        dil = ndimage.binary_dilation(grown, structure=np.ones((3, 3), bool))
        new = dil & growable & ~grown
        if not new.any():
            break
        grown |= new
    cleared = int(grown.sum())
    out = fr.copy()
    out[..., 3] = np.where(grown, 0, out[..., 3]).astype(np.uint8)
    ring = ndimage.binary_dilation(grown, structure=np.ones((3, 3), bool)) & ~grown
    ring &= minc >= 235
    if ring.any():
        cur = out[..., 3].astype(np.float32)
        cur[ring] *= 0.4
        out[..., 3] = cur.astype(np.uint8)
    return out, cleared


def main():
    files = sys.argv[1:]
    stats = {}
    for path in files:
        durations = anmf_durations(path)
        im = Image.open(path)
        n = im.n_frames
        assert n == len(durations), (n, len(durations))
        frames = []
        total_cleared = 0
        changed = 0
        max_cleared = 0
        for f in range(n):
            im.seek(f)
            frame = np.asarray(im.convert("RGBA")).copy()
            frame, cleared = clear_frame(frame)
            if cleared:
                changed += 1
                total_cleared += cleared
                max_cleared = max(max_cleared, cleared)
            frames.append(Image.fromarray(frame, "RGBA"))
        if changed:
            frames[0].save(
                path,
                save_all=True,
                append_images=frames[1:],
                duration=durations,
                loop=0,
                quality=80,
                method=4,
            )
        stats[path] = {
            "changed_frames": changed,
            "total_cleared_px": total_cleared,
            "max_cleared_px_one_frame": max_cleared,
            "frames": n,
            "total_ms": sum(durations),
        }
        print(f"{path}: changed={changed} total_cleared={total_cleared} max={max_cleared}", flush=True)
    out = os.path.join(os.path.dirname(os.path.abspath(__file__)), "fix_face_stats.json")
    with open(out, "w") as fh:
        json.dump(stats, fh, indent=1)
    print("wrote", out)


if __name__ == "__main__":
    main()
