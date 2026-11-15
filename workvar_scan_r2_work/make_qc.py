from PIL import Image, ImageDraw
import numpy as np, os, json

W = os.path.expanduser('~/workspace/mascot-apk/workvar_scan_r2_work')
FR = os.path.join(W, 'frames')
N = 120
frames = [Image.open(os.path.join(FR, f'f{i:04d}.png')).convert('RGB') for i in range(1, N+1)]

def label(img, text):
    d = ImageDraw.Draw(img)
    d.rectangle([0, 0, 44, 16], fill=(0, 0, 0))
    d.text((3, 3), text, fill=(255, 255, 0))
    return img

# 1) Full contact sheet: 120 frames, 10 cols x 12 rows, thumb 160px
tw = 160
sheet = Image.new('RGB', (10*tw, 12*tw), (255, 255, 255))
for i, f in enumerate(frames):
    t = f.resize((tw, tw))
    label(t, f'{i+1}')
    sheet.paste(t, ((i % 10)*tw, (i//10)*tw))
sheet.save(os.path.join(W, 'qc_sheet_all.png'))

# 2) Face+ear zoom sheets: crop x220-730, y90-560 -> 4 sheets of 30 (6x5)
crop_box = (220, 90, 730, 560)
cw, ch = 255, 235
for s in range(4):
    sh = Image.new('RGB', (6*cw, 5*ch), (255, 255, 255))
    for j in range(30):
        idx = s*30 + j
        c = frames[idx].crop(crop_box).resize((cw, ch))
        label(c, f'{idx+1}')
        sh.paste(c, ((j % 6)*cw, (j//6)*ch))
    sh.save(os.path.join(W, f'qc_sheet_face_{s+1}.png'))

# 3) Metrics (secondary aids only)
def arr(f): return np.asarray(f).astype(int)
def is_fg(a):  # non-background mask
    return (255 - a.min(axis=2)) > 14

metrics = []
for i, f in enumerate(frames):
    a = arr(f)
    fg = is_fg(a)
    ys, xs = np.where(fg)
    bbox = [int(xs.min()), int(ys.min()), int(xs.max()), int(ys.max())]
    # ear tips: topmost fg pixel in left-ear x band and right-ear x band (upper head zone y<330)
    def tip(x0, x1):
        sub = fg[:330, x0:x1]
        yy, _ = np.where(sub)
        return int(yy.min()) if len(yy) else -1
    tip_l = tip(290, 420)   # character's right ear (image left)
    tip_r = tip(520, 650)   # character's left ear (image right)
    # golden iris pixels in eye band y 415-475, x 295-625: gold = high R, mid G, low B
    band = a[415:475, 295:625]
    gold = ((band[:,:,0] > 170) & (band[:,:,1] > 100) & (band[:,:,1] < 200) & (band[:,:,2] < 110)).sum()
    # dark lash/pupil pixels in same band
    dark = (band.max(axis=2) < 90).sum()
    metrics.append(dict(frame=i+1, bbox=bbox, tip_l=tip_l, tip_r=tip_r, gold=int(gold), dark=int(dark)))

# first vs last face-crop diff
d = np.abs(arr(frames[0].crop(crop_box)) - arr(frames[-1].crop(crop_box))).mean()
d_full = np.abs(arr(frames[0]) - arr(frames[-1])).mean()
gold = [m['gold'] for m in metrics]
print('gold min/max/mean:', min(gold), max(gold), round(sum(gold)/len(gold), 1))
print('gold per frame:', gold)
print('tip_l range:', min(m['tip_l'] for m in metrics), max(m['tip_l'] for m in metrics))
print('tip_r range:', min(m['tip_r'] for m in metrics), max(m['tip_r'] for m in metrics))
bb = [m['bbox'] for m in metrics]
print('bbox x0 range:', min(b[0] for b in bb), max(b[0] for b in bb), '| y0:', min(b[1] for b in bb), max(b[1] for b in bb), '| x1:', min(b[2] for b in bb), max(b[2] for b in bb), '| y1:', min(b[3] for b in bb), max(b[3] for b in bb))
print('first-vs-last face crop mean abs diff:', round(float(d), 2), '| full frame:', round(float(d_full), 2))
json.dump(metrics, open(os.path.join(W, 'metrics.json'), 'w'), indent=1)
print('sheets saved')
