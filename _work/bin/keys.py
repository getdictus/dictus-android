# keys.py <png> <ime_top_px> <density>: find key rows and key boxes in the Dictus keyboard.
# Prints one line per row: y_top-y_bottom (dp) and each key x-range (px), plus the key sizes in dp.
import sys
from collections import Counter
from PIL import Image


def rows_and_keys(path, top, dpi):
    im = Image.open(path).convert("RGB")
    W, H = im.size
    px = im.load()
    # background = most common colour of the keyboard area
    bg = Counter(px[x, y] for y in range(top, H, 7) for x in range(0, W, 7)).most_common(1)[0][0]

    def diff(p):
        return sum(abs(a - b) for a, b in zip(p, bg)) > 24

    counts = [sum(diff(px[x, y]) for x in range(0, W, 3)) / (W / 3) for y in range(top, H)]
    rows, start = [], None
    for i, c in enumerate(counts):
        on = c > 0.30
        if on and start is None:
            start = i
        elif not on and start is not None:
            if i - start > 8 * dpi / 160:
                rows.append((top + start, top + i - 1))
            start = None
    out = []
    for y0, y1 in rows:
        ym = (y0 + y1) // 2
        keys, xs = [], None
        for x in range(W):
            d = diff(px[x, ym])
            if d and xs is None:
                xs = x
            elif not d and xs is not None:
                if x - xs > 6 * dpi / 160:
                    keys.append((xs, x - 1))
                xs = None
        if xs is not None and W - xs > 6 * dpi / 160:
            keys.append((xs, W - 1))
        out.append(((y0, y1), keys))
    return bg, out


if __name__ == "__main__":
    path, top, dpi = sys.argv[1], int(sys.argv[2]), int(sys.argv[3])
    bg, rows = rows_and_keys(path, top, dpi)
    k = 160 / dpi
    print("bg", bg)
    for (y0, y1), keys in rows:
        ws = [round((b - a + 1) * k) for a, b in keys]
        print(f"row y={y0}-{y1}px h={round((y1 - y0 + 1) * k)}dp n={len(keys)} widths_dp={ws} centres={[(a + b) // 2 for a, b in keys]}")


def key_rows(path, top, dpi, xmin=0, xmax=None):
    """Bands of y (px) where many horizontal colour edges sit: key rows and the bar."""
    im = Image.open(path).convert("RGB")
    W, H = im.size
    xmax = xmax or W
    px = im.load()
    bands, start = [], None
    for y in range(top, H):
        n = 0
        prev = px[xmin, y]
        for x in range(xmin + 1, xmax):
            p = px[x, y]
            if sum(abs(a - b) for a, b in zip(p, prev)) > 9:
                n += 1
            prev = p
        on = n >= 6
        if on and start is None:
            start = y
        elif not on and start is not None:
            bands.append((start, y - 1)); start = None
    if start is not None:
        bands.append((start, H - 1))
    return [b for b in bands if (b[1] - b[0]) * 160 / dpi >= 30]
