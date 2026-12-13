#!/usr/bin/env python3
"""drive.py <serial> <apk> <out_dir> <label> <rotate|fold>

Opens « Envoyer un retour », types « Bonj » in « Votre nom », then rotates (or unfolds and folds
back) while screenrecord runs; captures before / after and logs focus + keyboard state."""
import re
import subprocess
import sys
import time

ser, apk, out, label, mode = sys.argv[1:6]
PKG = "dev.pivisolutions.dictus"
IME = f"{PKG}/.ime.DictusImeService"


def adb(*a, check=True):
    return subprocess.run(["adb", "-s", ser, *a], capture_output=True, text=True, check=check).stdout


def sh(cmd):
    return adb("shell", cmd, check=False)


def log(msg):
    print(f"{time.strftime('%T')} [{label}] {msg}", flush=True)
    with open(f"{out}/{label}.log", "a") as f:
        f.write(f"{time.strftime('%T')} {msg}\n")


def shot(name):
    png = subprocess.run(["adb", "-s", ser, "exec-out", "screencap", "-p"], capture_output=True, check=True).stdout
    with open(f"{out}/{label}-{name}.png", "wb") as f:
        f.write(png)


def nodes():
    sh("uiautomator dump /sdcard/ui.xml >/dev/null 2>&1")
    xml = sh("cat /sdcard/ui.xml")
    res = []
    for m in re.finditer(r'<node [^>]*?text="([^"]*)"[^>]*?focused="(\w+)"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml):
        t, foc, x1, y1, x2, y2 = m.groups()
        res.append((t, foc == "true", (int(x1) + int(x2)) // 2, (int(y1) + int(y2)) // 2))
    return res, xml


def find(text):
    for t, foc, x, y in nodes()[0]:
        if t == text:
            return x, y
    return None


def tap_text(text, tries=8):
    for _ in range(tries):
        p = find(text)
        if p:
            sh(f"input tap {p[0]} {p[1]}")
            return True
        sh("input swipe 500 1500 500 700 400")
        time.sleep(1)
    raise SystemExit(f"not found: {text}")


def state(tag):
    ims = sh("dumpsys input_method")
    shown = re.search(r"mInputShown=(\w+)", ims)
    win = sh("dumpsys window InputMethod")
    vis = "isVisible=true" in win or "isOnScreen=true" in win
    _, xml = nodes()
    # The focused editable node, if any (Compose exposes the text field as an EditText).
    foc = re.findall(r'<node [^>]*?text="([^"]*)"[^>]*?class="android.widget.EditText"[^>]*?focused="true"', xml)
    size = sh("wm size").strip().replace("\n", " ")
    rot = sh("dumpsys window displays | grep -m1 -o 'mCurrentRotation=[A-Z_0-9]*'").strip()
    log(f"{tag}: mInputShown={shown.group(1) if shown else '?'} imeWindowVisible={vis} focusedEditText={foc} {size} {rot}")


def emu(cmd):
    subprocess.run(["adb", "-s", ser, "emu", *cmd.split()], capture_output=True, text=True)


def fold(closed):
    emu("fold" if closed else "unfold")
    sh("wm size 884x2208" if closed else "wm size reset")
    time.sleep(4)
    st = re.search(r"mCommittedState=Optional\[DeviceState\{identifier=\d+, name='(\w+)'", sh("dumpsys device_state"))
    log(("fold" if closed else "unfold") + f" device_state={st.group(1) if st else '?'}")


def rotate(r):
    sh("settings put system accelerometer_rotation 0")
    sh(f"settings put system user_rotation {r}")
    time.sleep(4)


log(f"install {apk}: " + adb("install", "-r", apk).strip().splitlines()[-1])
def select_ime():
  for _ in range(6):
    sh(f"ime enable {IME}")
    sh(f"ime set {IME}")
    time.sleep(3)
    if sh("settings get secure default_input_method").strip() == IME:
        break
  log("ime=" + sh("settings get secure default_input_method").strip())
rotate(0)
if mode == "fold":
    fold(True)
sh(f"am force-stop {PKG}")
sh(f"monkey -p {PKG} -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1")
time.sleep(4)
select_ime()
tap_text("Réglages")
time.sleep(1.5)
tap_text("Envoyer un retour")
time.sleep(2)
tap_text("Votre nom")
time.sleep(2)
sh("input text Bonj")
time.sleep(2)
state("before")
shot("1-before")

rec = subprocess.Popen(["adb", "-s", ser, "shell", "screenrecord", "--time-limit", "40", f"/sdcard/{label}.mp4"])
time.sleep(2)
if mode == "rotate":
    rotate(1)
    state("after rotation")
    shot("2-after-rotation")
    time.sleep(2)
    rotate(0)
    state("after rotation back")
    shot("3-after-rotation-back")
else:
    fold(False)
    time.sleep(1)
    state("after unfold")
    shot("2-after-unfold")
    time.sleep(1)
    fold(True)
    time.sleep(1)
    state("after fold")
    shot("3-after-fold")
time.sleep(2)
sh("pkill -INT screenrecord")
rec.wait(timeout=30)
time.sleep(2)
adb("pull", f"/sdcard/{label}.mp4", f"{out}/{label}.mp4")
sh(f"rm /sdcard/{label}.mp4 /sdcard/ui.xml")
sh(f"am force-stop {PKG}")
if mode == "fold":
    fold(False)
rotate(0)
log("done")
