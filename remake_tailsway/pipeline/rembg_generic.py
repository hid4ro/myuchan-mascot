import os, sys, json
import numpy as np
from PIL import Image
from rembg import remove, new_session

# Same recipe as frames_idle_noear/rembg_noear.py (u2net + alpha matting
# fg=240 / bg=10 / erode=10). BASE passed as argv[1]. Resumable: skips existing.
BASE = sys.argv[1]
RAW = os.path.join(BASE, "raw")
OUT = os.path.join(BASE, "rgba")
os.makedirs(OUT, exist_ok=True)

session = new_session("u2net")
files = sorted(f for f in os.listdir(RAW) if f.endswith(".png"))
print(f"total frames: {len(files)}", flush=True)

stats = []
failures = []
for i, fn in enumerate(files):
    src = os.path.join(RAW, fn)
    dst = os.path.join(OUT, fn)
    if os.path.exists(dst):
        print(f"[{i+1}/{len(files)}] skip existing {fn}", flush=True)
        continue
    try:
        img = Image.open(src).convert("RGB")
        out = remove(
            img,
            session=session,
            alpha_matting=True,
            alpha_matting_foreground_threshold=240,
            alpha_matting_background_threshold=10,
            alpha_matting_erode_size=10,
        )
        out = out.convert("RGBA")
        out.save(dst)
        a = np.asarray(out)[:, :, 3]
        ratio = float((a > 10).mean())
        stats.append({"file": fn, "opaque_ratio": ratio})
        print(f"[{i+1}/{len(files)}] {fn} opaque_ratio={ratio:.3f}", flush=True)
    except Exception as e:
        failures.append({"file": fn, "error": repr(e)})
        print(f"[{i+1}/{len(files)}] FAILED {fn}: {e!r}", flush=True)

with open(os.path.join(BASE, "rembg_stats.json"), "w") as f:
    json.dump({"stats_new": stats, "failures": failures}, f, indent=2)
print(f"DONE {BASE}. processed_new={len(stats)} failures={len(failures)}", flush=True)
