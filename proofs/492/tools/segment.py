"""Cut the corpus clips into windows of at most 15 s, at the quietest 100 ms near evenly
spaced targets (the cut rule of ParakeetWindows.kt, without its 1 s margins and stitching).

Usage: python3 -I segment.py <voices_dir> <files.txt> <out_dir>
Writes <out_dir>/<clip>-NN.wav and prints one line per clip: clip<TAB>lang<TAB>seg,seg,...
"""
import math
import os
import struct
import sys
import wave

SR = 16000
MAX_S = 15.0
FRAME = SR // 50          # 20 ms
QUIET_FRAMES = 5          # 100 ms
SEARCH_BEFORE_S = 2.5
SEARCH_AFTER_S = 1.5


def read(path):
    with wave.open(path) as w:
        assert w.getframerate() == SR and w.getnchannels() == 1 and w.getsampwidth() == 2
        raw = w.readframes(w.getnframes())
    return list(struct.unpack("<%dh" % (len(raw) // 2), raw)), raw


def quietest(samples, lo, hi):
    """Start of the quietest 100 ms window in [lo, hi), by RMS over 20 ms frames."""
    best, best_e = lo, None
    pos = lo
    while pos + FRAME * QUIET_FRAMES <= hi:
        e = 0.0
        for i in range(pos, pos + FRAME * QUIET_FRAMES, 4):
            e += samples[i] * samples[i]
        if best_e is None or e < best_e:
            best, best_e = pos, e
        pos += FRAME
    return best + FRAME * QUIET_FRAMES // 2


def cuts(samples):
    n = len(samples)
    if n <= MAX_S * SR:
        return [0, n]
    pieces = math.ceil(n / (MAX_S * SR - SEARCH_AFTER_S * SR))
    out = [0]
    for k in range(1, pieces):
        target = int(n * k / pieces)
        lo = max(out[-1] + SR, target - int(SEARCH_BEFORE_S * SR))
        hi = min(n, target + int(SEARCH_AFTER_S * SR), out[-1] + int(MAX_S * SR))
        out.append(quietest(samples, lo, hi))
    out.append(n)
    # A last piece over the limit gets one more cut.
    assert all(b - a <= MAX_S * SR for a, b in zip(out, out[1:])), out
    return out


def main():
    voices, files, out_dir = sys.argv[1:4]
    os.makedirs(out_dir, exist_ok=True)
    for rel in open(files).read().split():
        samples, raw = read(os.path.join(voices, rel))
        clip = os.path.basename(rel)[:-4]
        lang = clip[:2]
        if rel.startswith("pierre/"):
            clip = "pierre-" + clip
        cs = cuts(samples)
        segs = []
        for i, (a, b) in enumerate(zip(cs, cs[1:])):
            p = os.path.join(out_dir, "%s-%02d.wav" % (clip, i))
            with wave.open(p, "wb") as w:
                w.setnchannels(1)
                w.setsampwidth(2)
                w.setframerate(SR)
                w.writeframes(raw[a * 2:b * 2])
            segs.append(os.path.basename(p))
        print(clip, lang, ",".join(segs), sep="\t")


main()
