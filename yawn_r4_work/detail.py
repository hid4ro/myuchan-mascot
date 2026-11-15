import numpy as np
from PIL import Image
import glob, json

files = sorted(glob.glob('frames/f*.png'))
def gold_mask(a):
    r = a[:,:,0].astype(int); g = a[:,:,1].astype(int); b = a[:,:,2].astype(int)
    return (r>140) & (g>80) & (g<205) & (b<105) & ((r-b)>70)
x0,x1,y0,y1 = 356,577,437,515
counts = []
for f in files:
    a = np.asarray(Image.open(f).convert('RGB'))
    counts.append(int(gold_mask(a[y0:y1, x0:x1]).sum()))
json.dump({'base': counts[0], 'counts': counts}, open('gold_counts.json','w'))
for lo,hi in [(10,26),(70,90),(130,150)]:
    print(f'f{lo}-f{hi}:', {i+1: counts[i] for i in range(lo-1,hi)})
base = counts[0]
print('frames >=25% except events; total below:', sum(1 for c in counts if c < 0.25*base))

def bbox(path):
    a = np.asarray(Image.open(path).convert('RGB')).astype(int)
    nonwhite = (np.abs(a - 255).sum(axis=2) > 60)
    ys, xs = np.where(nonwhite)
    return (int(xs.min()), int(ys.min()), int(xs.max()), int(ys.max()))
print('source bbox:', bbox('/home/hatch/workspace/mascot-apk/animation_assets/mascot_noear_padded.png'), 'size:', Image.open('/home/hatch/workspace/mascot-apk/animation_assets/mascot_noear_padded.png').size)
for fi in [0, 59, 119, 179, 239]:
    print(f'r4 f{fi+1} bbox:', bbox(files[fi]))
import subprocess
subprocess.run(['ffmpeg','-v','error','-y','-i','../yawn_r3_work/media-generation-yawn-r3-gen-0-1ecc211a-4684-475f-8a1c-4f1cd0aaadaf.mp4','-frames:v','1','/tmp/r3f001.png'])
print('r3 f001 bbox:', bbox('/tmp/r3f001.png'))
