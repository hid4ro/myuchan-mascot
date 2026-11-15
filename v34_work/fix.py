#!/usr/bin/env python3
"""Remove enclosed pure-white leftover blobs from mascot assets.

Detection identical to detect.py (white core R,G,B>=246 & A>128; component
size >= 10; surrounded-by-opaque ring ratio > 0.55; bbox bottom y1 > 460).
Removal per frame:
- clear mask = qualifying components + fringe grown into adjacent
  near-pure-white opaque pixels (<=2 dilation steps, min(R,G,B)>=240,
  alpha>=200)
- alpha := 0 inside the clear mask
- 1px feather ring outside the mask: alpha *= 0.4, whitish pixels only
  (min(R,G,B)>=235); coloured character pixels are never touched
- RGB is never modified anywhere.
Re-encodes as animated WebP q80, identical frame count/order/durations.
Durations are parsed from the source file's ANMF chunks (PIL misreports
the last frame's duration as 0, so PIL info must not be used).
Optionally takes --extra extra_regions.json: {path: {frame: [[x0,y0,x1,y1],
...]}} — extra targeted clear regions (whitish pixels only, bbox dilated
by 3px) for remnants that only become detectable after re-encoding.
Usage: fix.py [--extra extra_regions.json] <file1.webp> [file2.webp ...]
"""
import json
import os
import struct
import sys

import numpy as np
from PIL import Image
from scipy import ndimage

MIN_COMP = 10
MIN_BBOX_Y1 = 460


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


def blob_mask(rgba: np.ndarray) -> np.ndarray:
    """Union mask of qualifying white-blob components in one RGBA frame."""
    a = rgba[..., 3]
    white = (
        (rgba[..., 0] >= 246)
        & (rgba[..., 1] >= 246)
        & (rgba[..., 2] >= 246)
        & (a > 128)
    )
    mask = np.zeros(white.shape, bool)
    if not white.any():
        return mask
    lab, n = ndimage.label(white)
    objs = ndimage.find_objects(lab)
    for i, sl in enumerate(objs, start=1):
        size = int((lab[sl] == i).sum())
        if size < MIN_COMP:
            continue
        y0 = max(sl[0].start - 1, 0)
        y1 = min(sl[0].stop + 1, rgba.shape[0])
        x0 = max(sl[1].start - 1, 0)
        x1 = min(sl[1].stop + 1, rgba.shape[1])
        comp = lab[y0:y1, x0:x1] == i
        dilated = ndimage.binary_dilation(comp, structure=np.ones((3, 3), bool))
        ring = dilated & ~comp
        ring_a = a[y0:y1, x0:x1][ring]
        ratio = float((ring_a > 128).mean()) if ring_a.size else 0.0
        if ratio > 0.55 and sl[0].stop > MIN_BBOX_Y1:
            mask |= lab == i
    return mask


def clear_frame(rgba: np.ndarray):
    """Return (new_rgba, cleared_px)."""
    mask = blob_mask(rgba)
    if not mask.any():
        return rgba, 0
    minc = rgba[..., :3].min(axis=2)
    growable = (minc >= 240) & (rgba[..., 3] >= 200)
    grown = mask.copy()
    for _ in range(2):
        dil = ndimage.binary_dilation(grown, structure=np.ones((3, 3), bool))
        new = dil & growable & ~grown
        if not new.any():
            break
        grown |= new
    cleared = int(grown.sum())
    out = rgba.copy()
    out[..., 3] = np.where(grown, 0, out[..., 3]).astype(np.uint8)
    ring = ndimage.binary_dilation(grown, structure=np.ones((3, 3), bool)) & ~grown
    ring &= minc >= 235
    if ring.any():
        cur = out[..., 3].astype(np.float32)
        cur[ring] *= 0.4
        out[..., 3] = cur.astype(np.uint8)
    return out, cleared


def apply_extra_regions(rgba: np.ndarray, boxes):
    """Clear whitish pixels (min RGB >= 225) inside boxes dilated by 3px."""
    if not boxes:
        return rgba, 0
    h, w = rgba.shape[:2]
    minc = rgba[..., :3].min(axis=2)
    region = np.zeros((h, w), bool)
    for x0, y0, x1, y1 in boxes:
        region[max(y0 - 3, 0) : min(y1 + 3, h), max(x0 - 3, 0) : min(x1 + 3, w)] = True
    target = region & (minc >= 225) & (rgba[..., 3] > 0)
    if not target.any():
        return rgba, 0
    out = rgba.copy()
    out[..., 3] = np.where(target, 0, out[..., 3]).astype(np.uint8)
    return out, int(target.sum())


def main():
    args = sys.argv[1:]
    extra = {}
    if args and args[0] == "--extra":
        with open(args[1]) as fh:
            extra = json.load(fh)
        args = args[2:]
    files = args
    stats = {}
    for path in files:
        durations = anmf_durations(path)
        im = Image.open(path)
        n = im.n_frames
        assert n == len(durations), (n, len(durations))
        frames = []
        total_cleared = 0
        changed_frames = 0
        max_cleared = 0
        file_extra = extra.get(path, {})
        for f in range(n):
            im.seek(f)
            frame = np.asarray(im.convert("RGBA")).copy()
            frame, cleared = clear_frame(frame)
            frame, extra_cleared = apply_extra_regions(frame, file_extra.get(str(f), []))
            cleared += extra_cleared
            if cleared:
                changed_frames += 1
                total_cleared += cleared
                max_cleared = max(max_cleared, cleared)
            frames.append(Image.fromarray(frame, "RGBA"))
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
            "changed_frames": changed_frames,
            "total_cleared_px": total_cleared,
            "max_cleared_px_one_frame": max_cleared,
            "frames": len(frames),
            "durations": durations,
            "total_ms": sum(durations),
        }
        print(
            f"{path}: frames={len(frames)} changed={changed_frames} max_cleared={max_cleared}",
            flush=True,
        )
    out = os.path.join(os.path.dirname(os.path.abspath(__file__)), "fix_stats.json")
    with open(out, "w") as fh:
        json.dump(stats, fh, indent=1)
    print("wrote", out)


if __name__ == "__main__":
    main()
