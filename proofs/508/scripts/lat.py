"""Tap latency from a Perfetto trace (#508).
usage: python3 -I lat.py TRACE IME_PROCESS TARGET_PROCESS [TAPS_LOG]
Per tap (events grouped by gaps > 200 ms in the IME main thread's deliverInputEvent slices):
  down = first event's eventTimeNano, up = last event's eventTimeNano;
  highlight = present time of the first IME surface frame that starts after the down is delivered;
  text = present time of the first target-app surface frame that starts after InputConnection#commitText ends there.
Prints one TSV row per tap, then median and p90."""
import csv, io, re, statistics, subprocess, sys
trace, ime, target = sys.argv[1:4]
def q(sql):
    out = subprocess.run(['/tmp/tp508/tps', '-q', '/dev/stdin', trace], input=sql, capture_output=True, text=True).stdout
    return list(csv.DictReader(io.StringIO(out)))
ev = q(f"""select s.ts, s.dur, s.name, (select name from slice x where x.id=s.parent_id) parent from slice s join thread_track tt on s.track_id=tt.id join thread t using(utid) join process p using(upid)
 where p.name='{ime}' and t.tid=p.pid and s.name like 'deliverInputEvent%' order by s.ts""")
popf = q("select ts, dur from actual_frame_timeline_slice where layer_name like 'TX - Fen%' or layer_name like 'TX - Popup%' order by ts")
frames = q(f"""select s.ts, s.dur from slice s join thread_track tt on s.track_id=tt.id join thread t using(utid) join process p using(upid)
 where p.name='{ime}' and t.tid=p.pid and s.name like 'Choreographer#doFrame%' order by s.ts""")
utid = q(f"select utid from thread join process using(upid) where process.name='{ime}' and tid=pid")[0]['utid']
states = q(f"select ts, dur, state from thread_state where utid={utid} order by ts")
def blocked(a, b):
    t = 0
    for st in states:
        s0, s1 = int(st['ts']), int(st['ts']) + int(st['dur'])
        if s1 <= a or s0 >= b or st['state'] in ('Running', 'R', 'R+'): continue
        t += min(b, s1) - max(a, s0)
    return t
vib = q("select ts from slice where name='Vibrator::perform' order by ts")
imef = q("select ts, dur from actual_frame_timeline_slice where layer_name like 'TX - InputMethod%' order by ts")
tgtf = q(f"select ts, dur from actual_frame_timeline_slice where layer_name like 'TX - {target}%' order by ts")
commits = q(f"""select s.ts, s.dur from slice s join thread_track tt on s.track_id=tt.id join thread t using(utid) join process p using(upid)
 where p.name='{target}' and s.name='InputConnection#commitText' order by s.ts""")
snap = q("select clock_value v, ts from clock_snapshot where clock_name='MONOTONIC' order by ts limit 1")[0]
OFF = int(snap['ts']) - int(snap['v'])  # trace clock (BOOTTIME) minus MONOTONIC, the clock of eventTimeNano
starts = None
if len(sys.argv) > 4:  # the run's log: each tap's start (/proc/uptime, the trace's BOOTTIME clock)
    starts = [float(l.split()[3]) * 1e9 for l in open(sys.argv[4]) if l.startswith('tap ')]
taps, cur = [], []
for e in ev:
    e['ts'], e['dur'] = int(e['ts']), int(e['dur'])
    e['et'] = int(re.search(r'eventTimeNano=(\d+)', e['name'])[1]) + OFF
    if starts:
        k = sum(1 for t in starts if t <= e['et'])
        e['k'] = k
        if cur and cur[-1]['k'] != k:
            taps.append(cur); cur = []
    elif cur and e['et'] - cur[-1]['et'] > 200e6:
        taps.append(cur); cur = []
    cur.append(e)
if cur: taps.append(cur)
def first_after(frames, t):
    for f in frames:
        if int(f['ts']) >= t: return int(f['ts']) + int(f['dur'])
ms = lambda ns: ns / 1e6
rows = []
print('tap\tevents\tdown_parent\thighlight_ms\tdown_to_text_ms\tup_to_text_ms\tup_to_commit_ms\tcommit_to_text_ms')
for i, tp in enumerate(taps):
    d, u = tp[0], tp[-1]
    hl = first_after(imef, d['ts'])
    c = next((c for c in commits if int(c['ts']) > u['ts']), None)
    nxt = taps[i + 1][0]['ts'] if i + 1 < len(taps) else 1 << 62
    if c and int(c['ts']) > nxt: c = None
    tx = first_after(tgtf, int(c['ts']) + int(c['dur'])) if c else None
    r = (ms(hl - d['et']), ms(tx - d['et']) if tx else None, ms(tx - u['et']) if tx else None,
         ms(int(c['ts']) - u['et']) if c else None, ms(tx - int(c['ts'])) if tx else None)
    pp = first_after(popf, d['ts'])
    fr = next((f for f in frames if int(f['ts']) >= d['ts']), None)
    r = r + (ms(pp - d['et']) if pp and pp - d['et'] < 300e6 else None, ms(d['dur']), ms(u['dur']), ms(blocked(u['ts'], u['ts'] + u['dur'])),
             ms(int(fr['dur'])) if fr else None)
    vb = next((int(v['ts']) for v in vib if int(v['ts']) >= d['ts'] and int(v['ts']) < u['ts'] + 50e6), None)
    r = r + (ms(vb - d['et']) if vb else None,)
    rows.append(r)
    print(i, len(tp), d['parent'], *[f'{x:.1f}' if x is not None else '-' for x in r], sep='\t')
names = ['highlight (down -> key lit)', 'down -> letter shown', 'up -> letter shown', 'up -> commitText in app', 'commitText -> letter shown', 'down -> preview popup shown', 'down handler (deliverInputEvent)', 'up handler (deliverInputEvent)', 'up handler: main thread not running', 'first IME frame after down (doFrame)', 'down -> vibration starts (HAL perform)']
for j, n in enumerate(names):
    v = sorted(x[j] for x in rows if x[j] is not None)
    if v: print(f'# {n}: n={len(v)} median={statistics.median(v):.1f} p90={v[int(0.9 * (len(v) - 1))]:.1f} min={v[0]:.1f} max={v[-1]:.1f}')
