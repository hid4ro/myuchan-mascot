#!/usr/bin/env python3
"""全素材: 中央値高さフレーム / 最大高さフレームを同一縮尺で並べる。"""
import os
import statistics

from PIL import Image, ImageDraw

RES_DIR = os.path.expanduser(
    "~/workspace/mascot-apk/app/app/src/main/res/drawable-nodpi"
)
OUT = os.path.expanduser("~/workspace/mascot-apk/v352_work")
DARK = (32, 32, 40)
CELL = 195  # 780/4


def frames_info(path):
    im = Image.open(path)
    n = getattr(im, "n_frames", 1)
    infos = []
    for i in range(n):
        im.seek(i)
        fr = im.convert("RGBA")
        mask = fr.getchannel("A").point(lambda a: 255 if a > 10 else 0)
        bb = mask.getbbox()
        infos.append((i, bb))
    return infos


def pick(infos, kind):
    hs = [(bb[3] - bb[1], i) for i, bb in infos if bb]
    hs.sort()
    if kind == "median":
        target = statistics.median(h for h, _ in hs)
        return min(hs, key=lambda x: abs(x[0] - target))[1]
    return hs[-1][1]


def build(kind, path):
    files = sorted(f for f in os.listdir(RES_DIR) if f.startswith("anim_") and f.endswith(".webp"))
    cols = 8
    rows = (len(files) + cols - 1) // cols
    canvas = Image.new("RGB", (cols * CELL, rows * (CELL + 14)), DARK)
    draw = ImageDraw.Draw(canvas)
    for k, f in enumerate(files):
        infos = frames_info(os.path.join(RES_DIR, f))
        idx = pick(infos, kind)
        im = Image.open(os.path.join(RES_DIR, f))
        im.seek(idx)
        fr = im.convert("RGBA")
        bg = Image.new("RGBA", fr.size, DARK + (255,))
        bg.alpha_composite(fr)
        bg = bg.convert("RGB").resize((CELL, CELL))
        x, y = (k % cols) * CELL, (k // cols) * (CELL + 14)
        canvas.paste(bg, (x, y))
        draw.text((x + 3, y + CELL + 2), f.replace("anim_", "").replace(".webp", "")[:22], fill=(255, 255, 120))
    canvas.save(path)
    print("saved", path, canvas.size)


build("median", os.path.join(OUT, "contact_median.png"))
build("max", os.path.join(OUT, "contact_max.png"))
