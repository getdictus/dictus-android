# sheet.py <profile_dir> <theme> <title>: proof board planche-<theme>.png from <theme>-*.png
import sys, os, glob
from PIL import Image, ImageDraw, ImageFont
d, theme, title = sys.argv[1], sys.argv[2], sys.argv[3]
files = sorted(glob.glob(os.path.join(d, f"{theme}-*.png")))
H = 420
font = ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf', 15)
tfont = ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf', 26)
thumbs = []
for f in files:
    im = Image.open(f).convert('RGB')
    thumbs.append((os.path.basename(f)[len(theme) + 1:-4], im.resize((int(im.width * H / im.height), H), Image.LANCZOS)))
maxw, pad, lab = 2600, 14, 24
rows, row, x = [], [], pad
for name, t in thumbs:
    if row and x + t.width + pad > maxw:
        rows.append(row); row, x = [], pad
    row.append((name, t)); x += t.width + pad
if row: rows.append(row)
W = max(sum(t.width + pad for _, t in r) + pad for r in rows)
sheet = Image.new('RGB', (W, 52 + len(rows) * (H + lab + pad)), (24, 28, 40))
dr = ImageDraw.Draw(sheet)
dr.text((pad, 12), title, fill=(255, 255, 255), font=tfont)
y = 52
for r in rows:
    x = pad
    for name, t in r:
        sheet.paste(t, (x, y + lab)); dr.text((x, y + 4), name[:int(t.width / 8.5)], fill=(200, 210, 230), font=font)
        x += t.width + pad
    y += H + lab + pad
out = os.path.join(d, f"planche-{theme}.png")
sheet.save(out, optimize=True)
print(out, sheet.size)
