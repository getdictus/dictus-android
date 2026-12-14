# cap.py <variant> <setup|app|kbd> [portrait_rot landscape_rot]
# Env: SER (adb serial), PROOFS (profile folder). Captures go to $PROOFS/<variant>/<name>.png.
# #365 before/after: develop vs a PR head, same screens, dark theme, status bar frozen (demo mode).
import sys, time
sys.path.insert(0, __file__.rsplit("/", 1)[0])
import drive as d
import keys as K

variant, what = sys.argv[1], sys.argv[2]
PORT, LAND = (int(sys.argv[3]), int(sys.argv[4])) if len(sys.argv) > 4 else (0, 1)
ORIENT = ((PORT, "portrait"), (LAND, "paysage"))


def shot(name, note=""):
    return d.shot(variant, name, note)


def demo(cmd, *extra):
    d.sh(f"am broadcast -a com.android.systemui.demo -e command {cmd} {' '.join(extra)} >/dev/null")


def setup():
    d.sh("settings put global sysui_demo_allowed 1")
    time.sleep(2)
    demo("enter")
    time.sleep(1)
    demo("enter")
    demo("clock", "-e hhmm 1000")
    demo("battery", "-e level 100 -e plugged false")
    demo("network", "-e wifi show -e level 4 -e mobile hide")
    demo("notifications", "-e visible false")
    d.sh("cmd uimode night yes")
    d.sh("settings put system font_scale 1.0")
    d.pref("theme", "dark")
    d.sh("cmd locale set-app-locales dev.pivisolutions.dictus --locales fr")


def smallest_dp():
    w, h = d.cur()
    return min(w, h) * 160 // d.density()


def scroll_to(label, tries=10):
    for _ in range(tries):
        if d.find(label, exact=True):
            return True
        d.swipe_up(0.5)
    return bool(d.find(label, exact=True))


def app():
    # Onboarding, first step, then the app; each orientation from a cold start.
    d.pref("has_completed_onboarding", "false", True)
    d.pref("onboarding_step", "welcome")
    for rot, o in ORIENT:
        # Upright before the force-stop: stopped while turned, the next launch comes back turned.
        d.rotate(PORT)
        d.sh("am force-stop dev.pivisolutions.dictus")
        # Launched upright, then turned: on API 35 an app started after the turn stays upright.
        d.rotate(PORT, False)
        d.launch()
        time.sleep(2)
        if o == "paysage":
            d.rotate(rot, True)
            time.sleep(2)
        shot(f"app-01-onboarding-{o}")
    d.rotate(PORT)
    d.sh("am force-stop dev.pivisolutions.dictus")
    d.pref("onboarding_step", "completion")
    d.pref("has_completed_onboarding", "true", True)
    for rot, o in ORIENT:
        # Upright before the force-stop: stopped while turned, the next launch comes back turned.
        d.rotate(PORT)
        d.sh("am force-stop dev.pivisolutions.dictus")
        # Launched upright, then turned: on API 35 an app started after the turn stays upright.
        d.rotate(PORT, False)
        d.launch()
        time.sleep(2)
        if o == "paysage":
            d.rotate(rot, True)
            time.sleep(2)
        shot(f"app-02-accueil-{o}")
        d.tap("Réglages", exact=True)
        time.sleep(1)
        shot(f"app-03-reglages-{o}")
        # The reset confirmation: Back dismisses it, nothing is reset.
        if scroll_to("Réinitialiser les mots appris"):
            d.tap("Réinitialiser les mots appris", exact=True)
            time.sleep(1.5)
            shot(f"app-04-dialogue-{o}")
            d.sh("input keyevent 4")
            time.sleep(1)
        else:
            print("NOT FOUND: Réinitialiser les mots appris")
    d.rotate(PORT)


def keymap(png, bounded):
    f = d.ime_frame()
    if not f:
        print("no IME frame"); return None
    x0, x1 = f[0], f[2]
    if bounded:
        # The keys sit in the middle 600 dp of the IME window (#365).
        half = 300 * d.density() // 160
        mid = (x0 + x1) // 2
        x0, x1 = mid - half, mid + half
    bands = K.key_rows(png, f[1], d.density(), x0, x1)
    for cut in range(0, 3):
        cand = bands[-4 - cut:len(bands) - cut] if cut else bands[-4:]
        hs = [b - a for a, b in cand]
        if len(cand) == 4 and max(hs) <= 1.25 * min(hs):
            break
    else:
        print("keymap failed:", bands); return None
    r1, r2, r3, r4 = cand
    W = x1 - x0
    at = lambda u, band: (x0 + int(W * u / 10), (band[0] + band[1]) // 2)
    m = {}
    for i, ch in enumerate("azertyuiop"):
        m[ch] = at(i + 0.5, r1)
    for i, ch in enumerate("qsdfghjklm"):
        m[ch] = at(i + 0.5, r2)
    for i, ch in enumerate("wxcvbn"):
        m[ch] = at(2 + i, r3)
    m["del"] = at(9.25, r3)
    for u, ch in ((1.875, "emoji"), (5, "space")):
        m[ch] = at(u, r4)
    print("rows", cand, "dp heights", [round((b - a + 1) * 160 / d.density()) for a, b in cand], "x", x0, x1)
    return m


def focus_field():
    for t, c, b, r in d.nodes():
        if "EditText" in r:
            d.tap_xy((b[0] + b[2]) // 2, (b[1] + b[3]) // 2)
            time.sleep(2.5)
            return True
    print("no EditText")
    return False


def kbd():
    bounded = variant != "develop" and smallest_dp() >= 600
    for rot, o in ORIENT:
        # Messages is started upright and turned after: started turned, it stays upright (API 35).
        d.rotate(PORT)
        d.sh("am force-stop com.google.android.apps.messaging")
        d.sh("ime set dev.pivisolutions.dictus/.ime.DictusImeService")
        for attempt in range(3):
            d.sh("am start -a android.intent.action.SENDTO -d sms:5554 >/dev/null")
            time.sleep(7)
            # Messages' first-run screens: no account, no sign-in.
            for label in ("Utiliser Messages sans compte", "Plus tard", "Ignorer"):
                d.tap(label, exact=True, wait=3)
            if focus_field():
                break
        if o == "paysage":
            d.rotate(rot)
            time.sleep(2)
            focus_field()
        time.sleep(1)
        png = shot(f"kbd-01-lettres-{o}", f"bars={d.bars()}")
        m = keymap(png, bounded)
        if not m:
            continue
        for ch in "bonj":
            d.key(*m[ch])
            time.sleep(0.5)
        time.sleep(1.5)
        shot(f"kbd-02-bonj-{o}")
        # Leave no draft behind: the next variant starts from the same empty field.
        for _ in range(6):
            d.key(*m["del"])
            time.sleep(0.3)
        if o == "portrait":
            d.key(*m["emoji"])
            time.sleep(1.5)
            shot(f"kbd-03-emoji-{o}")
            d.sh("input keyevent 4")
            time.sleep(1)
        d.sh("input keyevent 4")
        time.sleep(1)
    d.rotate(PORT)
    d.sh("am force-stop com.google.android.apps.messaging")


{"setup": setup, "app": app, "kbd": kbd}[what]()
