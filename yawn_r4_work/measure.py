import numpy as np
from PIL import Image
import glob, json

files = sorted(glob.glob('frames/f*.png'))
def gold_mask(a):
    r = a[:,:,0].astype(int); g = a[:,:,1].astype(int); b = a[:,:,2].astype(int)
    return (r>140) & (g>80) & (g<205) & (b<105) & ((r-b)>70)

# calibrate eye region from frame 1
a1 = np.asarray(Image.open(files[0]).convert('RGB'))
m = gold_mask(a1)
ys, xs = np.where(m)
print('f001 gold px total:', int(m.sum()), 'bbox x', xs.min(), xs.max(), 'y', ys.min(), ys.max())
x0, x1 = max(0, xs.min()-30), min(960, xs.max()+30)
y0, y1 = max(0, ys.min()-25), min(960, ys.max()+25)
print('eye region:', x0, x1, y0, y1)

counts = []
for f in files:
    a = np.asarray(Image.open(f).convert('RGB'))
    counts.append(int(gold_mask(a[y0:y1, x0:x1]).sum()))
base = counts[0]
thr = 0.25 * base
below = [i+1 for i, c in enumerate(counts) if c < thr]
print('base(f001)=', base, ' threshold25%=', thr)
print('frames below 25%:', len(below), below[:50])
print('min count:', min(counts), 'at frame', int(np.argmin(counts))+1)
print('counts every 10f:', {i+1: counts[i] for i in range(0, len(counts), 10)})
print('last frame count:', counts[-1])
json.dump({'base': base, 'counts': counts, 'below25': below, 'region': [x0,x1,y0,y1]}, open('gold_counts.json','w'))
