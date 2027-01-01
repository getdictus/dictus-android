#!/usr/bin/env python3
"""Reads results/<develop|pr>/*.tsv: letters doubled and lost on the corpus, then the other gestures."""
import glob, os, collections
SEP = '\u241f'; HERE = os.path.dirname(os.path.abspath(__file__))
def common(a, b):
    up = [0] * (len(b) + 1)
    for x in a:
        row = [0]
        for i, y in enumerate(b): row.append(up[i] + 1 if x == y else max(up[i + 1], row[i]))
        up = row
    return up[-1]
def runs(v):
    out = []
    for x, s in sorted(v):
        if out and out[-1][2] == s: out[-1][1] = x
        else: out.append([x, x, s])
    return '  '.join(f"[{a:+d}..{b:+d}] {s or 'nothing'}" for a, b, s in out)
for v in ('develop', 'pr'):
    print(f'\n# {v}')
    for p in sorted(glob.glob(f'{HERE}/../results/{v}/*.tsv')):
        print(f'\n## {os.path.basename(p)[:-4]}')
        c = collections.defaultdict(lambda: [0, 0, 0, 0]); g = collections.defaultdict(collections.Counter); sw = collections.defaultdict(list)
        for l in open(p, encoding='utf-8'):
            sec, gid, late, ans = l.rstrip('\n').split('\t'); o = '' if ans == '-' else ans.split(SEP)[-1].lower()
            if sec == 'swipes': print(f'  swipes ended during {gid}: {ans}'); continue
            if sec == 'corpus':
                way, lang, _, s = gid.split('/'); k = common(s, o); t = c[lang, way]
                t[0] += len(s); t[1] += len(o) - k; t[2] += len(s) - k; t[3] += s != o
            elif sec == 'sweep': _, n, d = gid.split('/'); sw[n].append((int(d), o))
            else: g[gid.rsplit('/', 1)[0]][o or 'nothing'] += 1
        for k, t in c.items(): print(f'  corpus {k[0]} {k[1]}: {t[0]} keys, {t[1]} doubled, {t[2]} lost, {t[3]} sentences wrong')
        for n, r in sw.items(): print(f'  {n}: {len(r)} px, {sum(len(o) != 1 for _, o in r)} not one letter   {runs(r)}')
        for n, r in g.items(): print(f'  {n}:', dict(r))
