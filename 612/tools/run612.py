#!/usr/bin/env python3
"""#612, the gestures left: shift, space held and slid, two thumbs (French landscape, English portrait), a second finger
while « e » is held. run612.py rest <serial> <deadline min>. The expected texts are EXPECTED below, written before the
run. The PR first; each section with a deviation is then replayed on develop, in the same session."""
import unicodedata, signal, subprocess, sys, time, random, json, os, shutil
sys.path.insert(0, 'REPO/tools/keyboard-bench')
import dictus_prefs as dp
S, MAXMIN = sys.argv[2], float(sys.argv[3]); ORI = 'portrait'; MODE = sys.argv[1]
V = 'pr'; cut = []
assert S.startswith('emulator-')
ROOT = 'WORK'; T = f'{ROOT}/tools'; R = f'{ROOT}/results/{V}'; os.makedirs(R, exist_ok=True)
APK = {v: f'{ROOT}/apk/{v}.apk' for v in ('develop', 'trace', 'pr')}
BENCH = 'LOCAL'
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
def line(i, evs, wait=110, flags='c'):
    i = i.replace('|', '¦')   # `|` separates the injector's fields
    return f"{i}|{wait}|{flags}|" + ';'.join('%d,%d,%s,%d,%d,%d' % e for e in sorted(evs, key=lambda e: (e[0], e[1])))
def play(lines, t=300):
    out = adb('shell', '/data/local/tmp/inject ' + DEV, data=('\n'.join(lines) + '\n').encode(), t=t)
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

plain = lambda s: ''.join(c for c in unicodedata.normalize('NFD', s.lower()) if 'a' <= c <= 'z' or c == ' ')
CORPUS = {l: [plain(s.strip()) for s in open(f'REPO/tools/keyboard-bench/corpus/{l}.txt', encoding='utf-8') if s.strip()] for l in ('fr', 'en')}
EXTRA = ['elle appelle ce soir', 'la journee est belle']; SPACES = 'le  chat  dort  ici'
EXPECTED = {'shift twice': 'aBCDEfg', 'shift once': 'aBcd', 'slide': 'bon xjour', 'e held, 300 ms': 'aell', 'e held, 900 ms': 'aell', 'e held, accents open first': 'aell'}
# The first letter of an empty field may be a capital (automatic capitals); in « slide », any letter of the first word.
def as_meant(name, got): return got.lower() == EXPECTED[name] if name == 'slide' else got[:1].lower() + got[1:] == EXPECTED[name]
def sections(lang, k):
    cx = lambda n: (k[n][0] + k[n][2]) // 2
    cy = lambda n: (k[n][1] + k[n][3]) // 2
    key = lambda c: (cx('space' if c == ' ' else c), cy('space' if c == ' ' else c))
    sec = {'control': [line(f'control/{c}/{i}', tap(cx(c), cy(c))) for i in range(3) for c in 'rfvtgb']}
    # One finger: 45 ms down, 35 ms up. Two thumbs in turn: each lands 30 ms before the other lifts and moves 8 px while down.
    def taps(s):
        out = []
        for i, c in enumerate(s): out += tap(*key(c), t=80 * i)
        return out
    def roll(s, step=65, over=30, move=True):
        out = []
        for i, c in enumerate(s):
            x, y = key(c); t = step * i; out.append(ev(t, i % 2, 'D', x, y))
            if move: out.append(ev(t + step // 2 + 8, i % 2, 'M', x + 8, y + 5))
            out.append(ev(t + step + over, i % 2, 'U', x + (8 if move else 0), y + (5 if move else 0)))
        return out
    sec['corpus'] = [line(f'{way}/{lang}/{i}/{s}', (taps if way == 'taps' else roll)(s), wait=250) for i, s in enumerate(CORPUS[lang]) for way in ('taps', 'roll')]
    if lang == 'en': return sec
    N = 20; a = tap(*key('a')); W8 = 800   # the keyboard has settled on lower case when the gesture starts
    keys = lambda names, t: [e for i, n in enumerate(names) for e in tap(*key(n), t=t + 80 * i)]
    sec['shift'] = [line(f'shift/{n}/{i}', a + keys(g, W8), wait=700) for i in range(N) for n, g in (('shift twice', ['shift', 'shift', 'b', 'c', 'd', 'e', 'shift', 'f', 'g']), ('shift once', ['shift', 'b', 'c', 'd']))]
    X, Y = key(' '); t = 80 * 7 + 500
    slide = [ev(t, 0, 'D', X, Y)] + [ev(t + 700 + 20 * j, 0, 'M', X - 20 * j, Y) for j in range(1, 6)] + [ev(t + 840, 0, 'U', X - 100, Y)]
    sec['slide'] = [line(f'slide/slide/{i}', taps('bonjour') + slide + tap(X, Y, t=t + 920) + tap(*key('x'), t=t + 1000), wait=700) for i in range(N)]
    # « e » in slot 0, « l » twice in slot 1: 45 ms down, 35 ms up.
    def held(first, up): return a + [ev(W8, 0, 'D', *key('e'))] + tap(*key('l'), t=W8 + first, s=1) + tap(*key('l'), t=W8 + first + 80, s=1) + [ev(W8 + up, 0, 'U', *key('e'))]
    HELD = (('e held, 300 ms', held(100, 300)), ('e held, 900 ms', held(100, 900)), ('e held, accents open first', held(700, 950)))
    sec['held e'] = [line(f'held e/{n}/{i}', g, wait=700) for i in range(N) for n, g in HELD]
    # Pictures: accents open or not. ms after the « e » finger-down.
    sec['pictures'] = [line(f'pictures/{HELD[h][0]}, {at} ms/{i}', HELD[h][1], wait=1200, flags=f'cp/data/local/tmp/held{h}-{at}-{i}.png@{W8 + at}') for i in range(2) for h, at in ((1, 600), (2, 620), (2, 860))]
    # 1 s after the last key before the field is read: a late letter is not a lost one.
    N = 20; D = [CORPUS['fr'][8], CORPUS['fr'][19], *EXTRA]
    sec['doubles'] = [line(f'doubles/{d}/{i}', taps(d), wait=1000) for i in range(N) for d in D]
    sec['short'] = [line(f'short/{d}/{i}', taps(d), wait=1000) for i in range(N) for d in D[:2]]
    # Each after itself: the field never leaves its first line, where the sentences above wrap to a second one.
    sec['one line'] = [line(f'one line/elle appelle ce soir/{i}', taps('elle appelle ce soir'), wait=1000) for i in range(N + 1)]
    # Where the field wraps: a picture of it before and after the letter.
    sec['wrap'] = [line(f'wrap/{d[:n]}/0', taps(d[:n]), wait=900, flags=f'cp/data/local/tmp/wrap{w}{n}.png@{80 * n + 300}') for w, d, m in ((8, D[0], 46), (19, D[1], 49)) for n in (m - 1, m, m + 1)]
    sec['spaces'] = [line(f'spaces/{SPACES}/{i}', taps(SPACES), wait=1000) for i in range(N)]
    sec['roll'] = [line(f'roll/{w}/{i}', roll(w, move=False), wait=200) for i in range(4) for w in ('ert', 'er', 'une tres belle terre')]
    bx = lambda a, b: (k[a][2] + k[b][0]) // 2
    by = lambda a, b: (k[a][3] + k[b][1]) // 2
    a = []; span = range(-20, 21, 2)
    for l, r in ('rt', 'fg', 'cv'): a += [line(f'sweep/{l} and {r}/{d:+d}', tap(bx(l, r) + d, cy(l))) for d in span]
    for u, d_, x in (('r', 'f', cx('r')), ('f', 'x', cx('f') - 8)): a += [line(f'sweep/{u} over {d_}/{d:+d}', tap(x, by(u, d_) + d)) for d in span]
    sec['sweep'] = a
    # Held letter: 700 ms down, a move of 5 steps, lift.
    pitch = k['d'][1] - k['e'][1]; unit = k['r'][0] - k['e'][0]; X, Y = key('e')
    def hold(dx, dy): return [ev(0, 0, 'D', X, Y)] + [ev(700 + 20 * j, 0, 'M', X + dx * j // 5, Y + dy * j // 5) for j in range(1, 6)] + [ev(840, 0, 'U', X + dx, Y + dy)]
    held = {'in place': (0, 0), 'lower on the key': (4, round(.3 * pitch)), 'two rows lower': (0, 2 * pitch)}
    held.update({f'up on the strip, {n:+d} key': (n * unit, -pitch) for n in (-2, -1, 0, 1, 2, 3)})
    sec['held'] = [line(f'held/{n}/{i}', hold(*m), wait=250) for i in range(2) for n, m in held.items()]
    border = ((max(k["'"][0], k['return'][0]) + k["'"][2]) // 2, k['return'][1] + 2)
    then = lambda w, p: taps(w) + tap(*p, t=80 * len(w) + 400)
    ap = [line(f'apostrophe/{w} then the border/{i}', then(w, border), wait=250) for i in range(3) for w in ('c', 'l', 'qu', 'jusqu', 'bonjour', 'x')]
    ap += [line(f'apostrophe/{w} then the middle of Return/{i}', then(w, key('return')), wait=250) for i in range(3) for w in ('c', 'bonjour')]
    sec['apostrophe'] = ap
    at = [key(c) for c in 'merci']; T_ = (0, 15, 32, 47, 63)
    fast = [ev(0, 0, 'D', *at[0])] + [ev(t, 0, 'M', *p) for t, p in zip(T_[1:], at[1:])] + [ev(80, 0, 'M', at[4][0] + 1, at[4][1]), ev(88, 0, 'U', at[4][0] + 1, at[4][1])]
    path = [(round(p[0] + (q[0] - p[0]) * j / 15), round(p[1] + (q[1] - p[1]) * j / 15)) for p, q in zip(at, at[1:]) for j in range(1, 16)]
    slow = [ev(0, 0, 'D', *at[0])] + [ev(round((j + 1) * 1000 / 120), 0, 'M', *p) for j, p in enumerate(path)] + [ev(520, 0, 'U', *at[4])]
    sec['merci'] = [line(f'merci/{n}/{i}', g, wait=500) for i in range(8) for n, g in (('fast', fast), ('120 Hz', slow))]
    return sec

def orient(o):
    global ORI, W, H
    ORI = o; W, H = (1080, 2280) if o == 'portrait' else (2280, 1080)
    sh('settings put system user_rotation ' + ('0' if o == 'portrait' else '1')); time.sleep(3)
def show():
    sh(f'am force-stop {HB}; am start -S -W -n {HOST}/.Host'); time.sleep(2); play(['!|1500|K'])
    for x, y in ((200, 210), (W - 300, 290)):
        got = play([line('cal', tap(x, y), flags=''), '!|0|T'])[1][2].split()[0].split(',')
        assert abs(float(got[0]) - x) < 1 and abs(float(got[1]) - y) < 1, f'touch at {got}, meant {x},{y}'
    play(['!|600|K'])
cache = {}
def settings(lang, swipe, fixes, hit=None):
    return dict(keyboard_language=lang, keyboard_layouts_by_language=None, autocorrect_enabled='false', suggestions_enabled='false', keyboard_bilingual_autocorrect='false', debug_spatial_autocorrect=None,
                debug_swipe_typing=swipe, debug_ios_typing_fixes=fixes, debug_accent_strip_hit_test=hit, debug_swipe_setting_visible='false', debug_number_row_visible='false', debug_keyboard_panel='false')
def swipes(): return int(sh("logcat -d -v brief | grep -c 'Swipe ended'", ok=False) or 0)
def run(name, lang, names):
    """Plays the sections on the keyboard as it is set; one file per configuration."""
    if (time.time() - T0) / 60 > MAXMIN: cut.append(name); log('OUT OF TIME, skipped', name, names); return
    select_ime()
    if (lang, ORI) not in cache:
        cache[lang, ORI] = drawn(lang, geometry(lang)); json.dump(cache[lang, ORI], open(f'{R}/keys-{lang}-{ORI}.json', 'w'))
    show(); sec = sections(lang, cache[lang, ORI]); bad = []
    for _ in range(2):   # the first taps after the keyboard opens come late: warm-up
        res = play(sec['control']); bad = [r for r in res if r[2].lower() != r[0].split('/')[1]]
    if len(bad) > 2: raise RuntimeError(f'control taps fail: {bad[:5]}')
    with open(f'{R}/{name}, {ORI}.tsv', 'a') as out:
        for s in names:
            if (time.time() - T0) / 60 > MAXMIN: cut.append(name); log('OUT OF TIME, skipped', name, s); continue
            t, n = time.time(), swipes(); res = play(sec[s], t=500); time.sleep(.5); n = swipes() - n
            for r in res: out.write('\t'.join([s, *r]) + '\n')
            out.write(f'swipes\t{s} {lang}\t0\t{n}\n'); out.flush()
            log(name, ORI, lang, s, len(res), 'gestures', f'{time.time() - t:.0f}s', 'swipes ended', n, 'worst lateness', max(int(r[1]) for r in res) // 1000, 'ms')

for _ in range(15):
    adb('root', ok=False); time.sleep(2)
    if sh('id -u', ok=False) == '0': break
else: raise RuntimeError('no root')
DEV = None
for l in sh('getevent -lp').splitlines():
    if l.startswith('add device'): cur = l.split()[-1]
    if 'virtio_input_multi_touch_1"' in l: DEV = cur
log('measuring', V, 'touchscreen', DEV); assert DEV
for v in ('pr', 'develop'):
    os.makedirs(f'{ROOT}/results/rest-{v}', exist_ok=True)
    assert not os.listdir(f'{ROOT}/results/rest-{v}'), 'results there already: move them first'
keep = {n: sh(f'settings get {n}') for n in ('secure default_input_method', 'secure show_ime_with_hard_keyboard', 'system accelerometer_rotation', 'system user_rotation', 'secure enabled_input_methods')}
size0, dens0 = sh('wm size'), sh('wm density'); prefs0 = dp.read_prefs(S); had = {p: base_path(p) for p in (PKG, HB, HB + '.test')}
assert had[PKG], 'no Dictus in the AVD'
# The settings file may be missing or empty (a fresh install): noted here, put back the same way.
there0 = sh(f'run-as {PKG} sh -c "[ -e {dp.PATH} ] && echo yes || echo no"'); assert there0 in ('yes', 'no'), there0
log('settings file there:', there0, len(prefs0), 'bytes', sh(f'run-as {PKG} ls -laR files', ok=False)[:1500])
B = f'{ROOT}/avd-before/{MODE}-{int(T0)}'; open(B + '.prefs_pb', 'wb').write(prefs0); json.dump([keep, size0, dens0, had], open(B + '.json', 'w'), indent=1)
orig = B + '.apk'; osha = sh(f'sha256sum {had[PKG]}').split()[0]
adb('pull', had[PKG], orig, t=120); assert sha(orig) == osha
# Everything the app holds but its models, in case an upgrade rewrites more than the settings.
data0 = subprocess.run(['adb', '-s', S, 'exec-out', f'tar cf - --exclude=models --exclude=cache --exclude=code_cache -C /data/data/{PKG} . 2>/dev/null'], capture_output=True, timeout=200).stdout
open(B + '.tar', 'wb').write(data0); log('AVD before', keep, size0, dens0, had, osha[:12], 'prefs', len(prefs0), 'data', len(data0))
try:
    adb('push', f'{T}/inject', '/data/local/tmp/inject'); sh('chmod 755 /data/local/tmp/inject; logcat -G 8M')
    adb('install', '-r', '-t', f'{T}/host/host.apk')
    for a in ('debug/keyboard-bench-harness-debug.apk', 'androidTest/debug/keyboard-bench-harness-debug-androidTest.apk'): adb('install', '-r', '-t', f'{BENCH}/{a}')
    sh('wm size 1080x2280; wm density 440; settings put secure show_ime_with_hard_keyboard 1; settings put system accelerometer_rotation 0; settings put system user_rotation 0'); time.sleep(3)
    STEPS = [('fr', 'portrait', s) for s in ('shift', 'slide', 'held e', 'pictures')] + [('fr', 'landscape', 'corpus'), ('en', 'portrait', 'corpus')]
    def measure(v, steps):
        """Returns the steps with a text other than the one meant."""
        global V, R
        V = v; R = f'{ROOT}/results/rest-{v}'; install(APK[v]); log('installed', v, sha(APK[v])); wrong = []; before = None
        for lang, o, name in steps:
            if (lang, o) != before:
                orient(o); write_prefs(prefs_with(prefs0, **settings(lang, 'false', None))); before = (lang, o)
            run(f'{name} {lang}', lang, [name]); bad = []
            for l in open(f'{R}/{name} {lang}, {o}.tsv', encoding='utf-8'):
                sec, gid, late, ans = l.rstrip('\n').split('\t')
                if sec == 'swipes': continue
                got = '' if ans == '-' else ans.split('\u241f')[-1]; n = gid.split('/')
                ok = got.lower() == n[3] if sec == 'corpus' else as_meant(n[1].split(' ms')[0] + ' ms' if 'ms,' in n[1] else n[1].rsplit(',', 1)[0] if sec == 'pictures' else n[1], got)
                if not ok: bad.append((gid, got))
            log('RESULT', v, lang, o, name, 'KO' if bad else 'OK', len(bad), 'wrong', bad[:6])
            if bad: wrong.append((lang, o, name))
        for f in sh('ls /data/local/tmp/held*.png', ok=False).split():
            if f.startswith('/data/local/tmp/held'): adb('pull', f, f'{R}/'); sh(f'rm -f {f}')
        return wrong
    wrong = measure('pr', STEPS)
    if wrong: log('replayed on develop:', wrong); measure('develop', wrong)
    crash = sh('logcat -b crash -d | grep -i pivisolutions.dictus', ok=False); log('crashes', crash or 'none')
    log('ALL DONE', MODE, 'cut short:', cut)
finally:
    log('restoring')
    def quiet(f):
        try: f()
        except BaseException as e: log('RESTORE FAILED', repr(e)[:300])
    quiet(lambda: sh('wm size reset; wm density reset; rm -f /data/local/tmp/inject; logcat -G 256K'))
    quiet(lambda: adb('uninstall', HOST))
    for p in (HB, HB + '.test'):
        if not had[p]: quiet(lambda: adb('uninstall', p))
    quiet(lambda: adb('install', '-r', '-d', orig, t=240)); quiet(lambda: write_prefs(prefs0))
    if there0 == 'no': quiet(lambda: sh(f'run-as {PKG} rm -f {dp.PATH}'))
    for n, v in keep.items(): quiet(lambda: sh(f'settings delete {n}' if v == 'null' else f"settings put {n} '{v}'"))
    quiet(lambda: sh(f"ime set {keep['secure default_input_method']}"))
    after = {n: sh(f'settings get {n}', ok=False) for n in keep}
    log('restored: settings', after == keep, 'size', sh('wm size', ok=False) == size0, 'density', sh('wm density', ok=False) == dens0, 'prefs', dp.read_prefs(S) == prefs0, 'apk', sh(f'sha256sum {base_path(PKG)}', ok=False).split()[0] == osha)
    sh('sync', ok=False)
