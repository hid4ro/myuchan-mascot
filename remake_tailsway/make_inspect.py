"""Visual inspection sheets: raw frame vs dark-bg composite, zoomed on the
candidate zones (ear notch, face side, chest, tail curl), boxes drawn."""
import os

import numpy as np
from PIL import Image, ImageDraw

RT = os.path.expanduser("~/workspace/mascot-apk/remake_tailsway")
BASE = os.path.join(RT, "frames_tailsway_remake")
CROP = (237, 104)
DARK = (43, 42, 49, 255)
OUT = os.path.join(RT, "inspect")
os.makedirs(OUT, exist_ok=True)

masters = sorted(f for f in os.listdir(os.path.join(BASE, "final_feathered")) if f.endswith(".png"))
raws = sorted(f for f in os.listdir(os.path.join(BASE, "raw")) if f.endswith(".png"))


def load_master(i):
    return Image.open(os.path.join(BASE, "final_feathered", masters[i])).convert("RGBA")


def load_raw(i):
    return Image.open(os.path.join(BASE, "raw", raws[i])).convert("RGB")


def dark_comp(img):
    bg = Image.new("RGBA", img.size, DARK)
    bg.alpha_composite(img)
    return bg.convert("RGB")


def zoom_pair(idx, box_master, name, scale=4):
    """box in master coords; raw box = +CROP. Side-by-side: raw | dark comp."""
    x0, y0, x1, y1 = box_master
    m = dark_comp(load_master(idx)).crop((x0, y0, x1, y1))
    r = load_raw(idx).crop((x0 + CROP[0], y0 + CROP[1], x1 + CROP[0], y1 + CROP[1]))
    w, h = (x1 - x0) * scale, (y1 - y0) * scale
    m = m.resize((w, h), Image.NEAREST)
    r = r.resize((w, h), Image.NEAREST)
    sheet = Image.new("RGB", (w * 2 + 8, h), (255, 0, 255))
    sheet.paste(r, (0, 0))
    sheet.paste(m, (w + 8, 0))
    sheet.save(os.path.join(OUT, name))
    print("saved", name)


# ear-notch zone (RESIDUE group): master x 355-435, y 135-195
zoom_pair(61, (350, 130, 440, 200), "zoom_ear_f61.png")
zoom_pair(35, (350, 130, 440, 200), "zoom_ear_f35.png")
# face-side / eye-corner zone: master x 340-410, y 205-285 (incl. big recurring)
zoom_pair(45, (335, 200, 415, 290), "zoom_face_f45.png")
zoom_pair(0, (335, 200, 415, 290), "zoom_face_f00.png")
# chest zone: master x 255-320, y 420-505
zoom_pair(11, (250, 415, 325, 510), "zoom_chest_f11.png")
# tail-curl zone: master x 350-445, y 580-650
zoom_pair(36, (345, 575, 450, 655), "zoom_tail_f36.png")
zoom_pair(23, (345, 575, 450, 655), "zoom_tail_f23.png")

# full-frame context for f11 and f36: raw (left) + dark comp (right), boxes on zones
for idx in (11, 36):
    m = dark_comp(load_master(idx))
    r = load_raw(idx).crop((CROP[0], CROP[1], CROP[0] + 612, CROP[1] + 792))
    zones = [(350, 130, 440, 200), (335, 200, 415, 290), (250, 415, 325, 510), (345, 575, 450, 655)]
    for im in (m, r):
        d = ImageDraw.Draw(im)
        for z in zones:
            d.rectangle(z, outline=(255, 0, 0), width=2)
    sheet = Image.new("RGB", (612 * 2 + 8, 792), (255, 0, 255))
    sheet.paste(r, (0, 0))
    sheet.paste(m, (620, 0))
    sheet.save(os.path.join(OUT, f"full_f{idx:02d}.png"))
    print("saved", f"full_f{idx:02d}.png")
print("DONE")
