# pass.py <dir> <clair|sombre> <n|p13> <app|kbd|plier...>: one capture pass of the #339 v3 audit.
# Captures go to <dir>/<theme>-<font>-<name>.png. No dictation is ever made.
#   app    onboarding steps (DataStore jump), Accueil, Modèles, Réglages, portrait + landscape
#   kbd    Google Messages composer, « Bonj » on Dictus keys, accents, 123, emoji, portrait + landscape
#   plier  (foldable) fold <-> unfold with the keyboard up in Messages and during the onboarding
import sys, time
sys.path.insert(0, __file__.rsplit("/", 1)[0])
import drive as d
import keys as K

prof, theme, font, what = sys.argv[1:5]
T = f"{theme}-{font}"
PREF = {"clair": "light", "sombre": "dark"}[theme]
SCALE = {"n": "1.0", "p13": "1.3"}[font]


def shot(name, note=""):
    return d.shot(prof, f"{T}-{name}", note)


def setup():
    d.sh(f"cmd uimode night {'yes' if theme == 'sombre' else 'no'}")
    d.sh(f"settings put system font_scale {SCALE}")
    d.pref("theme", PREF)
    d.sh("cmd locale set-app-locales dev.pivisolutions.dictus --locales fr")


def tabs_note():
    # bounds of the bottom tab labels and of the navigation bar, to answer B1 in numbers
    out = []
    for t, c, b, r in d.nodes():
        if t in ("Accueil", "Modèles", "Réglages") and b[1] > d.cur()[1] // 2:
            out.append(f"{t}{list(b)}")
    return "tabs=" + ",".join(out) + f" bars={d.bars()}"


def focus_field(retry=True):
    for t, c, b, r in d.nodes():
        if "EditText" in r:
            d.tap_xy((b[0] + b[2]) // 2, (b[1] + b[3]) // 2)
            time.sleep(2.5)
            return True
    if retry:
        time.sleep(3)
        return focus_field(False)
    print("no EditText")
    return False


def onboarding(rot_land=True):
    d.pref("has_completed_onboarding", "false", True)
    for i, step in enumerate(["welcome", "language", "keyboardSetup", "firstDictation", "completion"], 1):
        d.sh("am force-stop dev.pivisolutions.dictus")
        d.pref("onboarding_step", step)
        d.rotate(0)
        d.launch()
        time.sleep(2 if step != "firstDictation" else 4)
        shot(f"app-0{i}-{step}")
        if step == "firstDictation":
            focus_field()
            shot(f"app-0{i}a-{step}-clavier")
        if step == "language":
            d.swipe_up(0.8)
            shot(f"app-0{i}a-{step}-defile")
        if rot_land and step in ("welcome", "language", "firstDictation"):
            d.rotate(1)
            time.sleep(3)
            if step == "firstDictation":
                focus_field()
            shot(f"app-0{i}b-{step}-paysage")
            d.rotate(0)
    d.sh("am force-stop dev.pivisolutions.dictus")
    d.pref("onboarding_step", "completion")
    d.pref("has_completed_onboarding", "true", True)


def app(land=True):
    d.rotate(0)
    d.launch()
    time.sleep(2)
    shot("app-08-accueil", tabs_note())
    if land:
        d.rotate(1)
        shot("app-08b-accueil-paysage", tabs_note())
        d.rotate(0)
        time.sleep(1)
    d.tap("Modèles", exact=True)
    shot("app-09-modeles", tabs_note())
    d.swipe_up(0.8)
    shot("app-09b-modeles-bas", tabs_note())
    d.tap("Réglages", exact=True)
    shot("app-10-reglages", tabs_note())
    for i in range(1, 7):
        d.swipe_up(0.7)
        shot(f"app-10{'bcdefg'[i - 1]}-reglages-defile{i}", tabs_note())
    if land:
        d.rotate(1)
        shot("app-10z-reglages-paysage", tabs_note())
        d.rotate(0)


def keymap(png):
    f = d.ime_frame()
    if not f:
        print("no IME frame"); return None
    x0, x1 = f[0], f[2]
    bands = K.key_rows(png, f[1], d.density(), x0, x1)
    # drop bands touching the bottom (3-button navigation bar inside the IME window)
    rows = [b for b in bands]
    for cut in range(0, 3):
        cand = rows[-4 - cut:len(rows) - cut] if cut else rows[-4:]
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
    m["shift"] = at(0.75, r3)
    for i, ch in enumerate("wxcvbn'"):
        m[ch] = at(2 + i, r3)
    m["del"] = at(9.25, r3)
    for u, ch in ((0.625, "123"), (1.875, "emoji"), (5, "space"), (9, "return")):
        m[ch] = at(u, r4)
    print("rows", cand, "dp heights", [round((b - a + 1) * 160 / d.density()) for a, b in cand])
    return m


def type_bonj(m):
    for ch in "bonj":
        d.key(*m[ch])
        time.sleep(0.5)
    time.sleep(1.5)


def kbd_pass(suffix):
    png = shot(f"kbd-{suffix}-1-lettres", f"bars={d.bars()}")
    m = keymap(png)
    if not m:
        return
    type_bonj(m)
    shot(f"kbd-{suffix}-2-bonj")
    x, y = m["e"]
    d.longpress(x, y, 1.2)
    shot(f"kbd-{suffix}-3-accents-e")
    d.release(x, y)
    time.sleep(0.5)
    for _ in range(6):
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


def open_messages():
    d.sh("ime set dev.pivisolutions.dictus/.ime.DictusImeService")
    d.sh("am start -a android.intent.action.SENDTO -d sms:5554 >/dev/null")
    time.sleep(7)
    focus_field()
    d.sh("input keyevent 123; for i in $(seq 30); do input keyevent 67; done")


def kbd(land=True):
    d.rotate(0)
    open_messages()
    kbd_pass("portrait")
    if land:
        d.rotate(1)
        time.sleep(2)
        focus_field()
        kbd_pass("paysage")
        d.rotate(0)
    d.sh("input keyevent 4")
    d.sh("am force-stop com.google.android.apps.messaging")


def plier():
    """Foldable: start folded, fold <-> unfold with the keyboard up and during the onboarding."""
    d.rotate(0)
    d.fold(True)
    # 1. Messages, « Bonj » typed, keyboard up
    open_messages()
    png = shot("plier-1a-messages-plie-bonj-avant")
    m = keymap(png)
    if m:
        type_bonj(m)
    shot("plier-1b-messages-plie-bonj")
    d.fold(False)
    time.sleep(2)
    shot("plier-1c-messages-ouvert-apres-depliage")
    m = keymap(shot("plier-1d-messages-ouvert-2s"))
    if m:
        d.key(*m["o"]); time.sleep(1.5)
        shot("plier-1e-messages-ouvert-tape-o")
    d.fold(True)
    time.sleep(2)
    shot("plier-1f-messages-plie-apres-pliage")
    d.sh("input keyevent 4")
    d.sh("am force-stop com.google.android.apps.messaging")
    # 2. Onboarding « Essayez maintenant », keyboard up, folded -> open -> folded
    d.pref("has_completed_onboarding", "false", True)
    d.sh("am force-stop dev.pivisolutions.dictus")
    d.pref("onboarding_step", "firstDictation")
    d.launch(); time.sleep(4)
    focus_field()
    shot("plier-2a-essayez-plie-clavier")
    d.fold(False); time.sleep(2)
    shot("plier-2b-essayez-ouvert-apres-depliage")
    d.fold(True); time.sleep(2)
    shot("plier-2c-essayez-plie-apres-pliage")
    # 3. Onboarding language step, scrolled, folded -> open -> folded
    d.sh("am force-stop dev.pivisolutions.dictus")
    d.pref("onboarding_step", "language")
    d.launch(); time.sleep(3)
    d.swipe_up(0.8)
    shot("plier-3a-langue-plie-defile")
    d.fold(False); time.sleep(2)
    shot("plier-3b-langue-ouvert-apres-depliage")
    d.fold(True); time.sleep(2)
    shot("plier-3c-langue-plie-apres-pliage")
    # 4. Onboarding welcome and keyboard setup, open -> folded
    for i, step in ((4, "welcome"), (5, "keyboardSetup")):
        d.sh("am force-stop dev.pivisolutions.dictus")
        d.pref("onboarding_step", step)
        d.fold(False)
        d.launch(); time.sleep(3)
        shot(f"plier-{i}a-{step}-ouvert")
        d.fold(True); time.sleep(2)
        shot(f"plier-{i}b-{step}-plie-apres-pliage")
    d.sh("am force-stop dev.pivisolutions.dictus")
    d.pref("onboarding_step", "completion")
    d.pref("has_completed_onboarding", "true", True)
    # 5. App: Réglages scrolled, folded -> open -> folded
    d.launch(); time.sleep(2)
    d.tap("Réglages", exact=True)
    d.swipe_up(0.7); d.swipe_up(0.7)
    shot("plier-6a-reglages-plie-defile", tabs_note())
    d.fold(False); time.sleep(2)
    shot("plier-6b-reglages-ouvert-apres-depliage", tabs_note())
    d.fold(True); time.sleep(2)
    shot("plier-6c-reglages-plie-apres-pliage", tabs_note())
    d.tap("Modèles", exact=True)
    shot("plier-7a-modeles-plie")
    d.fold(False); time.sleep(2)
    shot("plier-7b-modeles-ouvert-apres-depliage")


def plier_retour():
    """Foldable, keyboard up with « Bonj » typed: Google Messages shows its own sign-in screen
    after an unfold, so the host field is Dictus's « Envoyer un retour » name field."""
    d.rotate(0)
    d.fold(True)
    d.sh("am force-stop dev.pivisolutions.dictus")
    d.launch(); time.sleep(2)
    d.tap("Réglages", exact=True)
    for _ in range(8):
        if d.find("Envoyer un retour", exact=True):
            break
        d.swipe_up(0.6)
    d.tap("Envoyer un retour", exact=True, wait=2.5)
    focus_field()
    png = shot("plier-8a-retour-plie-clavier")
    m = keymap(png)
    if not m:
        return
    type_bonj(m)
    shot("plier-8b-retour-plie-bonj")
    d.fold(False); time.sleep(2)
    shot("plier-8c-retour-ouvert-apres-depliage")
    m = keymap(shot("plier-8d-retour-ouvert-2s"))
    if m:
        d.key(*m["o"]); time.sleep(1.5)
        shot("plier-8e-retour-ouvert-tape-o")
    d.fold(True); time.sleep(2)
    m = keymap(shot("plier-8f-retour-plie-apres-pliage"))
    if m:
        d.key(*m["u"]); time.sleep(1.5)
        shot("plier-8g-retour-plie-tape-u")
    d.sh("input keyevent 4")
    d.sh("am force-stop dev.pivisolutions.dictus")


if __name__ == "__main__":
    setup()
    for w in what.split(","):
        if w == "app":
            onboarding(); app()
        elif w == "app-portrait":
            onboarding(False); app(False)
        elif w == "kbd":
            kbd()
        elif w == "kbd-portrait":
            kbd(False)
        elif w == "plier":
            plier()
        elif w == "plier-retour":
            plier_retour()
        elif w == "fold":
            d.fold(True)
        elif w == "unfold":
            d.fold(False)
