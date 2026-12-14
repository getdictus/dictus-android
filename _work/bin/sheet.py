# sheet.py <profile dir> <after variant: app|kbd> <out png>: develop | after, one pair per row.
import os, sys
from PIL import Image, ImageDraw

d, after, out = sys.argv[1:4]
names = sorted(f for f in os.listdir(os.path.join(d, after)) if f.endswith(".png"))
H = 420  # each capture scaled to this height
rows = []
for n in names:
    a, b = os.path.join(d, "develop", n), os.path.join(d, after, n)
    if not os.path.exists(a):
        continue
    ims = []
    for p in (a, b):
        im = Image.open(p).convert("RGB")
        ims.append(im.resize((int(im.width * H / im.height), H)))
    rows.append((n, ims))
W = max(i[0].width + i[1].width for _, i in rows) + 60
sheet = Image.new("RGB", (W, len(rows) * (H + 34) + 10), "white")
draw = ImageDraw.Draw(sheet)
y = 10
for n, (A, B) in rows:
    draw.text((10, y), f"{n}   gauche : develop 09f20427   droite : {after} (tête de la PR)", fill="black")
    sheet.paste(A, (10, y + 20))
    sheet.paste(B, (A.width + 40, y + 20))
    y += H + 34
sheet.save(out, optimize=True)
print(out, sheet.size)
