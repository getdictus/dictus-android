# cap.py <serial> <profile_dir> <label> <apk>: Accueil and Réglages, light and dark, portrait and landscape (#526).
import os, re, subprocess, sys, time
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import drive as d

ser, prof, label, apk = sys.argv[1:5]
d.S = ser
d.PREFS = "/home/pierre/.t3/worktrees/dictus-android/fix-526-light-system-ba-f44751ccc6ada00b/tools/keyboard-bench/dictus_prefs.py"
os.makedirs(prof, exist_ok=True)


def shot(name):
    path = os.path.join(prof, f"{label}-{name}.png")
    data = subprocess.run(["adb", "-s", ser, "exec-out", "screencap", "-p"], capture_output=True).stdout
    open(path, "wb").write(data)
    # The appearance flags of the window that sets the bars, from SystemUI's view.
    sb = d.sh("dumpsys statusbar")
    m = re.findall(r"mAppearance=0x[0-9a-f]+|appearance=\w+|mNavbarColorAdjustmentFromAppearance\S*", sb, re.I)
    win = d.sh("dumpsys window windows")
    fm = re.search(r"mCurrentFocus=Window\{[^}]*\}", win)
    with open(os.path.join(prof, "metrics.txt"), "a") as f:
        f.write(f"{label}-{name} {m[:2]} focus={fm.group(0) if fm else '?'} bars={d.bars()}\n")
    print("shot", path)


subprocess.run(["adb", "-s", ser, "install", "-r", apk], capture_output=True)
d.sh("am force-stop dev.pivisolutions.dictus")
d.pref("has_completed_onboarding", "true", boolean=True)
THEMES = (("light", "clair"), ("dark", "sombre"))
if len(sys.argv) > 5: THEMES = tuple(t for t in THEMES if t[1] in sys.argv[5].split(","))
for theme, word in THEMES:
    d.pref("theme", theme)
    d.rotate(0)
    d.launch()
    d.tap("Accueil", exact=True, wait=2)
    shot(f"{word}-accueil-portrait")
    d.tap("Réglages", exact=True, wait=2)
    shot(f"{word}-reglages-portrait")
    d.rotate(1)
    time.sleep(2)
    shot(f"{word}-reglages-paysage")
    d.tap("Accueil", exact=True, wait=2)
    shot(f"{word}-accueil-paysage")
    d.rotate(0)
d.sh("am force-stop dev.pivisolutions.dictus")
print("CAP DONE")
