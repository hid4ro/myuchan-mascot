import sys, hashlib, json
import numpy as np
from PIL import Image

path = sys.argv[1]
im = Image.open(path)
n = im.n_frames
print(f"file={path} size={im.size} n_frames={n} loop={im.info.get('loop')}")

durations = []
frames_small = []  # downscaled grayscale for near-dup comparison
hashes = []
for i in range(n):
    im.seek(i)
    durations.append(im.info.get('duration', 0))
    f = im.convert('RGBA')
    small = f.resize((96, 96), Image.BILINEAR).convert('L')
    frames_small.append(np.asarray(small, dtype=np.float32))
    hashes.append(hashlib.md5(f.tobytes()).hexdigest())

total_ms = sum(durations)
print(f"total_duration_ms={total_ms} nominal_fps={1000.0/(total_ms/n):.2f} (avg frame {total_ms/n:.1f} ms)")
from collections import Counter
print("duration histogram:", Counter(durations))

# exact duplicates
exact_same_as_prev = sum(1 for i in range(1, n) if hashes[i] == hashes[i-1])
uniq_exact = len(set(hashes))
print(f"unique frames (exact hash): {uniq_exact} / {n}")
print(f"consecutive exact-identical pairs: {exact_same_as_prev}")

# near-duplicate: mean abs diff on 96x96 grayscale below threshold
THRESH = 1.0  # mean abs diff (0-255 scale)
diffs = []
for i in range(1, n):
    d = float(np.mean(np.abs(frames_small[i] - frames_small[i-1])))
    diffs.append(d)
diffs = np.array(diffs)
near_hold = int(np.sum(diffs < THRESH))
print(f"consecutive near-identical pairs (MAD<{THRESH}): {near_hold}")
print(f"diff stats: min={diffs.min():.3f} p25={np.percentile(diffs,25):.3f} median={np.median(diffs):.3f} p75={np.percentile(diffs,75):.3f} max={diffs.max():.3f}")

# hold runs: sequences where consecutive frames are near-identical
runs = []
cur = 1
for d in diffs:
    if d < THRESH:
        cur += 1
    else:
        runs.append(cur); cur = 1
runs.append(cur)
runs = np.array(runs)
print(f"hold-run lengths: max={runs.max()} mean={runs.mean():.2f}; runs>=2: {int(np.sum(runs>=2))}, runs>=3: {int(np.sum(runs>=3))}, runs>=4: {int(np.sum(runs>=4))}")
eff_unique = int(np.sum(runs >= 1))  # number of distinct poses
# effective fps = distinct poses per second of timeline
eff_fps = len(runs) / (total_ms / 1000.0)
print(f"distinct poses (near-dup merged): {len(runs)} -> effective pose fps = {eff_fps:.2f}")

# check ping-pong structure: compare frame i with frame n-1-i
pp_matches = 0
for i in range(n // 2):
    d = float(np.mean(np.abs(frames_small[i] - frames_small[n-1-i])))
    if d < THRESH:
        pp_matches += 1
print(f"ping-pong mirror matches: {pp_matches} / {n//2}")

json.dump({"durations": durations, "diffs": [round(float(x),4) for x in diffs], "runs": [int(x) for x in runs]}, open(sys.argv[2], "w"))
