"""Drawn key spans on a keyboard capture (#508): runs of key pixels along a row line and down a column line.
usage: python3 -I geo.py PNG BG_X BG_Y  ROW:y [ROW:y ...] COL:x [COL:x ...]
A pixel is a key pixel when it differs from the background (read at BG_X,BG_Y) by more than 12 in a channel."""
import sys
from PIL import Image
im = Image.open(sys.argv[1]).convert('RGB'); W, H = im.size
bg = im.getpixel((int(sys.argv[2]), int(sys.argv[3])))
key = lambda p: max(abs(a - b) for a, b in zip(p, bg)) > 12
def runs(vals):
    out, st = [], None
    for i, v in enumerate(vals + [False]):
        if v and st is None: st = i
        if not v and st is not None:
            if i - st > 20: out.append((st, i - 1))
            st = None
    return out
print('background', bg)
for a in sys.argv[4:]:
    kind, v = a.split(':'); v = int(v)
    if kind == 'ROW':
        r = runs([key(im.getpixel((x, v))) for x in range(W)])
    else:
        r = runs([key(im.getpixel((v, y))) for y in range(H)])
    print(kind, v, ' '.join(f'[{s},{e}]w{e-s+1}' for s, e in r))
