# pass.py <profile> <clair|sombre> <app|kbd|all>: one capture pass of the #339 v2 audit.
# Screenshots go to proofs/339-v2/<profile>/<theme>-<name>.png. No dictation is ever made.
import sys, time
sys.path.insert(0, __file__.rsplit("/", 1)[0])
import drive as d
import keys as K

prof, theme, what = sys.argv[1:4]
T = theme
PREF = {"clair": "light", "sombre": "dark"}[theme]


def shot(name):
    return d.shot(prof, f"{T}-{name}")


def setup():
    d.sh(f"cmd uimode night {'yes' if theme == 'sombre' else 'no'}")
    d.pref("theme", PREF)
    d.pref("debug_swipe_setting_visible", "true", True)
    d.pref("debug_bilingual_setting_visible", "true", True)
    d.sh("cmd locale set-app-locales dev.pivisolutions.dictus --locales fr")


def onboarding():
    d.pref("has_completed_onboarding", "false", True)
    for i, step in enumerate(["welcome", "language", "keyboardSetup", "firstDictation", "completion"], 1):
        d.pref("onboarding_step", step)
        d.rotate(0)
        d.launch()
        time.sleep(2 if step != "firstDictation" else 4)
        shot(f"app-0{i}-{step}")
        if step in ("welcome", "language", "firstDictation"):
            d.rotate(1)
            time.sleep(3)
            if step == "firstDictation":
                for t, c, bb, r in d.nodes():
                    if r.endswith("EditText"):
                        d.tap_xy((bb[0] + bb[2]) // 2, (bb[1] + bb[3]) // 2)
                        time.sleep(2)
                        break
            shot(f"app-0{i}b-{step}-paysage")
            d.rotate(0)
    d.pref("onboarding_step", "completion")
    d.pref("has_completed_onboarding", "true", True)


def app():
    d.rotate(0)
    d.launch()
    time.sleep(2)
    shot("app-08-accueil")
    d.rotate(1)
    shot("app-08b-accueil-paysage")
    d.swipe_up(0.8)
    shot("app-08c-accueil-paysage-defile")
    d.rotate(0)
    time.sleep(1)
    d.tap("Modèles", exact=True)
    shot("app-09-modeles")
    d.swipe_up(0.8)
    shot("app-09b-modeles-bas")
    d.tap("Réglages", exact=True)
    shot("app-10-reglages")
    for i in range(1, 7):
        d.swipe_up(0.7)
        shot(f"app-10{'bcdefg'[i - 1]}-reglages-defile{i}")
    d.rotate(1)
    shot("app-10z-reglages-paysage")
    d.rotate(0)


def ime_top():
    f = d.ime_frame()
    return f[1] if f else None


def focus_field():
    for t, c, b, r in d.nodes():
        if r.endswith("EditText"):
            d.tap_xy((b[0] + b[2]) // 2, (b[1] + b[3]) // 2)
            time.sleep(2.5)
            return True
    print("no EditText")
    return False


def keymap(png):
    f = d.ime_frame()
    if not f:
        print("no IME frame"); return None
    x0, x1 = f[0], f[2]
    bands = K.key_rows(png, f[1], d.density(), x0, x1)
    hs = [b - a for a, b in bands[-4:]]
    if len(bands) < 4 or max(hs) > 1.25 * min(hs):
        print("keymap failed:", bands); return None
    r1, r2, r3, r4 = bands[-4:]
    W = x1 - x0
    at = lambda u, band: (x0 + int(W * u / 10), (band[0] + band[1]) // 2)
    m = {}
    for i, ch in enumerate("azertyuiop"):
        m[ch] = at(i + 0.5, r1)
    for i, ch in enumerate("qsdfghjklm"):
        m[ch] = at(i + 0.5, r2)
    m["shift"] = at(0.75, r3)
    for i, ch in enumerate("wxcvbn'"):
        m[ch] = at(2 + i, r3)
    m["del"] = at(9.25, r3)
    for u, ch in ((0.625, "123"), (1.875, "emoji"), (5, "space"), (9, "return")):
        m[ch] = at(u, r4)
    print("rows", bands[-4:], "dp heights", [round((b - a + 1) * 160 / d.density()) for a, b in bands[-4:]])
    return m


def kbd_pass(suffix):
    png = shot(f"kbd-{suffix}-1-lettres")
    m = keymap(png)
    if not m:
        return
    for ch in "bonj":
        d.key(*m[ch])
        time.sleep(0.5)
    time.sleep(1.5)
    shot(f"kbd-{suffix}-2-bonj")
    x, y = m["e"]
    d.longpress(x, y, 1.2)
    shot(f"kbd-{suffix}-3-accents-e")
    d.release(x, y)
    time.sleep(0.5)
    d.key(*m["del"])
    for _ in range(5):
        d.key(*m["del"])
    time.sleep(0.5)
    d.key(*m["123"])
    time.sleep(1)
    shot(f"kbd-{suffix}-4-123")
    d.sh("input keyevent 4")
    time.sleep(1)
    focus_field()
    m2 = keymap(shot(f"kbd-{suffix}-4b-retour-lettres")) or m
    d.key(*m2["emoji"])
    time.sleep(1.5)
    shot(f"kbd-{suffix}-5-emoji")
    d.sh("input keyevent 4")
    time.sleep(1)


def kbd():
    d.sh("ime set dev.pivisolutions.dictus/.ime.DictusImeService")
    d.rotate(0)
    d.sh("am start -a android.intent.action.SENDTO -d sms:5554 >/dev/null")
    time.sleep(6)
    focus_field()
    d.sh("input keyevent 123; for i in $(seq 30); do input keyevent 67; done")
    kbd_pass("portrait")
    d.rotate(1)
    time.sleep(2)
    focus_field()
    kbd_pass("paysage")
    d.rotate(0)
    d.sh("input keyevent 4")
    d.sh("am force-stop com.google.android.apps.messaging")


if __name__ == "__main__":
    setup()
    if what in ("app", "all"):
        onboarding()
        app()
    if what in ("kbd", "all"):
        kbd()
    if what == "kbd0":
        # one keyboard pass at rotation 0 only; tab11's rotation 0 is its natural landscape
        d.sh("ime set dev.pivisolutions.dictus/.ime.DictusImeService")
        d.rotate(0)
        d.sh("am start -a android.intent.action.SENDTO -d sms:5554 >/dev/null")
        time.sleep(8)
        focus_field() or (time.sleep(5), focus_field())
        d.sh("input keyevent 123; for i in $(seq 30); do input keyevent 67; done")
        kbd_pass(sys.argv[4])
        d.sh("am force-stop com.google.android.apps.messaging")
