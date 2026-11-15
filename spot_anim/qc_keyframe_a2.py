import numpy as np, json
from PIL import Image
import os
D = os.path.expanduser("~/workspace/mascot-apk/spot_anim")
ORIG = (182.1, 163.4, 193.2); OSAT = 0.186
def stats(path):
    img = np.asarray(Image.open(path).convert("RGB")).astype(np.float32)
    mx = img.max(axis=2); mn = img.min(axis=2)
    m = (mx < 245) | ((mx - mn) > 18)
    px = img[m]
    mean = px.mean(axis=0)
    dist = float(np.linalg.norm(mean - np.array(ORIG)))
    mxp = px.max(axis=1); mnp = px.min(axis=1)
    sat = float(((mxp - mnp) / np.maximum(mxp, 1)).mean())
    ys, xs = np.where(m)
    return {"mean_rgb": [round(float(x),1) for x in mean], "color_dist": round(dist,1),
            "sat": round(sat,3), "bbox": [int(xs.min()), int(ys.min()), int(xs.max()), int(ys.max())]}
out = {}
for name in ["r3_keyframe_a.png", "r3_keyframe_a2.png"]:
    out[name] = stats(os.path.join(D, name))
    print(name, out[name])
with open(os.path.join(D, "qc_numbers_r3_a2.json"), "w") as f:
    json.dump(out, f, indent=1)
# comparison sheet: orig / A / A2
orig = Image.open(os.path.expanduser("~/workspace/mascot-apk/animation_assets/mascot_noear_padded.png")).convert("RGB").resize((480,480))
a = Image.open(os.path.join(D,"r3_keyframe_a.png")).convert("RGB").resize((480,480))
a2 = Image.open(os.path.join(D,"r3_keyframe_a2.png")).convert("RGB").resize((480,480))
sheet = Image.new("RGB", (480*3, 480), (255,255,255))
for i, im in enumerate([orig, a, a2]): sheet.paste(im, (480*i, 0))
sheet.save(os.path.join(D, "r3_keyframe_a2_compare.png"))
# leg zoom sheet: A leg / A2 leg / reference leg (crops scaled)
def crop(p, box, size=(420,420)):
    return Image.open(p).convert("RGB").crop(box).resize(size)
ref = os.path.expanduser("~/workspace/user/files/1794741836635_4_d8be.png")
legsheet = Image.new("RGB", (420*3, 420), (255,255,255))
legsheet.paste(crop(os.path.join(D,"r3_keyframe_a.png"), (880, 850, 1600, 1570)), (0,0))
legsheet.paste(crop(os.path.join(D,"r3_keyframe_a2.png"), (800, 900, 1520, 1620)), (420,0))
legsheet.paste(crop(ref, (60, 300, 480, 720)), (840,0))
legsheet.save(os.path.join(D, "r3_leg_compare.png"))
print("sheets done")
