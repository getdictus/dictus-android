# peek.py <out.png> <h> <png...>: side-by-side review strip (not a proof board)
import sys
from PIL import Image
out, h, files = sys.argv[1], int(sys.argv[2]), sys.argv[3:]
ims = [Image.open(f).convert("RGB") for f in files]
ims = [i.resize((int(i.width * h / i.height), h)) for i in ims]
W = sum(i.width for i in ims) + 6 * len(ims)
s = Image.new("RGB", (W, h), (255, 0, 255)); x = 0
for i in ims:
    s.paste(i, (x, 0)); x += i.width + 6
s.save(out)
