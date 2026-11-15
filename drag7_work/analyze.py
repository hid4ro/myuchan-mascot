import json, numpy as np
from PIL import Image
import os

N=240
frames=[]
for i in range(N):
    im=Image.open(f'frames/f{i+1:03d}.png').convert('RGB')
    frames.append(np.asarray(im).astype(np.int16))
arr=np.stack(frames)  # 240,480,480,3

# foreground = not near-white
fg = (arr.sum(axis=3) < 720)  # threshold

bboxes=[]; centroids=[]; toprow=[]
for i in range(N):
    m=fg[i]
    ys,xs=np.nonzero(m)
    top,bottom,left,right=int(ys.min()),int(ys.max()),int(xs.min()),int(xs.max())
    bboxes.append([top,bottom,left,right])
    centroids.append([float(ys.mean()),float(xs.mean())])
    toprow.append(int(m[0].sum()))

# consecutive frame diffs (mean abs diff)
diffs=[]
prev=None
for i in range(N):
    if prev is not None:
        diffs.append(float(np.abs(arr[i]-prev).mean()))
    prev=arr[i]

# centroid movement stats
cen=np.array(centroids)
cen_dev=np.abs(cen-cen[0])
print("bbox f0:", bboxes[0], " f239:", bboxes[-1])
print("f0 vs f239 mean abs diff:", float(np.abs(arr[0]-arr[-1]).mean()))
print("toprow fg pixels: max", max(toprow), "frames with >0:", sum(1 for t in toprow if t>0))
tops=[b[0] for b in bboxes]
print("bbox top: min", min(tops), "max", max(tops))
print("centroid y: min %.1f max %.1f start %.1f end %.1f"%(cen[:,0].min(),cen[:,0].max(),cen[0,0],cen[-1,0]))
print("centroid x: min %.1f max %.1f start %.1f end %.1f"%(cen[:,1].min(),cen[:,1].max(),cen[0,1],cen[-1,1]))
print("max centroid dev from f0: dy %.1f dx %.1f (at 480 scale)"%(cen_dev[:,0].max(),cen_dev[:,1].max()))
print("diff median %.3f max %.3f"%(np.median(diffs),max(diffs)))
# motion profile: per-frame diff to find segments
seg=[]
for i,d in enumerate(diffs):
    seg.append(round(d,2))
print("diffs every 8 frames:", [seg[i] for i in range(0,len(seg),8)])
json.dump({"bboxes":bboxes,"centroids":centroids,"toprow":toprow,"diffs":diffs}, open('metrics.json','w'))
