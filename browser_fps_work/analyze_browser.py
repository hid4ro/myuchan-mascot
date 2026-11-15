import numpy as np
from PIL import Image

path = "/home/hatch/workspace/mascot-apk/animation_assets/mascot_browser_transparent.webp"
im = Image.open(path)
n = im.n_frames
small = []
for i in range(n):
    im.seek(i)
    small.append(np.asarray(im.convert('RGBA').resize((96,96), Image.BILINEAR).convert('L'), dtype=np.float32))

diffs = np.array([float(np.mean(np.abs(small[i]-small[i-1]))) for i in range(1,n)])
TH = 1.0
# hold runs with positions
runs = []
start = 0
cur = 1
for idx, d in enumerate(diffs, start=1):
    if d < TH:
        cur += 1
    else:
        runs.append((start, cur)); start = idx; cur = 1
runs.append((start, cur))
print("runs len>=3 (start_frame, length):")
for s, l in runs:
    if l >= 3:
        print(f"  frames {s}..{s+l-1} len={l} (~{l*83} ms)")

# mirror diffs distribution
md = np.array([float(np.mean(np.abs(small[i]-small[n-1-i]))) for i in range(n//2)])
print(f"mirror pair MAD: median={np.median(md):.3f} p25={np.percentile(md,25):.3f} p75={np.percentile(md,75):.3f} max={md.max():.3f}")
# where is the largest frame-to-frame jump (loop seam?)
print(f"max consecutive diff at frame {int(np.argmax(diffs))+1} MAD={diffs.max():.2f}")
# low-motion segments: rolling sum of diffs over 12 frames (~1s)
roll = np.convolve(diffs, np.ones(12), mode='valid')
order = np.argsort(roll)[:5]
for o in order:
    print(f"lowest-motion 1s window: frames {o+1}..{o+12} total MAD={roll[o]:.2f}")
