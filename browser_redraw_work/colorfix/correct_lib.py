import numpy as np
import sys
sys.path.insert(0, ".")
from measure_lib import rgb2hsv_np

def hsv2rgb_np(h, s, v):
    h = (h % 360) / 60.0
    c = v * s
    x = c * (1 - np.abs(h % 2 - 1))
    m = v - c
    z = np.zeros_like(c)
    conds = [h < 1, h < 2, h < 3, h < 4, h < 5, h >= 5]
    rs = np.select(conds, [c, x, z, z, x, c])
    gs = np.select(conds, [x, c, c, x, z, z])
    bs = np.select(conds, [z, z, x, c, c, x])
    return np.stack([rs + m, gs + m, bs + m], -1) * 255.0

# hue control points (deg, post-shift hue) for saturation / value factors
# bands: pink[330,350] targeted lift, gold[10,55] gentle sat+/brighten, violet[200,320] strong desat + darken
_HP = np.array([0, 10, 35, 55, 120, 200, 320, 330, 350, 360], dtype=float)

def make_correct(hue_shift, fv, vv, gains):
    sf_pts = np.array([1.00, 1.05, 1.15, 1.10, 0.75, fv, fv, 0.55, 0.55, 1.00])
    vf_pts = np.array([1.00, 1.03, 1.08, 1.04, 0.97, vv, vv, 1.10, 1.10, 1.00])
    gains = np.array(gains, dtype=float)
    def correct(pix):
        h, s, v = rgb2hsv_np(pix)
        h = (h + hue_shift) % 360
        s = np.clip(s * np.interp(h, _HP, sf_pts), 0, 1)
        v = np.clip(v * np.interp(h, _HP, vf_pts), 0, 1)
        out = hsv2rgb_np(h, s, v)
        return np.clip(out * gains, 0, 255)
    return correct
