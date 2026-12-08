# measure.py <profile...>: keyboard height, share of the screen, row pitch and key width in dp
import re, sys
sys.path.insert(0, __file__.rsplit("/", 1)[0])
from PIL import Image
import keys as K
for prof in sys.argv[1:]:
    lines = {l.split()[0]: l for l in open(f"{prof}/metrics.txt")}
    for theme in ("clair", "sombre"):
        for o in ("portrait", "paysage"):
            name = f"{theme}-kbd-{o}-1-lettres"
            if name not in lines:
                continue
            l = lines[name]
            f = tuple(map(int, re.search(r"ime=\((-?\d+), (-?\d+), (-?\d+), (-?\d+)\)", l).groups()))
            dpi = int(re.search(r"density=(\d+)", l).group(1))
            im = Image.open(f"{prof}/{name}.png"); W, H = im.size
            k = 160 / dpi
            bands = K.key_rows(f"{prof}/{name}.png", f[1], dpi, f[0], f[2])[-4:]
            pitch = (bands[-1][0] - bands[0][0]) / 3 * k
            vis = sum(b - a + 1 for a, b in bands) / 4 * k
            print(f"{prof:6} {theme:6} {o:8} screen {W*k:.0f}x{H*k:.0f}dp  ime {f[3]-f[1]}px={(f[3]-f[1])*k:.0f}dp ({100*(f[3]-f[1])/H:.0f}%)  keys {bands[-1][1]-bands[0][0]+1}px={(bands[-1][1]-bands[0][0]+1)*k:.0f}dp  row pitch {pitch:.1f}dp visible {vis:.0f}dp  letter col {(f[2]-f[0])/10*k:.1f}dp  above {f[1]*k:.0f}dp")
