#!/usr/bin/env python3
"""« bonj » by two ways of tapping and two thumbs (#614), on several APKs in one session.
run614.py <serial> <deadline min> <name=apk>...  Kernel touches (inject.c), portrait, swipe typing, autocorrect and suggestions off.
Test app, 800 ms after a clear; keyboard just opened; Messages, read on its screen; then caps lock and a field all in capitals."""
import re, signal, subprocess, sys, time, random, json, os
sys.path.insert(0, '<worktree>/tools/keyboard-bench')
import dictus_prefs as dp
MODE, S, MAXMIN = 'bonj', sys.argv[1], float(sys.argv[2]); APKS = [a.split('=', 1) for a in sys.argv[3:]]; ORI = 'portrait'; V = 'first'; cut = []
assert S.startswith('emulator-')
ROOT = '<proofs>/614'; WORK = '<work>'; R0 = f"{ROOT}/results/{time.strftime('%m%d-%H%M')}"; R = R0; os.makedirs(R0)
BENCH = '<worktree>/tools/keyboard-bench/harness/build/outputs/apk'
PKG, IME = 'dev.pivisolutions.dictus', 'dev.pivisolutions.dictus/.ime.DictusImeService'
HOST, HB = 'dev.pivisolutions.dictus.touchhost', 'dev.pivisolutions.dictus.keyboardbench'
T0 = time.time()
signal.signal(signal.SIGTERM, lambda *a: sys.exit('stopped by a signal'))
def log(*a): print(f'[{time.time()-T0:5.0f}s]', *a, flush=True)
def adb(*a, t=60, data=None, ok=True):
    r = subprocess.run(['adb', '-s', S, *a], capture_output=True, timeout=t, **({'input': data} if data is not None else {'stdin': subprocess.DEVNULL}))
    if ok and r.returncode: raise RuntimeError(f'{a[:4]}: {(r.stderr or r.stdout).decode(errors="replace")[:300]}')
    return r.stdout.decode(errors='replace').replace('\r', '')
def sh(c, **k): return adb('shell', c, **k).strip()
sha = lambda p: subprocess.run(['sha256sum', p], capture_output=True, text=True).stdout.split()[0]

def base_path(pkg):
    o = sh(f'pm path {pkg}', ok=False); return next((l[8:] for l in o.splitlines() if l.startswith('package:')), None)
def install(path):
    adb('install', '-r', '-d', path, t=240)
    got = sh(f'sha256sum {base_path(PKG)}').split()[0]; assert got == sha(path), 'wrong APK installed'
def write_prefs(raw):
    sh(f'am force-stop {PKG}')
    sh(f'run-as {PKG} mkdir -p files/datastore')
    adb('exec-in', 'run-as', PKG, 'sh', '-c', f'cat > {dp.PATH}', data=raw)
    # exec-in comes back before the file is complete: wait for it.
    for _ in range(20):
        time.sleep(.3)
        if dp.read_prefs(S) == raw: return
    raise AssertionError(f'prefs not written: {len(dp.read_prefs(S))} bytes of {len(raw)}')
def prefs_with(raw, **kv):
    kept = b''.join(r for n, _, r in dp.entries(raw) if n not in kv)
    return kept + b''.join(dp.preference_entry(n, dp.string_value(v) if n == 'keyboard_language' else dp.bool_value(v)) for n, v in kv.items() if v is not None)
def select_ime():
    for _ in range(6):
        # Through another keyboard: selecting the one already selected does not start it again.
        sh(f'ime set com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME; sleep 1; ime enable {IME}; ime set {IME}; sleep 2', ok=False)
        if sh('settings get secure default_input_method') == IME and sh(f'pidof {PKG}', ok=False): return
    raise RuntimeError('the keyboard does not start: ' + sh('logcat -b crash -d -t 12', ok=False))

# --- gestures -------------------------------------------------------------------------------
W, H = (1080, 2280) if ORI == 'portrait' else (2280, 1080)
def raw(x, y):
    nx, ny = (x, y) if ORI == 'portrait' else (1079 - y, x)
    return int((nx + .5) * 32768 / 1080), int((ny + .5) * 32768 / 2280)
def ev(t, s, a, x, y, mj=8):
    rx, ry = raw(x, y); return (t, s, a, rx, ry, mj)
def tap(x, y, t=0, s=0, hold=45, mj=8): return [ev(t, s, 'D', x, y, mj), ev(t + hold, s, 'U', x, y, mj)]
def line(i, evs, wait=600, flags='-'):
    i = i.replace('|', '¦')   # `|` separates the injector's fields
    return f"{i}|{wait}|{flags}|" + ';'.join('%d,%d,%s,%d,%d,%d' % e for e in sorted(evs, key=lambda e: (e[0], e[1])))
def play(lines, t=900, host=True):
    out = adb('shell', '/data/local/tmp/inject ' + DEV + ('' if host else ' nohost'), data=('\n'.join(lines) + '\n').encode(), t=t)
    return [l.split('\t') for l in out.splitlines() if l]
def geometry(lang):
    """Drawn keys, from the bench's `keys` mode: left, top, right, bottom in screen px."""
    for _ in range(4):
        o = sh(f'am instrument -w -e lang {lang} -e layout {lang} -e out ko443 -e mode keys {HB}.test/androidx.test.runner.AndroidJUnitRunner', t=90)
        if 'OK (1 test)' in o: break
        log('keys read badly, again'); time.sleep(5)
    assert 'OK (1 test)' in o, o[-600:]
    k = {}
    for l in sh(f'cat /sdcard/Android/data/{HB}/files/ko443/keys.tsv').splitlines():
        p = l.split('\t')
        if len(p) == 8 and p[2].lstrip('-').isdigit():
            b = tuple(int(v) for v in p[2:6]); name = p[1]
            if name not in k or b[1] > k[name][1]: k[name] = b
    return k

LAST = [('shift', 1.5)], [('delete', 1.5)]; BOTTOM = [('123', 1.25), ('emoji', 1.25), ('space', 5.5), ('return', 2)]
ROWS = {'fr': [[(c, 1) for c in 'azertyuiop'], [(c, 1) for c in 'qsdfghjklm'], LAST[0] + [(c, 1) for c in "wxcvbn'"] + LAST[1], BOTTOM],
        'en': [[(c, 1) for c in 'qwertyuiop'], [('pad1', .5)] + [(c, 1) for c in 'asdfghjkl'] + [('pad2', .5)], LAST[0] + [(c, 1) for c in 'zxcvbnm'] + LAST[1], BOTTOM]}
def drawn(lang, labels):
    """The keys as drawn: widths from iOS's key plane (#557), rows from the labels; every label must be at its key's centre."""
    side, gap, height = {'portrait': (18, 17, 118), 'landscape': (11, 17, 75)}[ORI]
    k, worst = {}, 0
    for row, seen in zip(ROWS[lang], 'tgc '):
        lab = labels[seen] if seen != ' ' else max((b for b in labels.values() if b[1] > labels['c'][3]), key=lambda b: (b[0] < W / 2 < b[2], b[2] - b[0]))
        mid = (lab[1] + lab[3]) / 2
        # The bottom row sits one row pitch below c's: in English landscape the label search found a wrong one.
        if seen == ' ': mid = labels['c'][1] + labels['c'][3] - (labels['g'][1] + labels['g'][3]) / 2
        x = side - gap // 2; unit = (W - 2 * side + gap) / sum(u for _, u in row)
        for name, u in row:
            l, r = x + gap // 2, x + u * unit - (gap - gap // 2)
            k[name] = (round(l), round(mid - height / 2), round(r), round(mid + height / 2)); x += u * unit
            if name in labels and len(name) == 1 and name != "'": worst = max(worst, abs((labels[name][0] + labels[name][2]) / 2 - (l + r) / 2))
    log('drawn keys against labels', lang, ORI, 'worst', round(worst, 1), 'px'); assert worst < 4, k
    return k


def taps(s, t=0, step=80, hold=45):
    out = []
    for i, c in enumerate(s): out += tap(*key(c), t=t + step * i, hold=hold)
    return out
def roll(s, t=0, step=65, over=30):
    """Two thumbs in turn: each lands `over` ms before the other lifts."""
    out = []
    for i, c in enumerate(s): out += tap(*key(c), t=t + step * i, s=i % 2, hold=step + over)
    return out
def key(c): b = K[{' ': 'space', '<': 'delete'}.get(c, c)]; return (b[0] + b[2]) // 2, (b[1] + b[3]) // 2
def save(name, res, head='id\tlate_us\tchange_ms\ttap_lift_ms\tfirst_down_ms\tfield\n'):
    p = f'{R}/{name}.tsv'; new = not os.path.exists(p)
    with open(p, 'a', encoding='utf-8') as f:
        if new: f.write(head)
        for r in res: f.write('\t'.join(r) + '\n')
def late_enough(name):
    if (time.time() - T0) / 60 > MAXMIN: cut.append(name); log('OUT OF TIME, skipped', name); return True
def last(field):
    """What the field holds in the end."""
    t = [x.split('=', 1)[1] for x in field.split('\u241f') if '=' in x]; return t[-1] if t else ''
def fault(got, want='bonj'):
    g = got.lower()
    if g == want: return None
    if sorted(g) == sorted(want): return 'inverted'
    return ('lost ' if len(g) < len(want) else 'doubled ' if len(g) > len(want) else 'other ') + repr(got)
def brief(name, res):
    c, bad = {}, {}
    for r in res:
        if r[0][0] == '!': continue
        k, got = '/'.join(r[0].split('/')[:-1]), last(r[5]); c.setdefault(k, {}); c[k][got] = c[k].get(got, 0) + 1
        if fault(got): bad.setdefault(k, []).append(fault(got))
    for k, v in sorted(c.items()): log('RESULT', R.split('/')[-1], k, dict(sorted(v.items(), key=lambda x: -x[1])), '| lost, doubled, inverted:', bad.get(k, 'none'))
def section(name, lines, t=900):
    if late_enough(name): return
    t1 = time.time(); res = play(lines, t=t); save(name, res); log(name, len(res), 'lines', f'{time.time() - t1:.0f}s'); brief(name, res)
def show():
    sh(f'am force-stop {HB}; am start -S -W -n {HOST}/.Host'); time.sleep(2); play(['!|1500|K'])
    for x, y in ((200, 210), (W - 300, 290)):
        got = play([line('cal', tap(x, y)), '!|0|T'])[1][-1].split()[0].split(',')
        assert abs(float(got[0]) - x) < 1 and abs(float(got[1]) - y) < 1, f'touch at {got}, meant {x},{y}'
    play(['!|600|K'])
def warm():
    """The first taps after the keyboard opens come late."""
    for _ in range(2): res = play([line(f'control/{c}/{i}', tap(*key(c)), wait=110, flags='c300') for i in range(3) for c in 'rfvtgb'])
    bad = [r for r in res if r[5].split('=')[-1].lower() != r[0].split('/')[1]]; assert len(bad) < 3, bad[:4]

WAYS = (('taps 80 ms', dict(step=80, hold=45)), ('taps 50 ms', dict(step=50, hold=30)), ('overlap', None))
way = lambda a, t=0: taps('bonj', t=t, **a) if a else roll('bonj', t=t)
def bonj():
    todo = [(w, a, i) for w, a in WAYS for i in range(20)]; random.Random(5).shuffle(todo)
    section('bonj', [line(f'bonj {w}/{i}', way(a), wait=600, flags='c800') for w, a, i in todo])
def opened():
    fx, fy = raw(540, 700)
    section('open', [l for i in range(30) for l in ('!|1500|X', line(f'just opened, taps 80 ms/{i}', taps('bonj'), wait=700, flags=f'o400:{fx},{fy}'))])
    if any(r.split('\t')[5].strip() == '-' for r in open(f'{R}/open.tsv') if r[0] == 'j'):
        log('SILENT OPENING', time.strftime('%F %T')); open(f'{R}/silent.logcat', 'w').write(sh('logcat -d -t 4000', ok=False))
    play(['!|1500|K'])
def capitals():
    s = key('shift'); two = [(n, a) for n, a in WAYS if n != 'taps 80 ms']
    section('caps lock', [line(f'caps lock, {n}/{i}', tap(*s) + tap(*s, t=150) + way(a, t=600) + tap(*s, t=1300), wait=600, flags='c500') for n, a in two for i in range(20)])
    play(['!|900|A']); section('all capitals field', [line(f'field all in capitals, {n}/{i}', way(a), wait=600, flags='c800') for n, a in two for i in range(20)]); play(['!|900|N'])
MSG = 'com.google.android.apps.messaging'; NUMBER = '5550164'
def nodes():
    sh('rm -f /sdcard/fl.xml; uiautomator dump /sdcard/fl.xml', ok=False); x = sh('cat /sdcard/fl.xml', ok=False); sh('rm -f /sdcard/fl.xml', ok=False)
    return [(m.get('text', ''), m.get('resource-id', ''), m.get('content-desc', ''), tuple(map(int, re.findall(r'\d+', m['bounds'])))) for m in (dict(re.findall(r'([\w-]+)="([^"]*)"', n)) for n in x.split('<node')[1:])]
def shot(n): sh('screencap -p /data/local/tmp/fl.png'); adb('pull', '/data/local/tmp/fl.png', f'{WORK}/{n}.png'); sh('rm -f /data/local/tmp/fl.png')
def open_messages():
    sh(f'am force-stop {MSG}; am start -W -a android.intent.action.SENDTO -d sms:{NUMBER}'); time.sleep(5)
    b = next((b for _, i, _, b in nodes() if i.endswith('compose_message_text')), None); log('compose field', b); assert b, 'no compose field'
    play([line('!field', tap((b[0] + b[2]) // 2, (b[1] + b[3]) // 2), wait=2000)], host=False); return b
def messages():
    """The field is read on the screen, then emptied with delete, 900 ms before the next try."""
    if late_enough('Messages'): return
    b = open_messages(); play([line('!ok', taps('ok'), wait=1200)], host=False)
    send = next((b for t, i, d, b in nodes() if b[2] > 850 and b[3] > 900 and b[2] - b[0] < 350 and ('send' in i.lower() or re.search('envoyer|send', d.lower()))), None); assert send, 'no send button'
    play([line('!send', tap((send[0] + send[2]) // 2, (send[1] + send[3]) // 2), wait=2500)], host=False)
    def text(): return next((t for t, i, *_ in nodes() if i.endswith('compose_message_text')), None)
    empty = text(); log('empty field reads', repr(empty)); got = []
    todo = [(w, a, i) for w, a in WAYS for i in range(20)]; random.Random(7).shuffle(todo)
    for w, a, i in todo:
        r = play([line(f'Messages, {w}/{i}', way(a), wait=500)], host=False)[0]; t = text(); got.append([*r[:5], '0=' + ('' if t == empty else t or '?')])
        play([line('!back', taps('<' * 6, step=110), wait=900)], host=False)
    save('messages', got); brief('messages', got); shot(f"{R.split('/')[-1]}-messages")
def one(name, apk):
    global K, R
    R = f'{R0}/{name}'; os.makedirs(R); install(apk); write_prefs(prefs_with(prefs0, **SETTINGS)); select_ime(); log('=====', name, sha(apk))
    K = drawn('fr', geometry('fr')); json.dump(K, open(f'{R}/keys.json', 'w')); show(); warm()
    bonj(); opened(); capitals(); messages()
SETTINGS = dict(keyboard_language='fr', keyboard_layouts_by_language=None, autocorrect_enabled='false', suggestions_enabled='false', keyboard_bilingual_autocorrect='false', debug_spatial_autocorrect=None,
                debug_swipe_typing='false', debug_ios_typing_fixes=None, debug_accent_strip_hit_test=None, debug_swipe_setting_visible='false', debug_number_row_visible='false', debug_keyboard_panel='false')
for _ in range(15):
    adb('root', ok=False); time.sleep(2)
    if sh('id -u', ok=False) == '0': break
else: raise RuntimeError('no root')
DEV = None
for l in sh('getevent -lp').splitlines():
    if l.startswith('add device'): cur = l.split()[-1]
    if 'virtio_input_multi_touch_1"' in l: DEV = cur
log('measuring', MODE, 'touchscreen', DEV); assert DEV
keep = {n: sh(f'settings get {n}') for n in ('secure default_input_method', 'secure show_ime_with_hard_keyboard', 'system accelerometer_rotation', 'system user_rotation', 'secure enabled_input_methods')}
size0, dens0 = sh('wm size'), sh('wm density'); prefs0 = dp.read_prefs(S); had = {p: base_path(p) for p in (PKG, HB, HB + '.test')}
assert had[PKG], 'no Dictus in the AVD'
# The settings file may be missing or empty (a fresh install): noted here, put back the same way.
there0 = sh(f'run-as {PKG} sh -c "[ -e {dp.PATH} ] && echo yes || echo no"'); assert there0 in ('yes', 'no'), there0
log('settings file there:', there0, len(prefs0), 'bytes', sh(f'run-as {PKG} ls -laR files', ok=False)[:1500])
os.makedirs(f'{WORK}/avd-before', exist_ok=True); B = f'{WORK}/avd-before/{MODE}-{int(T0)}'; open(B + '.prefs_pb', 'wb').write(prefs0); json.dump([keep, size0, dens0, had], open(B + '.json', 'w'), indent=1)
orig = B + '.apk'; osha = sh(f'sha256sum {had[PKG]}').split()[0]
adb('pull', had[PKG], orig, t=120); assert sha(orig) == osha
# Everything the app holds but its models, in case an upgrade rewrites more than the settings.
data0 = subprocess.run(['adb', '-s', S, 'exec-out', f'tar cf - --exclude=models --exclude=cache --exclude=code_cache -C /data/data/{PKG} . 2>/dev/null'], capture_output=True, timeout=200).stdout
open(B + '.tar', 'wb').write(data0); log('AVD before', keep, size0, dens0, had, osha[:12], 'prefs', len(prefs0), 'data', len(data0))
sh(f'am force-stop {MSG}'); msg0 = subprocess.run(['adb', '-s', S, 'exec-out', f'tar cf - -C /data/data/{MSG} . 2>/dev/null'], capture_output=True, timeout=300).stdout
open(B + '.messages.tar', 'wb').write(msg0); SMS = "content query --uri content://sms --projection _id:address"; sms0 = sh(SMS, ok=False).count('_id='); log('Messages data', len(msg0), 'bytes, sms', sms0); assert len(msg0) > 100000
assert NUMBER not in sh(SMS, ok=False), 'this number is already used'
try:
    adb('push', f'{WORK}/inject', '/data/local/tmp/inject'); sh('chmod 755 /data/local/tmp/inject; logcat -G 8M')
    adb('install', '-r', '-t', f'{WORK}/host/host.apk')
    for a in ('debug/keyboard-bench-harness-debug.apk', 'androidTest/debug/keyboard-bench-harness-debug-androidTest.apk'): adb('install', '-r', '-t', f'{BENCH}/{a}')
    sh('wm size 1080x2280; wm density 440; settings put secure show_ime_with_hard_keyboard 1; settings put system accelerometer_rotation 0; settings put system user_rotation 0'); time.sleep(3)
    for name, apk in APKS: one(name, apk)
    crash = sh('logcat -b crash -d | grep -i pivisolutions.dictus', ok=False); log('crashes', crash or 'none')
    log('ALL DONE', MODE, 'cut short:', cut)
finally:
    log('restoring')
    def quiet(f):
        try: f()
        except BaseException as e: log('RESTORE FAILED', repr(e)[:300])
    quiet(lambda: sh('wm size reset; wm density reset; rm -f /data/local/tmp/inject; logcat -G 256K'))
    quiet(lambda: adb('uninstall', HOST))
    def messages_back():
        sh(f"content delete --uri content://sms --where \"address like '%{NUMBER}'\"", ok=False)
        sh(f'am force-stop {MSG}; cd /data/data/{MSG} && rm -f databases/*-wal databases/*-shm databases/*-journal')
        adb('exec-in', f'tar xf - -C /data/data/{MSG}', data=msg0, t=300); time.sleep(3); sh(f'restorecon -RF /data/data/{MSG}')
        log('Messages back, sms', sh(SMS, ok=False).count('_id=') == sms0)
    quiet(messages_back)
    for p in (HB, HB + '.test'):
        if not had[p]: quiet(lambda: adb('uninstall', p))
    quiet(lambda: adb('install', '-r', '-d', orig, t=240)); quiet(lambda: write_prefs(prefs0))
    if there0 == 'no': quiet(lambda: sh(f'run-as {PKG} rm -f {dp.PATH}'))
    for n, v in keep.items(): quiet(lambda: sh(f'settings delete {n}' if v == 'null' else f"settings put {n} '{v}'"))
    quiet(lambda: sh(f"ime set {keep['secure default_input_method']}"))
    after = {n: sh(f'settings get {n}', ok=False) for n in keep}
    log('restored: settings', after == keep, 'size', sh('wm size', ok=False) == size0, 'density', sh('wm density', ok=False) == dens0, 'prefs', dp.read_prefs(S) == prefs0, 'apk', sh(f'sha256sum {base_path(PKG)}', ok=False).split()[0] == osha)
    sh('sync', ok=False)
