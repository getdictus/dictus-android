"""Long-press and delete-repeat timings (#508): IME slices and target InputConnection calls, ms after each hold's down.
usage: python3 -I hold.py TRACE IME TARGET"""
import csv, io, re, subprocess, sys
trace, ime, target = sys.argv[1:4]
def q(sql):
    return list(csv.DictReader(io.StringIO(subprocess.run(['/tmp/tp508/tps', '-q', '/dev/stdin', trace], input=sql, capture_output=True, text=True).stdout)))
off = [int(r['ts']) - int(r['v']) for r in q("select clock_value v, ts from clock_snapshot where clock_name='MONOTONIC' order by ts limit 1")][0]
ev = q(f"""select s.ts, s.dur, s.name from slice s join thread_track tt on s.track_id=tt.id join thread t using(utid) join process p using(upid)
 where p.name='{ime}' and t.tid=p.pid and s.name like 'deliverInputEvent%' order by s.ts""")
downs, last = [], None
for e in ev:
    et = int(re.search(r'eventTimeNano=(\d+)', e['name'])[1]) + off
    if last is None or et - last > 500e6: downs.append(et)
    last = et
ic = q(f"""select s.ts, s.name from slice s join thread_track tt on s.track_id=tt.id join thread t using(utid) join process p using(upid)
 where p.name='{target}' and s.name like 'InputConnection#%' and s.name not like '%getText%' and s.name not like '%getSurr%' and s.name not like '%getSelected%'
 and s.name not like '%CursorCaps%' and s.name not like '%getExtracted%' and s.name not like '%requestCursor%' order by s.ts""")
win = q(f"""select s.ts, s.name from slice s join thread_track tt on s.track_id=tt.id join thread t using(utid) join process p using(upid)
 where p.name='{ime}' and t.tid=p.pid and (s.name like 'relayoutWindow#first=true%' or s.name like '%opup%' or s.name like '%ongPress%' or s.name like '%Accent%' or s.name like '%MoreKeys%' or s.name like '%xpand%') order by s.ts""")
for i, d in enumerate(downs):
    end = downs[i + 1] if i + 1 < len(downs) else d + 6e9
    print(f'-- hold {i}')
    for w in win:
        t = (int(w['ts']) - d) / 1e6
        if 150 < t < (end - d) / 1e6: print(f'  {t:7.1f} ms  IME {w["name"][:60]}')
    xs = [((int(c['ts']) - d) / 1e6, c['name'].split('#')[1]) for c in ic if d <= int(c['ts']) < end]
    print('  target calls:', ' '.join(f'{t:.0f}:{n[:12]}' for t, n in xs))
