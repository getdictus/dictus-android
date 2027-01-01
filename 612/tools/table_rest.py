"""Every text obtained, counted, per gesture; the corpus as letters doubled and lost. table_rest.py <results folder>..."""
import sys, glob, os, collections
SEP = '\u241f'
def common(a, b):
    up = [0] * (len(b) + 1)
    for x in a:
        row = [0]
        for i, y in enumerate(b): row.append(up[i] + 1 if x == y else max(up[i + 1], row[i]))
        up = row
    return up[-1]
for d in sys.argv[1:]:
    print('\n#', os.path.basename(d))
    for p in sorted(glob.glob(d + '/*.tsv')):
        print('##', os.path.basename(p)[:-4]); g = collections.defaultdict(collections.Counter); c = collections.defaultdict(lambda: [0] * 4); late = 0; sw = 0
        for l in open(p, encoding='utf-8'):
            sec, gid, t, ans = l.rstrip('\n').split('\t')
            if sec == 'swipes': sw += int(ans); continue
            late = max(late, int(t) // 1000); o = '' if ans == '-' else ans.split(SEP)[-1]
            if sec == 'corpus':
                way, _, _, s = gid.split('/'); k = common(s, o.lower()); x = c[way]; x[0] += len(s); x[1] += len(o) - k; x[2] += len(s) - k; x[3] += s != o.lower()
            else: g[gid.split('/')[1]][o] += 1
        for w, x in c.items(): print(f'  {"one finger" if w == "taps" else "two thumbs"}: {x[0]} keys, {x[1]} doubled, {x[2]} lost, {x[3]} sentences wrong')
        for n, x in g.items(): print(f'  {n}:', dict(x))
        print(f'  swipes read: {sw}, worst injection lateness: {late} ms')
