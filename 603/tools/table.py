#!/usr/bin/env python3
"""Reads results/<orientation>/<version> swipe-<on|off>.tsv: per border, what each pixel typed."""
import glob, os, collections
SEP = '\u241f'; HERE = os.path.dirname(os.path.abspath(__file__))
def runs(v):
    out = []
    for x, s in sorted(v):
        if out and out[-1][2] == s and out[-1][1] == x - 1: out[-1][1] = x
        else: out.append([x, x, s])
    return '  '.join(f"[{a:+d}..{b:+d}] {s or 'nothing'}" for a, b, s in out)
total = collections.Counter(); seen = []
for ori in ('portrait', 'landscape'):
    for p in sorted(glob.glob(f'{HERE}/../results/{ori}/*.tsv')):
        cfg = f'{ori}, {os.path.basename(p)[:-4]}'; seen.append(cfg); print(f'\n## {cfg}')
        sw = collections.defaultdict(list); g = collections.defaultdict(collections.Counter)
        for l in open(p, encoding='utf-8'):
            sec, gid, late, ans = l.rstrip('\n').split('\t'); o = '' if ans == '-' else ans.split(SEP)[-1].lower()
            name, off = gid.rsplit('/', 1)
            if sec == 'sweep': sw[name].append((int(off), o))
            elif sec == 'two': g[f'{name}, {off}'][o] += 1
            else: g[name][o or 'nothing'] += 1
        for n, v in sw.items():
            bad = [x for x, o in v if len(o) != 1]; total[cfg, 'n'] += len(v); total[cfg, 'bad'] += len(bad)
            print(f"  {n:26} {len(v)} px, {len(bad)} not one letter   {runs(v)}")
        two = {k: c for k, c in g.items() if k.startswith('two')}
        if two:
            want = lambda k: 'rf' if 'r+f' in k or 'r-f' in k else 'fg' if 'f+g' in k else 'rt'
            wrong = {k: dict(c) for k, c in two.items() if set(c) != {want(k)}}
            print(f'  two fingers: {sum(sum(c.values()) for c in two.values())} gestures, wrong: {wrong or "none"}')
        for k, c in g.items():
            if k not in two: print(f'  {k:26}', dict(c))
print('\n## total')
for c in seen: print(f"  {c:40} {total[c, 'bad']} of {total[c, 'n']} taps did not type one letter")
