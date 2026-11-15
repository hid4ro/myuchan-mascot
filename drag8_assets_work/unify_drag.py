"""Stage 3 for drag8: final_feathered/ masters (native 960x960) -> shared
780x779 canvas, ONE transform for all three phases, original frame order
and 24fps timing preserved (no ping-pong build, no 83ms retiming).

Placement: ONE shared transform for all phases, fitted so the union bbox
of ALL frames of ALL phases fits inside the canvas with a small margin,
at the largest possible scale. NOTE: the canonical anchor used by
unify_variants.py (default pose matched to (184,22)-(616,699), scale
~0.996) is geometrically impossible for this take: drag8's dangle rises
~92 native px above the sitting pose and hangs ~132 px below it, so the
union is 903 native px tall vs the 779 px canvas; the canonical anchor's
no-clip limit would crush the scale to 0.239. Union-fit (scale ~0.85)
keeps every contour unclipped; the default pose renders at ~85% of the
canonical size, horizontally near-canonical (x~191 vs 184).

Color math copied from unify_variants.py (float32 premultiplied affine,
exact inverse un-premultiply). Encode: PIL save_all, quality=80,
method=4, alpha_quality default (100 = lossless alpha), loop=0.
Per-frame durations use cumulative rounding of 1000/24 ms so each
phase's total duration matches the source MP4 to <1 ms.
"""
import os, json
import numpy as np
from PIL import Image

WORK = os.path.expanduser("~/workspace/mascot-apk/drag8_assets_work")
ASSETS = os.path.expanduser("~/workspace/mascot-apk/animation_assets")
CW, CH = 780, 779
TARGET_ORIGIN = (184, 22)
TARGET_SIZE = (432, 677)
Q = 80
FPS = 24

PHASES = [("grab", "mascot_drag_grab_transparent.webp"),
          ("move", "mascot_drag_move_transparent.webp"),
          ("release", "mascot_drag_release_transparent.webp")]


def load(folder):
    files = sorted(f for f in os.listdir(folder) if f.endswith(".png"))
    return [Image.open(os.path.join(folder, f)).convert("RGBA") for f in files]


def bbox_alpha(img, thr=10):
    a = np.asarray(img)[:, :, 3]
    ys, xs = np.where(a > thr)
    if len(xs) == 0:
        return None
    return (int(xs.min()), int(ys.min()), int(xs.max()) + 1, int(ys.max()) + 1)


def transform_frame(img, s, t):
    a = np.asarray(img).astype(np.float32)
    alpha = a[:, :, 3]
    a01 = alpha / 255.0
    pm = [a[:, :, c] * a01 for c in range(3)] + [alpha]
    coeff = (1.0 / s, 0.0, -t[0] / s, 0.0, 1.0 / s, -t[1] / s)
    chans = []
    for ch in pm:
        ci = Image.fromarray(ch, mode="F")
        chans.append(np.asarray(
            ci.transform((CW, CH), Image.AFFINE, coeff, resample=Image.BICUBIC)
        ).astype(np.float32))
    al = np.clip(chans[3], 0.0, 255.0)
    rgb = np.zeros((CH, CW, 3), dtype=np.float32)
    for c in range(3):
        pmc = np.clip(chans[c], 0.0, al)
        rgb[:, :, c] = np.where(al > 1e-3, pmc * 255.0 / np.maximum(al, 1e-3), 0.0)
    out = np.dstack([np.clip(rgb, 0, 255), al]).astype(np.uint8)
    return Image.fromarray(out, "RGBA")


def durations(n):
    return [int(round((i + 1) * 1000 / FPS) - round(i * 1000 / FPS)) for i in range(n)]


masters = {}
for name, _ in PHASES:
    masters[name] = load(os.path.join(WORK, name, "final_feathered"))
    print(f"{name}: {len(masters[name])} masters {masters[name][0].size}", flush=True)

# reference: release last frame = default pose (for reporting)
b0 = bbox_alpha(masters["release"][-1])
bw, bh = b0[2] - b0[0], b0[3] - b0[1]
s_canonical = (TARGET_SIZE[0] / bw + TARGET_SIZE[1] / bh) / 2.0

ub = [10 ** 9, 10 ** 9, -1, -1]
for name, _ in PHASES:
    for f in masters[name]:
        b = bbox_alpha(f)
        ub[0] = min(ub[0], b[0]); ub[1] = min(ub[1], b[1])
        ub[2] = max(ub[2], b[2]); ub[3] = max(ub[3], b[3])
uw, uh = ub[2] - ub[0], ub[3] - ub[1]
MARGIN = 6
s_used = min((CW - 2 * MARGIN) / uw, (CH - 2 * MARGIN) / uh)
t = ((CW - s_used * uw) / 2.0 - s_used * ub[0],
     (CH - s_used * uh) / 2.0 - s_used * ub[1])
ref_rendered = (round(s_used * b0[0] + t[0]), round(s_used * b0[1] + t[1]),
                round(s_used * b0[2] + t[0]), round(s_used * b0[3] + t[1]))
print(f"ref bbox (release last)={b0} ({bw}x{bh}); union={ub} ({uw}x{uh}); "
      f"s_canonical={s_canonical:.4f} -> union-fit scale={s_used:.6f} "
      f"offset=({t[0]:.2f},{t[1]:.2f}); ref pose renders at {ref_rendered} "
      f"(canonical (184,22,616,699))", flush=True)

report = {"scale": s_used, "offset": t, "ref_bbox": b0, "union_bbox": ub,
          "s_canonical": s_canonical, "ref_rendered_bbox": ref_rendered,
          "placement": "union-fit, margin 6", "phases": {}}
for name, out_name in PHASES:
    unified = [transform_frame(f, s_used, t) for f in masters[name]]
    durs = durations(len(unified))
    out_path = os.path.join(ASSETS, out_name)
    unified[0].save(out_path, format="WEBP", save_all=True,
                    append_images=unified[1:], duration=durs, loop=0,
                    quality=Q, method=4)
    size = os.path.getsize(out_path)
    print(f"{name}: {out_path} {size} bytes, {len(unified)} frames, "
          f"total {sum(durs)} ms", flush=True)
    report["phases"][name] = {"file": out_name, "bytes": size,
                              "frames": len(unified), "total_ms": sum(durs)}
    # stash unified frames for the QC contact sheets
    udir = os.path.join(WORK, name, "unified")
    os.makedirs(udir, exist_ok=True)
    for i, fr in enumerate(unified):
        fr.save(os.path.join(udir, f"frame_{i+1:04d}.png"))

with open(os.path.join(WORK, "unify_report.json"), "w") as fp:
    json.dump(report, fp, indent=2)
print("DONE stage3 drag", flush=True)
