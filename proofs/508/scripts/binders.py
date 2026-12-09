"""Synchronous binder calls of an IME's main thread, grouped by the slices they run under (#508).
usage: python3 -I binders.py TRACE PROCESS"""
import csv, io, re, subprocess, sys
from collections import defaultdict
trace, proc = sys.argv[1:3]
sql = f"""INCLUDE PERFETTO MODULE android.binder;
with b as (select binder_txn_id, client_dur, server_process from android_binder_txns where client_process='{proc}'
  and client_tid=(select pid from process where name='{proc}' limit 1))
select b.server_process, b.client_dur, (select group_concat(a.name, ' < ') from ancestor_slice(b.binder_txn_id) a) anc from b"""
out = subprocess.run(['/tmp/tp508/tps', '-q', '/dev/stdin', trace], input=sql, capture_output=True, text=True).stdout
agg = defaultdict(lambda: [0, 0])
for r in csv.DictReader(io.StringIO(out)):
    anc = re.sub(r'(eventTimeNano|id)=\S+|\d{4,}', '', r['anc'] or '')
    anc = re.sub(r'relayoutWindow#\S+', 'relayoutWindow', anc)
    parts = [p.strip()[:40] for p in anc.split(' < ')]
    key = (r['server_process'].split('/')[-1], ' < '.join(parts[:2] + parts[-2:]) if len(parts) > 4 else ' < '.join(parts))
    agg[key][0] += 1; agg[key][1] += int(r['client_dur'])
for (sp, k), (c, d) in sorted(agg.items(), key=lambda kv: -kv[1][1])[:20]:
    print(f'{d/1e6:7.1f} ms {c:4d}x  {sp:16s} {k}')
