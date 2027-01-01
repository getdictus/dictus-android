"""Where in each sentence the letter takes long to type: release at the window -> typed, by position. slow_keys.py <trace log> <tsv> <section>"""
import re, sys, collections, statistics as st
log, tsv, section = sys.argv[1:4]
ev = [(float(m[1]), m[2]) for m in (re.search(r'T609\s*: ([\d.]+) (.*)', l) for l in open(log, errors='replace')) if m]
res = [r for r in (l.rstrip('\n').split('\t') for l in open(tsv)) if r[0] == section]
sent = ''.join(r[1].split('/')[1] for r in res)
down = [i for i, e in enumerate(ev) if e[1].startswith('window ACTION_DOWN')][-len(sent):] + [len(ev)]
d = collections.defaultdict(list); off = 0
for r in res:
    s = r[1].split('/')[1]
    for n, k in enumerate(s):
        seg = ev[down[off + n]:down[off + n + 1]]
        up = next((t for t, w in seg if w.startswith('window ACTION_UP')), None); ty = next((t for t, w in seg if w == f'key {k} typed'), None)
        sel = max([float(w.split()[1]) for t, w in seg if w.startswith('busy') and 'HandlerCaller' in w] or [0])
        if up and ty: d[s, n].append((ty - up, sel))
    off += len(s)
for s in dict.fromkeys(s for s, _ in d):
    slow = [(n, round(st.median(x[0] for x in d[s, n]), 1), round(st.median(x[1] for x in d[s, n]), 1)) for n in range(len(s)) if (s, n) in d and st.median(x[0] for x in d[s, n]) > 18]
    print(s, '| all keys median %.1f ms' % st.median(x[0] for (q, _), v in d.items() if q == s for x in v)); print('   slow (index, typed letter takes ms, IME message ms):', [(f'…{s[max(0,n-5):n+1]}', *z) for n, *z in slow])
