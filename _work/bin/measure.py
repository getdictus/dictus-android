# measure.py <dir...>: IME window, row pitch, letter column and space above the keyboard, in dp,
# from <dir>/metrics.txt and the *-kbd-*-1-lettres.png captures.
import re, sys
sys.path.insert(0, __file__.rsplit("/", 1)[0])
from PIL import Image
import keys as K
for prof in sys.argv[1:]:
    lines = {l.split()[0]: l for l in open(f"{prof}/metrics.txt")}
    for v in ("clair-n", "sombre-n", "clair-p13", "sombre-p13"):
        for o in ("portrait", "paysage"):
            name = f"{v}-kbd-{o}-1-lettres"
            if name not in lines:
                continue
            l = lines[name]
            f = tuple(map(int, re.search(r"ime=\((-?\d+), (-?\d+), (-?\d+), (-?\d+)\)", l).groups()))
            dpi = int(re.search(r"density=(\d+)", l).group(1))
            nav = re.search(r"'navigationBars': \((\d+), (\d+), (\d+), (\d+)\)", l)
            im = Image.open(f"{prof}/{name}.png"); W, H = im.size
            k = 160 / dpi
            bands = K.key_rows(f"{prof}/{name}.png", f[1], dpi, f[0], f[2])
            bands = [b for b in bands if not nav or b[1] < int(nav.group(2)) or int(nav.group(1)) > 0][-4:]
            pitch = (bands[-1][0] - bands[0][0]) / 3 * k
            gap = ""
            if nav and int(nav.group(1)) == 0:
                gap = f" last row ends {(int(nav.group(2)) - bands[-1][1]) * k:.0f}dp above nav bar"
            print(f"{prof:10} {v:10} {o:8} screen {W*k:.0f}x{H*k:.0f}dp  ime {f[3]-f[1]}px={(f[3]-f[1])*k:.0f}dp ({100*(f[3]-f[1])/H:.0f}%) width {(f[2]-f[0])*k:.0f}dp  row pitch {pitch:.1f}dp  letter col {(f[2]-f[0])/10*k:.1f}dp  above {f[1]*k:.0f}dp{gap}")
