# drive.py: small adb driver for the #339 v2 audit (emulator-5554 only).
# Usage from a shell: python3 -I drive.py <profile> <command> [args...]
import os, re, subprocess, sys, time, xml.etree.ElementTree as ET

S = "emulator-5554"
PKG = "dev.pivisolutions.dictus"
P = "/home/pierre/OpenBot/Shared/pilotage/dictus-android/proofs/339-v2"
PREFS = "/home/pierre/.t3/worktrees/dictus-android/audit-339-v2-multi-device/tools/keyboard-bench/dictus_prefs.py"


def adb(*args, check=False):
    r = subprocess.run(["adb", "-s", S, *args], capture_output=True)
    if check and r.returncode:
        raise SystemExit(r.stderr.decode())
    return r.stdout.decode(errors="replace")


def sh(cmd):
    return adb("shell", cmd)


def density():
    out = sh("wm density")
    m = re.findall(r"density: (\d+)", out)
    return int(m[-1])


def shot(profile, name):
    d = os.path.join(P, profile)
    os.makedirs(d, exist_ok=True)
    path = os.path.join(d, name + ".png")
    data = subprocess.run(["adb", "-s", S, "exec-out", "screencap", "-p"], capture_output=True).stdout
    with open(path, "wb") as f:
        f.write(data)
    ime = ime_frame()
    with open(os.path.join(d, "metrics.txt"), "a") as f:
        f.write(f"{name} ime={ime} density={density()} rot={sh('settings get system user_rotation').strip()}\n")
    print("shot", path, "ime", ime)
    return path


def ime_frame():
    out = sh("dumpsys window windows")
    i = out.find("InputMethod}")
    if i < 0:
        return None
    m = re.search(r"frame=\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", out[i:i + 6000], re.I)
    vis = re.search(r"isVisible=(\w+)|mViewVisibility=0x(\d)", out[i:i + 6000])
    return tuple(int(x) for x in m.groups()) if m else None


def nodes():
    for _ in range(3):
        sh("uiautomator dump /sdcard/ui.xml >/dev/null 2>&1")
        x = adb("exec-out", "cat", "/sdcard/ui.xml")
        if x.startswith("<?xml"):
            break
        time.sleep(1)
    else:
        return []
    out = []
    for n in ET.fromstring(x).iter("node"):
        b = re.findall(r"\d+", n.get("bounds", ""))
        if len(b) == 4:
            out.append((n.get("text", ""), n.get("content-desc", ""), tuple(map(int, b)), n.get("resource-id", "") + "|" + n.get("class", "")))
    return out


def find(label, exact=False):
    for t, d, b, _ in nodes():
        for v in (t, d):
            if v and ((v == label) if exact else (label.lower() in v.lower())):
                return b
    return None


def tap_xy(x, y):
    sh(f"input tap {x} {y}")


def tap(label, exact=False, wait=1.5):
    b = find(label, exact)
    if not b:
        print("NOT FOUND:", label)
        return False
    tap_xy((b[0] + b[2]) // 2, (b[1] + b[3]) // 2)
    time.sleep(wait)
    return True


def key(x, y, ms=60):
    sh(f"input swipe {x} {y} {x} {y} {ms}")


def longpress(x, y, hold=1.2):
    sh(f"input motionevent DOWN {x} {y}")
    time.sleep(hold)


def release(x, y):
    sh(f"input motionevent UP {x} {y}")


DESIRED = {}


def _prefs_cmd(*a):
    return subprocess.run(["python3", "-I", PREFS, "--serial", S, *a], capture_output=True, text=True).stdout.strip()


def pref(name, value, boolean=False):
    # dictus_prefs.py rewrites the file from what it read; an empty read under load drops every
    # other key, so check all the keys this run wrote and write back any that went missing.
    DESIRED[name] = (value, boolean)
    for attempt in range(4):
        bad = []
        for k, (v, b) in list(DESIRED.items()):
            if _prefs_cmd("get", k) != v:
                bad.append(k)
                _prefs_cmd("set", *(["--bool"] if b else []), k, v)
        if not bad:
            break
        print("pref rewrite:", bad)
    print(f"{name} = {value}")


def rotate(r):
    sh("settings put system accelerometer_rotation 0")
    sh(f"settings put system user_rotation {r}")
    time.sleep(3)


def launch():
    sh(f"am start -n {PKG}/.MainActivity >/dev/null")
    time.sleep(4)
    sh(f"ime set {PKG}/.ime.DictusImeService")


def swipe_up(frac=0.6):
    w, h = screen()
    sh(f"input swipe {w // 2} {int(h * 0.6)} {w // 2} {int(h * max(0.08, 0.6 - frac / 1.6))} 500")
    time.sleep(1.2)


def screen():
    m = re.search(r"cur=(\d+)x(\d+)", sh("dumpsys window displays"))
    return int(m.group(1)), int(m.group(2))


if __name__ == "__main__":
    prof, cmd, *rest = sys.argv[1:]
    if cmd == "shot":
        shot(prof, rest[0])
    elif cmd == "nodes":
        for n in nodes():
            print(n)
    elif cmd == "tap":
        tap(rest[0])
