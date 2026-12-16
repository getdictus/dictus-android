"""Proof boards for #560: iOS outline (computed), develop, this PR, this PR + iOS outline in red.

iOS geometry: getdictus/dictus-ios@dcfd248 KeyOverlayView.getOverlayPoints (wide branch when the
overlay is at least two key cells wide, else the regular bubble), KeyboardView.applyOverlayConstraints
and longpress(didCreateOverlayContentView:), Theme.swift iPhone constants: popupCornerRadius 12,
keyCornerRadius 10, keyHorizontalMargin 3; option width min(kbW/10, (kbW - 24 - 3)/n).
Drawn on the Android keys measured in the develop capture, iOS pt = Android dp.
"""
import math
import sys
from PIL import Image, ImageDraw, ImageFont

SP = sys.argv[1]
DP = 2.75  # 440 dpi
ACCENTS = {"a": 9, "e": 7, "o": 9, "y": 1, "n": 2}


def tangent_path(points):
    """Sampled polygon of CG addArc(tangent1End:tangent2End:radius:) through (x, y, r) points."""
    out = [points[0][:2]]
    cur = points[0][:2]
    for i in range(1, len(points) - 1):
        px, py, r = points[i]
        nx, ny = points[i + 1][:2]
        a = (cur[0] - px, cur[1] - py)
        b = (nx - px, ny - py)
        la, lb = math.hypot(*a), math.hypot(*b)
        if la == 0 or lb == 0 or r <= 0:
            out.append((px, py)); cur = (px, py); continue
        ua, ub = (a[0] / la, a[1] / la), (b[0] / lb, b[1] / lb)
        ang = math.acos(max(-1, min(1, ua[0] * ub[0] + ua[1] * ub[1])))
        if abs(math.sin(ang)) < 1e-4:
            out.append((px, py)); cur = (px, py); continue
        reach = r / math.tan(ang / 2)
        start = (px + ua[0] * reach, py + ua[1] * reach)
        end = (px + ub[0] * reach, py + ub[1] * reach)
        bis = (ua[0] + ub[0], ua[1] + ub[1]); lbis = math.hypot(*bis)
        c = (px + bis[0] / lbis * r / math.sin(ang / 2), py + bis[1] / lbis * r / math.sin(ang / 2))
        s0 = math.atan2(start[1] - c[1], start[0] - c[0]); e0 = math.atan2(end[1] - c[1], end[0] - c[0])
        sw = e0 - s0
        if sw > math.pi: sw -= 2 * math.pi
        if sw < -math.pi: sw += 2 * math.pi
        out.append(start)
        for k in range(1, 17):
            t = s0 + sw * k / 16
            out.append((c[0] + r * math.cos(t), c[1] + r * math.sin(t)))
        cur = end
    out.append(points[-1][:2])
    return out


def key_rect(im, cx, cy):
    """The held key's drawn rect, by colour runs from a point inside it."""
    px = im.load()
    W, H = im.size
    ref = px[cx, cy]
    same = lambda p: sum(abs(p[i] - ref[i]) for i in range(3)) < 24
    y = cy
    l = cx
    while l > 0 and same(px[l - 1, y]): l -= 1
    r = cx
    while r < W - 1 and same(px[r + 1, y]): r += 1
    x = r + 30 if r + 40 < W else l - 30
    ref = px[x, cy]
    t = cy
    while t > 0 and same(px[x, t - 1]): t -= 1
    b = cy
    while b < H - 1 and same(px[x, b + 1]): b += 1
    return l, t, r + 1, b + 1


def ios_outline(kbW, key, n, strip_bottom):
    kl, kt, kr, kb = key
    cell = kbW / 10
    m, R, KR = 3 * DP, 12 * DP, 10 * DP
    w = min(cell, (kbW - 2 * R - m) / n)
    width = n * w + m + 2 * R
    left = min(max((kl + kr) / 2 - width / 2, 0), kbW - width)
    top = strip_bottom - 48 * DP
    bh = strip_bottom - top
    bottom = kb + 0.5 * DP
    x0, x1 = kl - left, kr - left
    if width < 2 * cell:  # regular bubble
        y = bh + R
        pts = [(width / 2, 0, R), (0, 0, R), (0, bh, R), (x0, y, R), (x0, bottom - top, KR),
               (x1, bottom - top, KR), (x1, y, R), (width, bh, R), (width, 0, R), (width / 2, 0, R)]
    else:  # wide branch
        lr = 0 if x0 < R else R
        rr = 0 if x1 > width - R else R
        pts = [(width / 2, 0, R), (0, 0, R), (0, bh, lr), (x0, bh, R), (x0, bottom - top, KR),
               (x1, bottom - top, KR), (x1, bh, R), (width, bh, rr), (width, 0, R), (width / 2, 0, R)]
    return [(x + left, y + top) for x, y in tangent_path(pts)]


def android_strip(kbW, key, n, inset=11):
    kl, kt, kr, kb = key
    cellp = min(round(44 * DP), int((kbW - 2 * inset - 2 * round(12 * DP)) / n))
    sw = n * cellp + 2 * round(12 * DP)
    left = min(max(kl + ((kr - kl) - sw) // 2, inset), kbW - sw - inset)
    return left, left + sw


def board(orient, letters, gap_px, crop_w):
    font = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 26)
    rows = []
    for letter, cx, cy in letters:
        dev = Image.open(f"{SP}/raw/before-{orient}-{letter}.png").convert("RGB")
        pr = Image.open(f"{SP}/raw/after-{orient}-{letter}.png").convert("RGB")
        kbW = dev.size[0]
        key = key_rect(pr, cx, cy + 30)
        n = ACCENTS[letter.split("-")[0]]
        sb = key[1] - gap_px
        poly = ios_outline(kbW, key, n, sb)
        sl, sr = android_strip(kbW, key, n)
        x0 = max(0, min(sl, min(p[0] for p in poly)) - 50)
        x1 = min(kbW, max(sr, max(p[0] for p in poly)) + 50)
        # Every row the same width, so the columns line up under their headings.
        # Centred on the held key when the strip is wider than the crop: the tail is what matters.
        if x1 - x0 > crop_w:
            x0 = (key[0] + key[2]) // 2 - crop_w // 2
        x0 = max(0, min(x0, kbW - crop_w)); x1 = x0 + crop_w
        y0 = int(sb - 48 * DP - 12)  # no higher: the field above holds a draft
        y1 = key[3] + 40
        box = (int(x0), y0, int(x1), y1)
        ios = dev.copy()
        d = ImageDraw.Draw(ios, "RGBA")
        d.rectangle((0, 0, kbW, dev.size[1]), fill=(10, 22, 40, 200))
        d.polygon(poly, fill=(54, 62, 82, 255), outline=(255, 255, 255, 255))
        over = pr.copy()
        ImageDraw.Draw(over).line(poly + [poly[0]], fill=(255, 40, 40), width=3)
        cols = [ios.crop(box), dev.crop(box), pr.crop(box), over.crop(box)]
        cw, ch = cols[0].size
        row = Image.new("RGB", (4 * cw + 3 * 12, ch + 44), (255, 255, 255))
        rd = ImageDraw.Draw(row)
        for i, c in enumerate(cols):
            row.paste(c, (i * (cw + 12), 44))
        rd.text((6, 8), f"« {letter.replace('-pick', ' » slid onto « ÿ')} » ({n} accent{'s' if n > 1 else ''}), key {key[0]}..{key[2]} px", fill=(0, 0, 0), font=font)
        rows.append(row)
    heads = ["iOS outline computed from dictus-ios@dcfd248 code (NOT a screenshot)",
             "before: PR head d85efbd9", "after: this push", "after + iOS outline (red)"]
    W = max(r.size[0] for r in rows)
    out = Image.new("RGB", (W, sum(r.size[1] + 16 for r in rows) + 60), (255, 255, 255))
    od = ImageDraw.Draw(out)
    cw = (rows[0].size[0] - 36) // 4
    for i, h in enumerate(heads):
        od.text((i * (cw + 12) + 6, 16), h, fill=(0, 0, 0), font=ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 22 if cw < 700 else 26))
    y = 60
    for r in rows:
        out.paste(r, (0, y)); y += r.size[1] + 16
    return out


# Key centres (px) as driven; gaps are the two drawn key margins (5.5 dp upright, 4 dp turned).
board("port", [("e", 270, 1634), ("y", 594, 1634)], 2 * round(5.5 * DP), 1080).save(f"{SP}/board/560-portrait.png")
board("land", [("y", 1252, 558), ("y-pick", 1252, 558), ("n", 1596, 778)], 2 * round(4 * DP), 1100).save(f"{SP}/board/560-landscape.png")
