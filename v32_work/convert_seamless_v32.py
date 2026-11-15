"""v3.1 (2026-11-15): convert the 24 ping-pong assets to one-direction
seamless loops, following add_loop_crossfade.py's established method.

For each ping-pong WebP (frames = seq + reversed(seq) minus endpoints):
  forward = first (N+2)//2 frames (the original one-direction sequence)
  blends  = premultiplied-RGBA crossfade frames from forward[-1] to
            forward[0], t = k/(B+1), k=1..B  (B=10 @83ms, B=8 @100ms,
            matching add_loop_crossfade.py's working/idle precedents)
  output  = forward + blends, same per-frame duration, q80, loop=0

Excluded (already seamless loops, kept as-is per user preference):
  mascot_working_transparent.webp (anim_work_main)
  mascot_normal3_transparent.webp (anim_msg_normal3)
  mascot_visit_transparent.webp   (anim_cat_visit)

Writes the canonical file in animation_assets/ and copies it to the app's
res/drawable-nodpi/ under its anim_* name. Originals were backed up to
/tmp/v30_backup/ before this run.
"""
import os, struct, sys
import numpy as np
from PIL import Image

ASSETS = os.path.expanduser("~/workspace/mascot-apk/animation_assets")
RES = os.path.expanduser("~/workspace/mascot-apk/app/app/src/main/res/drawable-nodpi")

TARGETS = {
    "mascot_idle_transparent.webp": "anim_idle_main",
    "mascot_idle_eartilt_transparent.webp": "anim_idle_eartilt",
    "mascot_idle_yawn_transparent.webp": "anim_idle_yawn",
    "mascot_idle_earalt_transparent.webp": "anim_idle_earalt",
    "mascot_idle_tailtap_transparent.webp": "anim_idle_tailtap",
    "mascot_idle_look_transparent.webp": "anim_idle_look",
    "mascot_idle_paw_transparent.webp": "anim_idle_paw",
    "mascot_idle_tailsway_transparent.webp": "anim_idle_tailsway",
    "mascot_idle_sniff_transparent.webp": "anim_idle_sniff",
    "mascot_working_think_transparent.webp": "anim_work_think",
    "mascot_working_read_transparent.webp": "anim_work_read",
    "mascot_working_check_transparent.webp": "anim_work_check",
    "mascot_normal1_transparent.webp": "anim_msg_normal1",
    "mascot_normal2_transparent.webp": "anim_msg_normal2",
    "mascot_transfer_transparent.webp": "anim_cat_transfer",
    "mascot_trivia_transparent.webp": "anim_cat_trivia",
    "mascot_departure_transparent.webp": "anim_cat_departure",
    "mascot_news_transparent.webp": "anim_cat_news",
    "mascot_mail_transparent.webp": "anim_cat_mail",
    "mascot_battery_transparent.webp": "anim_cat_battery",
    "mascot_delivery_transparent.webp": "anim_cat_delivery",
    "mascot_cheer_transparent.webp": "anim_cat_cheer",
    "mascot_wake_transparent.webp": "anim_cat_wake",
    "mascot_browser_transparent.webp": "anim_cat_browser",
}


def anmf_durations(path):
    with open(path, "rb") as f:
        data = f.read()
    durs, off = [], 12
    while off + 8 <= len(data):
        size = struct.unpack("<I", data[off + 4:off + 8])[0]
        if data[off:off + 4] == b"ANMF":
            p = data[off + 8:off + 8 + size]
            durs.append(p[12] | (p[13] << 8) | (p[14] << 16))
        off += 8 + size + (size & 1)
    return durs


def load_frames(path):
    im = Image.open(path)
    frames = []
    for i in range(im.n_frames):
        im.seek(i)
        frames.append(im.convert("RGBA").copy())
    return frames


def mad(a, b):
    return float(np.abs(np.asarray(a, dtype=np.int16) - np.asarray(b, dtype=np.int16)).mean())


def to_pm(img):
    a = np.asarray(img).astype(np.float32)
    alpha = a[:, :, 3:4] / 255.0
    return a[:, :, :3] * alpha, a[:, :, 3]


def from_pm(pm_rgb, alpha):
    al = np.clip(alpha, 0, 255)
    a4 = (al / 255.0)[:, :, None]
    rgb = np.where(a4 > 1e-6, pm_rgb / np.maximum(a4, 1e-6), 0.0)
    out = np.dstack([np.clip(rgb, 0, 255), al]).astype(np.uint8)
    return Image.fromarray(out, "RGBA")


def make_blends(last_img, first_img, n):
    pm_l, a_l = to_pm(last_img)
    pm_f, a_f = to_pm(first_img)
    out = []
    for k in range(1, n + 1):
        t = k / (n + 1)
        out.append(from_pm(pm_l * (1 - t) + pm_f * t, a_l * (1 - t) + a_f * t))
    return out


def dark_comp(img, dark_rgb=(43, 43, 48)):
    bg = Image.new("RGBA", img.size, dark_rgb + (255,))
    bg.alpha_composite(img)
    return np.asarray(bg.convert("RGB")).astype(np.int16)


results = []
for can, app in TARGETS.items():
    path = os.path.join(ASSETS, can)
    durs = anmf_durations(path)
    assert len(set(durs)) == 1, f"{can}: non-uniform durations {set(durs)}"
    dur = durs[0]
    frames = load_frames(path)
    n = len(frames)
    assert n == len(durs), f"{can}: frame count mismatch {n} vs {len(durs)}"
    fwd_len = (n + 2) // 2
    # verify ping-pong mirror structure on sample pairs before touching anything
    worst = 0.0
    for j in range(6):
        worst = max(worst, mad(frames[fwd_len + j], frames[fwd_len - 2 - j]))
    worst = max(worst, mad(frames[n - 1], frames[1]))
    if worst > 12.0:
        print(f"SKIP {can}: mirror MAD too high ({worst:.2f}); not a clean ping-pong")
        results.append((app, "SKIPPED", n, sum(durs), worst))
        continue
    forward = frames[:fwd_len]
    n_blend = 10 if dur == 83 else 8
    blends = make_blends(forward[-1], forward[0], n_blend)
    seq = forward + blends
    # seam quality on dark composite (same probe style as add_loop_crossfade.py)
    probe = [forward[-1]] + blends + [forward[0]]
    comps = [dark_comp(f) for f in probe]
    steps = [float(np.abs(comps[i + 1] - comps[i]).mean()) for i in range(len(comps) - 1)]
    direct = float(np.abs(dark_comp(forward[0]) - dark_comp(forward[-1])).mean())
    seq[0].save(path, format="WEBP", save_all=True, append_images=seq[1:],
                duration=dur, loop=0, quality=80, method=4)
    import shutil
    shutil.copyfile(path, os.path.join(RES, app + ".webp"))
    total = len(seq) * dur
    print(f"OK {can} -> {app}: {n}f pingpong (mirrorMAD {worst:.2f}) -> "
          f"{len(seq)}f ({fwd_len} fwd + {n_blend} blend) @{dur}ms = {total}ms; "
          f"seam direct MAE {direct:.2f} -> max blend step {max(steps):.2f}; "
          f"size {os.path.getsize(path)} bytes")
    results.append((app, "OK", len(seq), total, worst))

print("\nsummary:")
for r in results:
    print(r)
