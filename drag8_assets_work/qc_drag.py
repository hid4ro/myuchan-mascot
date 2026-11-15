"""QC for the drag8 transparent WebPs: fresh decode of every frame,
ANMF duration audit, alpha sanity vs the pre-encode unified PNGs, edge
margins, white-fringe metric (with an existing asset as reference), and
dark-background contact sheets saved next to this script.
"""
import os, struct, json
import numpy as np
from PIL import Image, ImageDraw

WORK = os.path.expanduser("~/workspace/mascot-apk/drag8_assets_work")
ASSETS = os.path.expanduser("~/workspace/mascot-apk/animation_assets")
DARK = (43, 42, 49)
EXPECT = {"grab": (13, 542), "move": (65, 2708), "release": (125, 5208)}
FILES = {"grab": "mascot_drag_grab_transparent.webp",
         "move": "mascot_drag_move_transparent.webp",
         "release": "mascot_drag_release_transparent.webp"}


def anmf_durations(path):
    data = open(path, "rb").read()
    pos, durs = 12, []
    while pos + 8 <= len(data):
        fourcc = data[pos:pos + 4]
        size = struct.unpack("<I", data[pos + 4:pos + 8])[0]
        if fourcc == b"ANMF":
            durs.append(int.from_bytes(data[pos + 8 + 12:pos + 8 + 15], "little"))
        pos += 8 + size + (size & 1)
    return durs


def fringe_stats(rgba):
    a = rgba[:, :, 3].astype(int)
    semi = (a > 10) & (a < 250)
    if semi.sum() == 0:
        return 0.0, 0
    rgb = rgba[:, :, :3].astype(int)
    near_white = semi & (rgb[:, :, 0] > 240) & (rgb[:, :, 1] > 240) & (rgb[:, :, 2] > 240)
    return float(near_white.sum() / semi.sum()), int(semi.sum())


report = {}
for name, fname in FILES.items():
    path = os.path.join(ASSETS, fname)
    durs = anmf_durations(path)
    im = Image.open(path)
    n = im.n_frames
    udir = os.path.join(WORK, name, "unified")
    ratios, core_ratios, margins = [], [], [780, 779, 780, 779]
    fringe_fracs, alpha_max_diff = [], 0
    frames_dec = []
    for i in range(n):
        im.seek(i)
        fr = im.convert("RGBA")
        frames_dec.append(fr)
        arr = np.asarray(fr)
        a = arr[:, :, 3]
        ratios.append(float((a > 10).mean()))
        core_ratios.append(float((a > 250).mean()))
        ys, xs = np.where(a > 10)
        margins[0] = min(margins[0], int(xs.min())); margins[1] = min(margins[1], int(ys.min()))
        margins[2] = min(margins[2], 780 - int(xs.max()) - 1); margins[3] = min(margins[3], 779 - int(ys.max()) - 1)
        ff, _ = fringe_stats(arr)
        fringe_fracs.append(ff)
        uni = np.asarray(Image.open(os.path.join(udir, f"frame_{i+1:04d}.png")).convert("RGBA"))
        alpha_max_diff = max(alpha_max_diff, int(np.abs(uni[:, :, 3].astype(int) - a.astype(int)).max()))
    exp_n, exp_ms = EXPECT[name]
    entry = {
        "file": fname, "bytes": os.path.getsize(path),
        "canvas": list(im.size), "n_frames": n, "expect_frames": exp_n,
        "dur_total_ms": sum(durs), "expect_ms": exp_ms,
        "dur_set": sorted(set(durs)),
        "ratio_a>10_min/max": [round(min(ratios), 4), round(max(ratios), 4)],
        "ratio_a>250_min/max": [round(min(core_ratios), 4), round(max(core_ratios), 4)],
        "min_margins_LTRB": margins,
        "fringe_nearwhite_frac_mean": round(float(np.mean(fringe_fracs)), 5),
        "fringe_nearwhite_frac_max": round(max(fringe_fracs), 5),
        "alpha_max_diff_vs_preencode": alpha_max_diff,
    }
    report[name] = entry
    print(json.dumps(entry, ensure_ascii=False), flush=True)

    # ---- dark-bg contact sheet ----
    if name == "grab":
        idx = list(range(n))
    elif name == "move":
        idx = sorted(set(int(v) for v in np.linspace(0, n - 1, 10)))
    else:
        idx = sorted(set(int(v) for v in np.linspace(0, n - 1, 12)))
    cell_w, cell_h, label_h = 260, 260, 18
    cols = 5
    rows = (len(idx) + cols - 1) // cols
    sheet = Image.new("RGB", (cols * cell_w, rows * (cell_h + label_h)), DARK)
    dr = ImageDraw.Draw(sheet)
    for k, i in enumerate(idx):
        bg = Image.new("RGBA", frames_dec[i].size, DARK + (255,))
        bg.alpha_composite(frames_dec[i])
        thumb = bg.convert("RGB")
        thumb.thumbnail((cell_w, cell_h))
        x = (k % cols) * cell_w; y = (k // cols) * (cell_h + label_h)
        sheet.paste(thumb, (x, y))
        dr.text((x + 6, y + cell_h + 3), f"f{i+1}", fill=(255, 255, 120))
    sheet_path = os.path.join(WORK, f"qc_sheet_{name}.png")
    sheet.save(sheet_path)
    print(f"sheet: {sheet_path} frames {idx}", flush=True)

# reference fringe level from an existing canonical asset (first 12 frames)
ref = Image.open(os.path.join(ASSETS, "mascot_idle_transparent.webp"))
fracs = []
for i in range(12):
    ref.seek(i)
    ff, _ = fringe_stats(np.asarray(ref.convert("RGBA")))
    fracs.append(ff)
print(f"reference idle fringe near-white frac (12f): mean={np.mean(fracs):.5f} max={max(fracs):.5f}", flush=True)
report["reference_idle_fringe"] = {"mean": round(float(np.mean(fracs)), 5),
                                   "max": round(max(fracs), 5)}
with open(os.path.join(WORK, "qc_report.json"), "w") as fp:
    json.dump(report, fp, indent=2)
print("QC DONE", flush=True)
