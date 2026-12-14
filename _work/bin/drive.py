# drive.py: small adb driver for the #339 v3 audit (emulator-5580 only), adapted from v2.
import os, re, subprocess, sys, time, xml.etree.ElementTree as ET

S = os.environ.get("SER", "emulator-5580")
PKG = "dev.pivisolutions.dictus"
P = os.environ["PROOFS"]
PREFS = "/home/pierre/.t3/worktrees/dictus-android/feat-365-bounded-width-2d31d271a8a87df0/tools/keyboard-bench/dictus_prefs.py"


def adb(*args):
    r = subprocess.run(["adb", "-s", S, *args], capture_output=True)
    return r.stdout.decode(errors="replace")


def sh(cmd):
    return adb("shell", cmd)


def density():
    return int(re.findall(r"density: (\d+)", sh("wm density"))[-1])


def shot(profile, name, note=""):
    d = os.path.join(P, profile)
    os.makedirs(d, exist_ok=True)
    path = os.path.join(d, name + ".png")
    data = subprocess.run(["adb", "-s", S, "exec-out", "screencap", "-p"], capture_output=True).stdout
    with open(path, "wb") as f:
        f.write(data)
    ime = ime_frame()
    fs = sh("settings get system font_scale").strip()
    with open(os.path.join(d, "metrics.txt"), "a") as f:
        f.write(f"{name} ime={ime} density={density()} font={fs} rot={sh('settings get system user_rotation').strip()} {note}\n")
    print("shot", path, "ime", ime, note)
    return path


def ime_frame():
    out = sh("dumpsys window windows")
    i = out.find("InputMethod}")
    if i < 0:
        return None
    seg = out[i:i + 6000]
    if "isOnScreen=false" in seg[:4000] or "mViewVisibility=0x8" in seg[:4000]:
        return None
    m = re.search(r"frame=\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", seg, re.I)
    return tuple(int(x) for x in m.groups()) if m else None


def nodes():
    for _ in range(3):
        sh("rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml >/dev/null 2>&1")
        x = adb("exec-out", "cat", "/sdcard/ui.xml")
        if x.startswith("<?xml"):
            break
        time.sleep(1)
    else:
        return []
    out = []
    for n in ET.fromstring(x).iter("node"):
        b = re.findall(r"-?\d+", n.get("bounds", ""))
        if len(b) == 4:
            out.append((n.get("text", ""), n.get("content-desc", ""), tuple(map(int, b)), n.get("resource-id", "") + "|" + n.get("class", "") + "|" + n.get("package", "")))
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
    # dictus_prefs.py rewrites the whole file from what it read; an empty read under load drops
    # every other key, so re-check every key written in this run and rewrite any that went missing.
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


def rotate(r, landscape=None):
    # `landscape` is ignored: dumpsys lags the turn, so a check on it ping-pongs. A fixed wait.
    sh("settings put system accelerometer_rotation 0")
    sh(f"settings put system user_rotation {r}")
    time.sleep(4)


def launch():
    sh(f"am start -n {PKG}/.MainActivity >/dev/null")
    time.sleep(4)
    sh(f"ime set {PKG}/.ime.DictusImeService")


def swipe_up(frac=0.6):
    # Finger held still before the lift: no fling, so two runs scroll by the same distance.
    w, h = cur()
    x, y0 = w // 2, int(h * 0.6)
    y1 = int(h * max(0.08, 0.6 - frac / 1.6))
    steps = 8
    cmd = [f"input motionevent DOWN {x} {y0}"]
    cmd += [f"input motionevent MOVE {x} {y0 + (y1 - y0) * k // steps}" for k in range(1, steps + 1)]
    cmd += ["sleep 0.6", f"input motionevent MOVE {x} {y1}", "sleep 0.3", f"input motionevent UP {x} {y1}"]
    sh("; ".join(cmd))
    time.sleep(1.2)


def swipe_down():
    w, h = cur()
    sh(f"input swipe {w // 2} {int(h * 0.3)} {w // 2} {int(h * 0.8)} 400")
    time.sleep(1.2)


def cur():
    m = re.findall(r"cur=(\d+)x(\d+)", sh("dumpsys window displays"))
    return int(m[0][0]), int(m[0][1])


def emu(*cmd):
    return adb("emu", *cmd)


def fold(closed):
    # The google_apis API 35 image takes the CLOSED/OPEN device state from `emu fold`, but keeps
    # its one display at 1768x2208: the outer screen is emulated with `wm size 884x2208`
    # (the AVD's displayRegion 0.1), as in the #339 v1 audit. Both change at once, so the app
    # gets the same configuration change (screen size and layout) as on a real fold.
    emu("fold" if closed else "unfold")
    sh("wm size 884x2208" if closed else "wm size reset")
    time.sleep(4)
    st = re.search(r"mCommittedState=Optional\[DeviceState\{identifier=\d+, name='(\w+)'", sh("dumpsys device_state"))
    print("fold" if closed else "unfold", st.group(1) if st else "?", "cur", cur())


def bars():
    """Status and navigation bar inset frames from dumpsys (px)."""
    out = sh("dumpsys window")
    res = {}
    for t in ("navigationBars", "statusBars", "tappableElement"):
        m = re.search(r"type=" + t + r" frame=\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\] visible=true", out)
        if m:
            res[t] = tuple(map(int, m.groups()))
    return res


if __name__ == "__main__":
    prof, cmd, *rest = sys.argv[1:]
    if cmd == "shot":
        shot(prof, rest[0])
    elif cmd == "nodes":
        for n in nodes():
            print(n)
    elif cmd == "tap":
        tap(rest[0])
    elif cmd == "bars":
        print(bars(), cur(), density())
