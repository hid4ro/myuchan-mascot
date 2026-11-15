#!/usr/bin/env python3
"""全素材を1パスで走査し、中央値高さフレームを同一縮尺で並べる（高速版）。"""
import os
import statistics

from PIL import Image, ImageDraw

RES_DIR = os.path.expanduser(
    "~/workspace/mascot-apk/app/app/src/main/res/drawable-nodpi"
)
OUT = os.path.expanduser("~/workspace/mascot-apk/v352_work")
DARK = (32, 32, 40)
CELL = 195


def median_frame(path):
    im = Image.open(path)
    n = getattr(im, "n_frames", 1)
    heights = []
    frames = []
    for i in range(n):
        im.seek(i)
        fr = im.convert("RGBA")
        frames.append(fr)
        mask = fr.getchannel("A").point(lambda a: 255 if a > 10 else 0)
        bb = mask.getbbox()
        heights.append((bb[3] - bb[1]) if bb else 0)
    target = statistics.median(heights)
    idx = min(range(n), key=lambda i: abs(heights[i] - target))
    return frames[idx]


def main():
    files = sorted(f for f in os.listdir(RES_DIR) if f.startswith("anim_") and f.endswith(".webp"))
    cols = 8
    rows = (len(files) + cols - 1) // cols
    canvas = Image.new("RGB", (cols * CELL, rows * (CELL + 14)), DARK)
    draw = ImageDraw.Draw(canvas)
    for k, f in enumerate(files):
        fr = median_frame(os.path.join(RES_DIR, f))
        bg = Image.new("RGBA", fr.size, DARK + (255,))
        bg.alpha_composite(fr)
        bg = bg.convert("RGB").resize((CELL, CELL))
        x, y = (k % cols) * CELL, (k // cols) * (CELL + 14)
        canvas.paste(bg, (x, y))
        draw.text((x + 3, y + CELL + 2), f.replace("anim_", "").replace(".webp", "")[:22], fill=(255, 255, 120))
        print("done", f)
    path = os.path.join(OUT, "contact_median.png")
    canvas.save(path)
    print("saved", path, canvas.size)


if __name__ == "__main__":
    main()
