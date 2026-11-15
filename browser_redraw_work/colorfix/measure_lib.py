import numpy as np
from PIL import Image
from scipy import ndimage

def rgb2hsv_np(a):
    """a: (...,3) float 0-255 -> H(0-360), S(0-1), V(0-1)"""
    a = a / 255.0
    r, g, b = a[..., 0], a[..., 1], a[..., 2]
    mx = a.max(-1); mn = a.min(-1); d = mx - mn
    h = np.zeros_like(mx)
    m = (mx == r) & (d > 0); h[m] = ((g - b)[m] / d[m]) % 6
    m = (mx == g) & (d > 0); h[m] = (b - r)[m] / d[m] + 2
    m = (mx == b) & (d > 0); h[m] = (r - g)[m] / d[m] + 4
    h = h * 60.0
    s = np.where(mx > 0, d / np.maximum(mx, 1e-9), 0)
    return h, s, mx

def clean_mask(mask):
    lab, n = ndimage.label(mask)
    if n == 0: return mask
    sizes = ndimage.sum(mask, lab, range(1, n + 1))
    mask = lab == (int(np.argmax(sizes)) + 1)
    return ndimage.binary_fill_holes(mask)

def src_mask(arr):
    """source art: white bg"""
    m = (255 - arr.max(-1) > 14) | (arr.min(-1) < 235)
    return clean_mask(m)

def fit_background(frame, band=60):
    """fit 2D quadratic per channel on border band; return bg estimate full frame"""
    H, W, _ = frame.shape
    yy, xx = np.mgrid[0:H, 0:W]
    border = np.zeros((H, W), bool)
    border[:band] = border[-band:] = True
    border[:, :band] = border[:, -band:] = True
    x = (xx[border] / W * 2 - 1); y = (yy[border] / H * 2 - 1)
    A = np.stack([np.ones_like(x), x, y, x * y, x * x, y * y], 1)
    xf = (xx.ravel() / W * 2 - 1); yf = (yy.ravel() / H * 2 - 1)
    Af = np.stack([np.ones_like(xf), xf, yf, xf * yf, xf * xf, yf * yf], 1)
    bg = np.zeros((H * W, 3))
    for c in range(3):
        coef, *_ = np.linalg.lstsq(A, frame[..., c][border].astype(float), rcond=None)
        bg[:, c] = Af @ coef
    return bg.reshape(H, W, 3)

def video_mask(frame, bgfit, thr=26):
    resid = np.abs(frame.astype(float) - bgfit).max(-1)
    return clean_mask(resid > thr)

def gold_mask(a):
    r = a[..., 0].astype(int); g = a[..., 1].astype(int); b = a[..., 2].astype(int)
    return (r > 140) & (g > 80) & (g < 205) & (b < 105) & ((r - b) > 70)

def kmeans(X, k=5, iters=40, seed=0):
    rng = np.random.default_rng(seed)
    C = X[rng.choice(len(X), k, replace=False)].astype(float)
    for _ in range(iters):
        d = ((X[:, None, :] - C[None]) ** 2).sum(-1)
        lab = d.argmin(1)
        for j in range(k):
            if (lab == j).any(): C[j] = X[lab == j].mean(0)
    return C, lab

def char_stats(pix):
    """pix: (N,3) float RGB. Returns dict of stats incl. main fur & pink cluster."""
    pix = pix.astype(float)
    h, s, v = rgb2hsv_np(pix)
    out = {
        "n": int(len(pix)),
        "mean_rgb": np.round(pix.mean(0), 1).tolist(),
        "median_rgb": np.round(np.median(pix, 0), 1).tolist(),
        "std_rgb": np.round(pix.std(0), 1).tolist(),
        "mean_hsv": [round(float(np.mean(h)), 1), round(float(np.mean(s)), 3), round(float(np.mean(v)), 3)],
        "median_hsv": [round(float(np.median(h)), 1), round(float(np.median(s)), 3), round(float(np.median(v)), 3)],
    }
    # main fur cluster (largest) + pinkest cluster (cheek/inner-ear)
    rng = np.random.default_rng(0)
    samp = pix[rng.choice(len(pix), min(60000, len(pix)), replace=False)]
    C, lab = kmeans(samp, 5)
    cnt = np.bincount(lab, minlength=5)
    order = np.argsort(-cnt)
    out["fur_main_rgb"] = np.round(C[order[0]], 1).tolist()
    out["fur_main_share"] = round(float(cnt[order[0]] / len(samp)), 3)
    pink_j = max(range(5), key=lambda j: (C[j][0] - C[j][2]) if cnt[j] / len(samp) > 0.01 else -1e9)
    out["pink_cluster_rgb"] = np.round(C[pink_j], 1).tolist()
    out["pink_cluster_share"] = round(float(cnt[pink_j] / len(samp)), 3)
    out["clusters"] = [{"rgb": np.round(C[j], 1).tolist(), "share": round(float(cnt[j] / len(samp)), 3)} for j in order]
    return out
