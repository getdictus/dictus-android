"""Follows every finger-down of a trace: sent by the injector, at the window, at the key, started, typed.
read_trace.py <trace log> <results tsv> <section>"""
import re, sys, statistics as st, collections
log, tsv, section = sys.argv[1:4]
ev = []
for l in open(log, errors='replace'):
    m = re.search(r'T609\s*: ([\d.]+) (.*)', l)
    if m: ev.append((float(m[1]), m[2]))
# A finger-down, then what its key did until the next one.
downs, gaps = [], []
listening, ended = {}, {}
for i, (t, w) in enumerate(ev):
    if w.startswith('window ACTION_DOWN'):
        downs.append(dict(t=t, at=float(re.search(r'at=(\d+)', w)[1]), i=i))
    m = re.match(r'key (.*) (listens|starts|receives the press|typed)$', w)
    if not m: continue
    k, what = m.groups()
    if what == 'typed': ended[k] = t
    if what == 'listens' and k in ended: gaps.append((k, ended.pop(k), t))
    if what == 'receives the press' and downs: downs[-1].update(key=k, recv=t)
    if what == 'starts' and downs: downs[-1]['started'] = True
res = [l.rstrip('\n').split('\t') for l in open(tsv)]
res = [r for r in res if r[0] == section]
sent = ''.join(r[1].split('/')[1] for r in res)
# The last len(sent) finger-downs are the sentences; those before are the control taps.
seq = downs[-len(sent):]
got = ''.join(d.get('key', '?') for d in seq)
print('finger-downs: sent', len(sent), '| at the window', len(seq), '| at the key', sum('recv' in d for d in seq), '| same keys in the same order', got == sent)
lost = [n for n, d in enumerate(seq) if not d.get('started')]
inside = lambda n: any(k == seq[n].get('key') and a < seq[n]['recv'] < b + .5 for k, a, b in gaps)
print('at the key but no gesture started:', len(lost), '| of which between two gestures of that key:', sum(map(inside, lost)))
missing = sum(len(r[1].split('/')[1]) - len(r[3].split('\u241f')[-1]) for r in res)
print('letters missing in the field:', missing)
pairs = [n for n in range(1, len(seq)) if sent[n] == sent[n - 1]]
c = collections.Counter(); off = 0
for r in res:
    s = r[1].split('/')[1]
    for n in range(1, len(s)):
        if s[n] == s[n - 1]: c[s, n, s[n], (off + n) in lost] += 1
    off += len(s)
for (s, n, ch, l), v in sorted(c.items()): print(f'  {s} | {ch}{ch} at {n} | {"lost" if l else "typed"}: {v}')
g = [b - a for _, a, b in gaps]
print('gap typed -> listens, ms: median %.1f, p90 %.1f, max %.1f' % (st.median(g), sorted(g)[int(.9 * len(g))], max(g)))
d = [x['t'] - x['at'] for x in seq]; print('finger-down late at the window, ms: median %.1f, p90 %.1f, max %.1f' % (st.median(d), sorted(d)[int(.9 * len(d))], max(d)))
if len(sys.argv) > 4:
    for n in lost[:int(sys.argv[4])]:
        i = seq[n]['i']; print('---', sent[max(0, n-6):n+1]); print('\n'.join('%.2f %s' % e for e in ev[i-16:i+9]))
