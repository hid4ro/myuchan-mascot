"""Stage 2b (feather only) for frames_transfer_check / frames_trivia_talk /
frames_departure_check: final/ -> final_feathered/.

Same math as assemble_variants.py's feather() (premultiply -> Gaussian radius
1.0 on all 4 channels -> clip pm to alpha -> exact-inverse un-premultiply),
but the blur is scipy.ndimage.gaussian_filter(sigma=1.0, mode='nearest')
because this environment's Pillow (13.0.0 / 10.2.0) rejects GaussianBlur
on 'F'-mode images ("image has wrong mode").

Usage: feather_stage2b.py BASE
"""
import os, sys
import numpy as np
from PIL import Image
from scipy import ndimage

BASE = sys.argv[1]
FINAL = os.path.join(BASE, "final")
FEATHERED = os.path.join(BASE, "final_feathered")
os.makedirs(FEATHERED, exist_ok=True)

files = sorted(f for f in os.listdir(FINAL) if f.endswith(".png"))
assert len(files) == 120, len(files)


def feather(img):
    a = np.asarray(img).astype(np.float32)
    alpha = a[:, :, 3]
    a01 = alpha / 255.0
    chans = [a[:, :, c] * a01 for c in range(3)] + [alpha]
    blurred = [ndimage.gaussian_filter(ch, sigma=1.0, mode="nearest") for ch in chans]
    al = np.clip(blurred[3], 0.0, 255.0)
    rgb = np.zeros_like(a[:, :, :3])
    for c in range(3):
        pmc = np.clip(blurred[c], 0.0, al)
        rgb[:, :, c] = np.where(al > 1e-3, pmc * 255.0 / np.maximum(al, 1e-3), 0.0)
    out = np.dstack([np.clip(rgb, 0, 255), al]).astype(np.uint8)
    return Image.fromarray(out, "RGBA")


for i, f in enumerate(files):
    img = Image.open(os.path.join(FINAL, f)).convert("RGBA")
    feather(img).save(os.path.join(FEATHERED, f))
    if (i + 1) % 30 == 0:
        print(f"[{i+1}/120] feathered", flush=True)
print(f"DONE feather {BASE}: {len(files)} frames", flush=True)
