"""Score nano_bench output against the dictus-test-voices manifest (#492).

Usage: python3 -I score.py <manifest.json> <files.txt> <run.tsv>[@label]...
Normalization is the iOS bench's `tokens` (dictus-ios tools/closing-phrase-bench/score.py
@768c86b6): NFC, lowercase, punctuation stripped, numbers not normalized. WER is pooled
over the clips of a group (errors / reference words), from the last pass of each run.
"""
import json
import re
import sys
import unicodedata
from collections import defaultdict


def tokens(text):
    text = unicodedata.normalize("NFC", text).lower()
    text = re.sub(r"[’`]", "'", text)
    text = re.sub(r"(?<!\w)[-']|[-'](?!\w)", " ", text)
    text = "".join(c if c.isalnum() or c in "-' " else " " for c in text)
    return text.split()


def errors(ref, hyp):
    prev = list(range(len(hyp) + 1))
    for i in range(1, len(ref) + 1):
        cur = [i] + [0] * len(hyp)
        for j in range(1, len(hyp) + 1):
            cur[j] = min(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + (ref[i - 1] != hyp[j - 1]))
        prev = cur
    return prev[-1]


def group(path, category):
    if path.startswith("pierre/"):
        return "real mic"
    return "TTS long" if category == "long-codeswitch" else "TTS short"


def clip_id(path):
    base = path.rsplit("/", 1)[1][:-4]
    return "pierre-" + base if path.startswith("pierre/") else base


def main():
    manifest, files = sys.argv[1], sys.argv[2]
    clips = {c["file"]: c for c in json.load(open(manifest))["clips"]}
    by_id = {clip_id(f): clips[f] for f in open(files).read().split()}
    labels, wer, perclip, timing = [], defaultdict(lambda: [0, 0]), defaultdict(dict), defaultdict(dict)
    for arg in sys.argv[3:]:
        path, _, label = arg.partition("@")
        label = label or path
        labels.append(label)
        rows = [l.rstrip("\n").split("\t") for l in open(path) if not l.startswith("#")]
        last = max(int(r[0]) for r in rows)
        for r in rows:
            p, cid, lang, nseg, audio, dec, hwm = r[:7]
            text = r[7] if len(r) > 7 else ""
            timing[label].setdefault(int(p), []).append((cid, float(audio), float(dec)))
            if int(p) != last:
                continue
            c = by_id[cid]
            ref = tokens(c["text"])
            e = errors(ref, tokens(text))
            perclip[cid][label] = (e, len(ref), text)
            for g in (group(c["file"], c["category"]), "all"):
                wer[(label, lang, g)][0] += e
                wer[(label, lang, g)][1] += len(ref)
    print("| language | group | " + " | ".join(labels) + " |")
    print("|---|---|" + "---|" * len(labels))
    for lang in ("fr", "en"):
        for g in ("TTS short", "TTS long", "real mic", "all"):
            cells = []
            for lb in labels:
                e, n = wer[(lb, lang, g)]
                cells.append(f"{100 * e / n:.1f} % ({e}/{n})" if n else "")
            if any(cells):
                print(f"| {lang} | {g} | " + " | ".join(cells) + " |")
    print()
    print("| clip | " + " | ".join(labels) + " |")
    print("|---|" + "---|" * len(labels))
    for cid in by_id:
        cells = []
        for lb in labels:
            if lb in perclip[cid]:
                e, n, _ = perclip[cid][lb]
                cells.append(f"{100 * e / n:.1f} % ({e}/{n})")
            else:
                cells.append("")
        print(f"| {cid} | " + " | ".join(cells) + " |")
    print()
    print("| run | pass | audio s | decode s | x real time |")
    print("|---|---|---|---|---|")
    for lb in labels:
        for p, rows in sorted(timing[lb].items()):
            a = sum(r[1] for r in rows)
            d = sum(r[2] for r in rows)
            print(f"| {lb} | {p} | {a:.1f} | {d:.1f} | {a / d:.1f} |")


main()
