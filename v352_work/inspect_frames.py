#!/usr/bin/env python3
"""主要素材の代表フレームを暗背景シートに並べる + release の軌跡解析。"""
import os

from PIL import Image

RES_DIR = os.path.expanduser(
    "~/workspace/mascot-apk/app/app/src/main/res/drawable-nodpi"
)
OUT = os.path.expanduser("~/workspace/mascot-apk/v352_work")
DARK = (32, 32, 40)


def get_frame(name, idx):
    im = Image.open(os.path.join(RES_DIR, name))
    n = getattr(im, "n_frames", 1)
    im.seek(min(idx, n - 1))
    return im.convert("RGBA")


def sheet(names_frames, path, cell=260):
    cols = len(names_frames)
    rows = max(len(fs) for _, fs in names_frames)
    canvas = Image.new("RGB", (cols * cell, rows * cell), DARK)
    for c, (name, idxs) in enumerate(names_frames):
        for r, idx in enumerate(idxs):
            fr = get_frame(name, idx)
            bg = Image.new("RGBA", fr.size, DARK + (255,))
            bg.alpha_composite(fr)
            bg = bg.convert("RGB")
            bg.thumbnail((cell, cell))
            canvas.paste(bg, (c * cell, r * cell))
    canvas.save(path)
    print("saved", path, canvas.size)


sheet(
    [
        ("anim_idle_main.webp", [0, 100]),
        ("anim_drag_release.webp", [0, 60, 100, 124]),
        ("anim_work_main.webp", [0, 100]),
        ("anim_cat_battery.webp", [0, 100]),
        ("anim_work_focus.webp", [0, 100]),
        ("anim_idle_tailsway.webp", [0, 100]),
    ],
    os.path.join(OUT, "inspect_key_assets.png"),
)

# --- release trajectory ---
im = Image.open(os.path.join(RES_DIR, "anim_drag_release.webp"))
n = im.n_frames
print("release frames:", n)
prev_cy = None
for i in range(n):
    im.seek(i)
    dur = im.info.get("duration", 0)
    fr = im.convert("RGBA")
    alpha = fr.getchannel("A")
    mask = alpha.point(lambda a: 255 if a > 10 else 0)
    bb = mask.getbbox()
    if bb is None:
        print(i, "empty")
        continue
    l, t, r, b = bb
    cy = (t + b) / 2.0
    dy = "" if prev_cy is None else f"{cy - prev_cy:+6.1f}"
    prev_cy = cy
    if i % 2 == 0 or i < 30:
        print(f"f{i:3d} dur={dur:3d} top={t:4d} bottom={b:4d} cy={cy:7.1f} dcy={dy}")
