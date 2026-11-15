import os, hashlib
import numpy as np
from PIL import Image
ASSETS = os.path.expanduser("~/workspace/mascot-apk/animation_assets")
CANDS = ["mascot_normal1_smooth_candidate.webp","mascot_departure_smooth_candidate.webp",
"mascot_idle_smooth_candidate.webp","mascot_transfer_smooth_candidate.webp",
"mascot_battery_smooth_candidate.webp","mascot_normal2_smooth_candidate.webp",
"mascot_idle_tailsway_smooth_candidate.webp","mascot_idle_paw_smooth_candidate.webp"]
TH = 1.0
for fn in CANDS:
    p = os.path.join(ASSETS, fn)
    im = Image.open(p); n = im.n_frames
    durs, hashes, small = [], [], []
    for i in range(n):
        im.seek(i); durs.append(im.info.get('duration', 0))
        f = im.convert('RGBA')
        hashes.append(hashlib.md5(f.tobytes()).hexdigest())
        small.append(np.asarray(f.resize((96,96), Image.BILINEAR).convert('L'), dtype=np.float32))
    total = sum(durs)
    diffs = np.array([float(np.mean(np.abs(small[i]-small[i-1]))) for i in range(1, n)])
    runs = []; cur = 1
    for d in diffs:
        if d < TH: cur += 1
        else: runs.append(cur); cur = 1
    runs.append(cur); runs = np.array(runs)
    print(f"{fn}: frames={n} total={total}ms nom={1000/(total/n):.2f}fps uniq={len(set(hashes))} poses={len(runs)} eff={len(runs)/(total/1000):.2f}fps maxhold_frames={runs.max()} maxhold_ms={runs.max()*total/n:.0f} medMAD={np.median(diffs):.2f} maxMAD={diffs.max():.2f} bytes={os.path.getsize(p)}", flush=True)
print("DONE")
