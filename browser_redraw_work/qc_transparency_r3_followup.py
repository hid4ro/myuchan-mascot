"""Follow-up QC: detached components, step-MAD comparison vs masters, sheets."""
import os
import numpy as np
from PIL import Image
from scipy import ndimage

ASSETS = "/home/hatch/workspace/mascot-apk/animation_assets"
OUT = "/home/hatch/workspace/mascot-apk/browser_redraw_work"
STRUCT = np.ones((3, 3), dtype=int)

im = Image.open(os.path.join(ASSETS, "mascot_browser_redraw_transparent.webp"))
n = im.n_frames
frames = []
for i in range(n):
    im.seek(i)
    frames.append(np.asarray(im.convert("RGBA")).astype(np.int32))

# --- detached components: where are they? ---
for i, a in enumerate(frames):
    alpha = a[:, :, 3]
    mask = alpha > 10
    lab, nc = ndimage.label(mask, structure=STRUCT)
    if nc > 1:
        sizes = ndimage.sum(mask, lab, range(1, nc + 1))
        order = np.argsort(sizes)[::-1]
        for j in order[1:]:
            if sizes[j] > 10:
                ys, xs = np.where(lab == j + 1)
                rgb = a[:, :, :3][lab == j + 1]
                print(f"frame {i}: detached comp size={int(sizes[j])} "
                      f"bbox x{xs.min()}-{xs.max()} y{ys.min()}-{ys.max()} "
                      f"meanRGB={tuple(round(float(v),0) for v in rgb.mean(axis=0))} "
                      f"maxAlpha={int(alpha[lab == j + 1].max())}")

# --- step MAD: webp vs masters (final_feathered, pre-encode) ---
def mad(x, y):
    return float(np.abs(x - y).mean())

wsteps = np.array([mad(frames[i], frames[i + 1]) for i in range(n - 1)])
print(f"webp step MAD argmax idx={int(wsteps.argmax())} (0-based, step i->i+1)")

mdir = os.path.join(ASSETS, "frames_browser_redraw_r3", "final_feathered")
files = sorted(f for f in os.listdir(mdir) if f.endswith(".png"))
masters = [np.asarray(Image.open(os.path.join(mdir, f)).convert("RGBA")).astype(np.int32)
           for f in files]
msteps = np.array([mad(masters[i], masters[i + 1]) for i in range(len(masters) - 1)])
print(f"master step MAD: median={np.median(msteps):.3f} max={msteps.max():.3f} argmax={int(msteps.argmax())}")
print(f"master f0 vs f119 MAD={mad(masters[0], masters[119]):.3f} (source start/end closeness)")

# --- contact sheet on dark bg + checkerboard strip ---
DARK = (43, 42, 49)
def on_dark(a):
    bg = np.zeros((a.shape[0], a.shape[1], 4), dtype=np.int32)
    bg[:, :, 0], bg[:, :, 1], bg[:, :, 2], bg[:, :, 3] = *DARK, 255
    al = a[:, :, 3:4] / 255.0
    out = (a[:, :, :3] * al + bg[:, :, :3] * (1 - al)).astype(np.uint8)
    return Image.fromarray(out)

idxs = [0, 30, 60, 90, 119, 180, 237]
tiles = [on_dark(frames[i]).resize((260, 260)) for i in idxs]
sheet = Image.new("RGB", (260 * len(tiles), 260), DARK)
for k, t in enumerate(tiles):
    sheet.paste(t, (260 * k, 0))
sheet.save(os.path.join(OUT, "qc_transparency_r3_sheet.png"))
print("sheet saved")

# head/ears edge zoom: crop canonical head region from f0, upscale x3 on dark
head = on_dark(frames[0]).crop((150, 0, 650, 300)).resize((1500, 900), Image.NEAREST)
head.save(os.path.join(OUT, "qc_transparency_r3_headzoom.png"))
print("head zoom saved")

# alpha-edge overlay: semi-transparent band highlighted in red on dark, f0 + f60
for fi in (0, 60):
    a = frames[fi]
    base = np.asarray(on_dark(a)).astype(np.int32)
    band = (a[:, :, 3] > 10) & (a[:, :, 3] < 250)
    base[band] = [255, 40, 40]
    Image.fromarray(base.astype(np.uint8)).resize((390, 390)).save(
        os.path.join(OUT, f"qc_transparency_r3_edgeband_f{fi}.png"))
print("edge band overlays saved")
