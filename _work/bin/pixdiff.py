# pixdiff.py <profile dir>: compare each develop capture with the same capture of app/ and kbd/.
import os, sys
from PIL import Image, ImageChops
d = sys.argv[1]
for v in ("app", "kbd"):
    for f in sorted(os.listdir(os.path.join(d, v))):
        if not f.endswith(".png"): continue
        a = os.path.join(d, "develop", f)
        if not os.path.exists(a): print(v, f, "no develop capture"); continue
        A, B = Image.open(a).convert("RGB"), Image.open(os.path.join(d, v, f)).convert("RGB")
        if A.size != B.size: print(v, f, "size", A.size, B.size); continue
        # The status bar (clock) is left out: argv[2] px from the upper edge.
        bar_px = int(sys.argv[2]) if len(sys.argv) > 2 else 0
        bar = ImageChops.difference(A.crop((0, 0, A.width, bar_px)), B.crop((0, 0, B.width, bar_px))).getbbox() if bar_px else None
        A, B = A.crop((0, bar_px, A.width, A.height)), B.crop((0, bar_px, B.width, B.height))
        diff = ImageChops.difference(A, B)
        if "dialogue" in f:
            # The dialog card alone: the run of its surface colour around the centre of the screen.
            cx, cy = A.width // 2, A.height // 2
            from collections import Counter
            c0 = Counter(A.crop((cx - 100, cy - 100, cx + 100, cy + 100)).getdata()).most_common(1)[0][0]
            mask = Image.eval(ImageChops.difference(A, Image.new("RGB", A.size, c0)).convert("L"), lambda v: 255 if v == 0 else 0)
            card = mask.getbbox()
            # Inside its rounded corners, which show the screen behind.
            if card:
                k = 40
                card = (card[0] + k, card[1] + k, card[2] - k, card[3] - k)
            cd = ImageChops.difference(A.crop(card), B.crop(card)).getbbox() if card else "?"
            print(f"  {v}/{f}: dialog card {card}: {'IDENTICAL' if cd is None else cd}")
        box = diff.getbbox()
        n = sum(1 for p in diff.getdata() if p != (0, 0, 0)) if box else 0
        print(f"{v}/{f}: {'IDENTICAL' if not box else f'{n} px differ ({100*n/(A.width*A.height):.2f} %), bbox {box}'} below the status bar" + (" (status bar differs)" if bar else ""))
