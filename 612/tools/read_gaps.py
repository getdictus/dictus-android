"""For each pair of the sentences: release -> typed -> listens again, the second finger-down, and what kept the main thread busy.
read_gaps.py <trace log> <results tsv> <section> [examples]"""
import re, sys, collections, statistics as st
log, tsv, section = sys.argv[1:4]; ex = int(sys.argv[4]) if len(sys.argv) > 4 else 0
ev = [(float(m[1]), m[2]) for m in (re.search(r'T609\s*: ([\d.]+) (.*)', l) for l in open(log, errors='replace')) if m]
res = [r for r in (l.rstrip('\n').split('\t') for l in open(tsv)) if r[0] == section]
sent = ''.join(r[1].split('/')[1] for r in res)
down = [i for i, e in enumerate(ev) if e[1].startswith('window ACTION_DOWN')][-len(sent):]
rows = collections.defaultdict(list); off = 0; shown = 0
for r in res:
    s = r[1].split('/')[1]
    for n in range(1, len(s)):
        if s[n] == s[n-1] != ' ':
            a, b = down[off+n-1], down[off+n]; k = s[n]
            up = next(t for t, w in ev[a:] if w.startswith('window ACTION_UP'))
            upat = next(float(re.search(r'at=(\d+)', w)[1]) for t, w in ev[a:] if w.startswith('window ACTION_UP'))
            typed = next((t for t, w in ev[a:] if w == f'key {k} typed'), 0)
            li = next(t for t, w in ev[a+1:] if w == f'key {k} listens' and t > typed)
            recv = next(t for t, w in ev[b:] if w == f'key {k} receives the press')
            dat = float(re.search(r'at=(\d+)', ev[b][1])[1])
            started = any(w == f'key {k} starts' for t, w in ev[b:b+5] if t <= recv + 1)
            rows[s, n, k].append((up-upat, typed-up, li-typed, recv-li, dat-upat, started))
            if not started and shown < ex and (s, n) not in [x[:2] for x in rows if x != (s, n, k) and False]:
                shown += 1; print('---', s[:n+1]); print('\n'.join('%.2f %s' % e for e in ev[a:b+10]))
    off += len(s)
print('sentence | pair | tries | started | medians, ms: release late at window, release->typed, typed->listens, second press minus listens (min)')
for (s, n, k), v in rows.items():
    m = lambda i: st.median(x[i] for x in v)
    print(f'{s[:n+1][-14:]!r:18} {k}{k} {len(v)} {sum(x[5] for x in v)} | {m(0):.1f} {m(1):.1f} {m(2):.1f} {m(3):.1f} ({min(x[3] for x in v):.1f})')
