import os, hashlib, json, sys
import numpy as np
from PIL import Image

ASSETS = os.path.expanduser("~/workspace/mascot-apk/animation_assets")
FILES = """mascot_battery_transparent.webp
mascot_browser_transparent.webp
mascot_cheer_transparent.webp
mascot_delivery_transparent.webp
mascot_departure_transparent.webp
mascot_idle_earalt_transparent.webp
mascot_idle_eartilt_transparent.webp
mascot_idle_look_transparent.webp
mascot_idle_paw_transparent.webp
mascot_idle_sniff_transparent.webp
mascot_idle_tailsway_transparent.webp
mascot_idle_tailtap_transparent.webp
mascot_idle_transparent.webp
mascot_idle_yawn_transparent.webp
mascot_mail_transparent.webp
mascot_news_transparent.webp
mascot_normal1_transparent.webp
mascot_normal2_transparent.webp
mascot_normal3_transparent.webp
mascot_transfer_transparent.webp
mascot_trivia_transparent.webp
mascot_visit_transparent.webp
mascot_wake_transparent.webp
mascot_working_check_transparent.webp
mascot_working_read_transparent.webp
mascot_working_think_transparent.webp
mascot_working_transparent.webp""".split()

TH = 1.0
results = []
for fn in FILES:
    path = os.path.join(ASSETS, fn)
    try:
        im = Image.open(path); im.load()
    except Exception as e:
        print(f"{fn}: ERROR {e}", flush=True); results.append({"file": fn, "error": str(e)}); continue
    n = im.n_frames
    durations, hashes, small = [], [], []
    for i in range(n):
        im.seek(i)
        durations.append(im.info.get('duration', 0))
        f = im.convert('RGBA')
        hashes.append(hashlib.md5(f.tobytes()).hexdigest())
        small.append(np.asarray(f.resize((96, 96), Image.BILINEAR).convert('L'), dtype=np.float32))
    total = sum(durations)
    uniq = len(set(hashes))
    diffs = np.array([float(np.mean(np.abs(small[i] - small[i-1]))) for i in range(1, n)])
    runs = []
    cur = 1
    for d in diffs:
        if d < TH:
            cur += 1
        else:
            runs.append(cur); cur = 1
    runs.append(cur)
    runs = np.array(runs)
    poses = len(runs)
    eff = poses / (total / 1000.0) if total else 0
    nom = 1000.0 / (total / n) if total else 0
    r = {
        "file": fn, "frames": n, "total_ms": total,
        "dur_ms_avg": round(total / n, 1) if n else 0,
        "nominal_fps": round(nom, 2), "unique_exact": uniq,
        "poses": int(poses), "effective_fps": round(eff, 2),
        "max_hold": int(runs.max()), "holds_ge3": int(np.sum(runs >= 3)),
        "median_step_mad": round(float(np.median(diffs)), 2) if len(diffs) else 0,
        "bytes": os.path.getsize(path),
    }
    results.append(r)
    print(f"{fn}: frames={n} total={total}ms nom={nom:.2f}fps uniq={uniq} poses={poses} eff={eff:.2f}fps maxhold={runs.max()} holds>=3={int(np.sum(runs>=3))}", flush=True)

json.dump(results, open(os.path.expanduser("~/workspace/mascot-apk/browser_fps_work/measure_all.json"), "w"), indent=1, ensure_ascii=False)
print("DONE")
