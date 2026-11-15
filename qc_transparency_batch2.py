"""Independent fresh-decode QC for transparency batch 2 (13 new assets)."""
import os, json
import numpy as np
from PIL import Image

ASSETS = os.path.expanduser("~/workspace/mascot-apk/animation_assets")
ITEMS = [
    ("mascot_idle_yawn_r4_transparent.webp", 120),
    ("mascot_working_scan_transparent.webp", 120),
    ("mascot_working_tap_transparent.webp", 120),
    ("mascot_working_focus_transparent.webp", 120),
    ("mascot_working_patapata_transparent.webp", 120),
    ("mascot_visit_r4_transparent.webp", 120),
    ("mascot_visit_r5_transparent.webp", 120),
    ("mascot_working_tailgaze_transparent.webp", 120),
    ("mascot_browser_wait_transparent.webp", 120),
    ("mascot_browser_tap_transparent.webp", 120),
    ("mascot_browser_wait_r2_transparent.webp", 118),
    ("mascot_browser_scroll_transparent.webp", 120),
    ("mascot_working_typing_redraw_transparent.webp", 120),
]

def bbox_alpha(a, thr=10):
    ys, xs = np.where(a > thr)
    if len(xs) == 0: return None
    return (int(xs.min()), int(ys.min()), int(xs.max()) + 1, int(ys.max()) + 1)

results = {}
for name, masters in ITEMS:
    path = os.path.join(ASSETS, name)
    dec = Image.open(path)
    n = dec.n_frames
    exp = 2 * masters - 2
    frames = []
    ratios = []
    corners_ok = True
    f0b = None
    margins = [780, 779, 780, 779]
    for i in range(n):
        dec.seek(i)
        fr = dec.convert("RGBA")
        frames.append(fr)
        a = np.asarray(fr)[:, :, 3]
        ratios.append(float((a > 10).mean()))
        if a[0, 0] or a[0, -1] or a[-1, 0] or a[-1, -1]:
            corners_ok = False
        b = bbox_alpha(a)
        if i == 0: f0b = b
        margins[0] = min(margins[0], b[0]); margins[1] = min(margins[1], b[1])
        margins[2] = min(margins[2], 780 - b[2]); margins[3] = min(margins[3], 779 - b[3])
    # ping-pong symmetry: seq[M+j] should equal seq[M-2-j] (same master)
    pp = {}
    for j in (0, (masters - 2) // 2, masters - 3):
        x = np.asarray(frames[masters + j]).astype(int)
        y = np.asarray(frames[masters - 2 - j]).astype(int)
        pp[f"j{j}"] = round(float(np.abs(x - y).mean()), 3)
    results[name] = {
        "bytes": os.path.getsize(path), "frames": n, "expected_frames": exp,
        "frames_ok": n == exp, "size": list(dec.size),
        "opaque_ratio_min": round(min(ratios), 4), "opaque_ratio_max": round(max(ratios), 4),
        "opaque_ratio_mean": round(float(np.mean(ratios)), 4),
        "corners_transparent": corners_ok, "frame0_bbox": f0b,
        "min_margins_LTRB": margins, "pingpong_pair_meanabsdiff": pp,
    }
    print(name, json.dumps(results[name]), flush=True)

with open(os.path.expanduser("~/workspace/mascot-apk/qc_transparency_batch2.json"), "w") as f:
    json.dump(results, f, indent=2)
print("QC DONE")
