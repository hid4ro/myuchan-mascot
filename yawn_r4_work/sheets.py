from PIL import Image, ImageDraw
import glob

files = sorted(glob.glob('frames/f*.png'))
N = len(files)

def sheet(idxs, crop, thumb, cols, out, label=True):
    rows = (len(idxs)+cols-1)//cols
    W = cols*thumb; H = rows*(thumb+14)
    s = Image.new('RGB', (W, H), 'white')
    d = ImageDraw.Draw(s)
    for i, fi in enumerate(idxs):
        im = Image.open(files[fi])
        if crop: im = im.crop(crop)
        im = im.resize((thumb, thumb))
        x = (i%cols)*thumb; y = (i//cols)*(thumb+14)
        s.paste(im, (x, y+14))
        if label: d.text((x+3, y+2), f'f{fi+1}', fill='black')
    s.save(out)
    print(out, s.size)

# all frames, every 2nd -> 120 thumbs
sheet(list(range(0, N, 2)), None, 120, 12, 'qc_sheet_all.png')
# face zoom every 4th -> 60 thumbs; face crop around eyes/muzzle
sheet(list(range(0, N, 4)), (270, 300, 700, 640), 130, 10, 'qc_sheet_face.png')
# compare: original, f001, f031, f061, f121, f181, f240
sel = [None, 0, 30, 60, 120, 180, 239]
thumbs = []
orig = Image.open('/home/hatch/workspace/mascot-apk/animation_assets/mascot_noear_padded.png').convert('RGB')
labels = ['ORIGINAL', 'f001', 'f031', 'f061', 'f121', 'f181', 'f240']
s = Image.new('RGB', (7*200, 214), 'white')
d = ImageDraw.Draw(s)
for i, fi in enumerate(sel):
    im = orig if fi is None else Image.open(files[fi])
    im = im.resize((200, 200))
    s.paste(im, (i*200, 14))
    d.text((i*200+3, 2), labels[i], fill='black')
s.save('qc_compare.png')
print('qc_compare.png', s.size)
