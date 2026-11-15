#!/usr/bin/env python3
"""v3.5.2 サイズ統一の前後比較シートを作る。

行: BEFORE（v3.5.1素材）/ AFTER（v3.5.2素材）
列: 待機（基準）/ 離し素材の最終フレーム（座り）/ work_focus / tailsway / work_main
全セル同一スケール（0.5倍）で描き、基準の下端ライン（y=698）を赤線で引く。
"""
import os

from PIL import Image, ImageDraw

WORK = os.path.expanduser("~/workspace/mascot-apk/v352_work")
RES_DIR = os.path.expanduser(
    "~/workspace/mascot-apk/app/app/src/main/res/drawable-nodpi"
)
BACKUP = os.path.join(WORK, "assets_backup_v351")
SCALE = 0.5
CELL = int(780 * SCALE)
BASE_Y = int(698 * SCALE)
BG = (32, 34, 43, 255)

COLS = [
    ("idle_main f0", "anim_idle_main.webp", 0),
    ("release LAST", "anim_drag_release.webp", -1),
    ("work_focus f0", "anim_work_focus.webp", 0),
    ("tailsway f0", "anim_idle_tailsway.webp", 0),
    ("work_main f0", "anim_work_main.webp", 0),
]


def get_frame(path, idx):
    im = Image.open(path)
    n = getattr(im, "n_frames", 1)
    im.seek(n - 1 if idx == -1 else idx)
    return im.convert("RGBA")


def cell_image(path, idx):
    fr = get_frame(path, idx)
    cell = Image.new("RGBA", (780, 779), BG)
    cell.alpha_composite(fr, (0, 0))
    cell = cell.resize((CELL, CELL), Image.LANCZOS)
    d = ImageDraw.Draw(cell)
    d.line([(0, BASE_Y), (CELL, BASE_Y)], fill=(255, 80, 80, 255), width=2)
    return cell


def main():
    label_h = 22
    sheet = Image.new(
        "RGBA", (CELL * len(COLS), (CELL + label_h) * 2), (24, 25, 32, 255)
    )
    d = ImageDraw.Draw(sheet)
    for r, (src_dir, tag) in enumerate([(BACKUP, "BEFORE v3.5.1"), (RES_DIR, "AFTER v3.5.2")]):
        y0 = r * (CELL + label_h)
        for c, (label, name, idx) in enumerate(COLS):
            path = os.path.join(src_dir, name)
            if not os.path.exists(path):
                path = os.path.join(RES_DIR, name)
            sheet.alpha_composite(cell_image(path, idx), (c * CELL, y0 + label_h))
            d.text((c * CELL + 6, y0 + 4), f"{tag} / {label}", fill=(255, 255, 120, 255))
    out = os.path.join(WORK, "comparison_sheet.png")
    sheet.save(out)
    print("saved", out, sheet.size)


if __name__ == "__main__":
    main()
