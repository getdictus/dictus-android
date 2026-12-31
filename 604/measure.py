"""Does what was written just before `emulator-mic.sh stop` survive the next boot?
usage: python3 -I measure.py <folder>   with, in it: develop/ and changed/ (checkouts of the repository,
       each with its own emulator-mic.sh), A.apk and B.apk (same versionCode, x86_64 libraries)
Six passes in seven boots, one after the other: develop, changed, develop, changed, develop, changed.
Boot n+1 reads pass n, then prepares and runs pass n+1:
  install A, `adb shell sync`, 30 s: A is safely there; check its sha256
  install B over A with `emulator-mic.sh install`, copy two new files, `emulator-mic.sh stop` at once
The checkout under test starts, installs and stops: its script is also the one that ends the session.
Boot 7 then checks one stop of a frozen guest with the changed script."""
import hashlib, json, os, shutil, subprocess, sys, time

OUT = os.path.abspath(sys.argv[1])
N, S, AVD, PKG = "2", "emulator-5556", "dictus_sync_test", "dev.pivisolutions.dictus"
ORDER = ["develop", "changed"] * 3
ENV = {**os.environ, "DICTUS_AVD": AVD, "DICTUS_VERIFY_SESSION": "sync-before-stop", "DICTUS_EMU_WAIT_MIN": "600",
       "DICTUS_EMU_BOOT_TIMEOUT": "900", "PATH": "/opt/android-sdk/platform-tools:" + os.environ["PATH"]}
LOGS = OUT + "/logs"
os.makedirs(LOGS, exist_ok=True)
rows, boot, running = [], 0, None


def say(text):
    line = time.strftime("%F %H:%M:%S ") + text
    print(line, flush=True)
    with open(OUT + "/measure.log", "a") as f:
        f.write(line + "\n")


def sha(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        while block := f.read(1 << 20):
            h.update(block)
    return h.hexdigest()


NAMES = {sha(f"{OUT}/{name}.apk"): name for name in "AB"}


def adb(*args, t=120):
    r = subprocess.run(["adb", "-s", S, *args], capture_output=True, stdin=subprocess.DEVNULL, timeout=t, env=ENV)
    return (r.stdout + r.stderr).decode(errors="replace").strip()


def helper(which, *args, t=None):
    r = subprocess.run([f"{OUT}/{which}/.claude/skills/verify-dictus-android/helpers/emulator-mic.sh", *args], stdin=subprocess.DEVNULL,
                       stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=t, env=ENV)
    out = r.stdout.decode(errors="replace")
    with open(f"{LOGS}/boot{boot}-{args[0]}.log", "a") as f:
        f.write(out)
    if r.returncode:
        raise RuntimeError(f"{which} {args}: exit {r.returncode}: {out[-300:]}")
    return out


def start(which):
    global boot, running
    boot += 1
    for attempt in range(1, 4):
        say(f"boot {boot} ({which}): start, attempt {attempt}")
        try:
            helper(which, "start", N)
            break
        except RuntimeError as e:
            say(str(e))
            if attempt == 3:
                raise
    running = which
    say(f"boot {boot}: up, boot_count={adb('shell', 'settings get global boot_count')}")


def stop():
    global running
    which, begun = running, time.time()
    out = helper(which, "stop", N, t=200)
    running, took = None, time.time() - begun
    say(f"boot {boot}: {which} stop took {took:.1f} s" + "".join("; " + l for l in out.splitlines() if l.startswith("warn")))
    return took, out


def installed():
    path = adb("shell", f"pm path {PKG}")
    if not path.startswith("package:"):
        return "none"
    h = adb("shell", f"sha256sum {path.split(':', 1)[1].splitlines()[0]}").split()[0]
    return NAMES.get(h, "unreadable or other: " + h[:12])


def install(which, name):
    slot = f"{OUT}/{which}/app/build/outputs/apk/libre/debug/app-libre-debug.apk"
    os.makedirs(os.path.dirname(slot), exist_ok=True)
    shutil.copy(f"{OUT}/{name}.apk", slot)
    out = helper(which, "install", N, t=300)
    if "INSTALLED on" not in out:
        raise RuntimeError("install: " + out[-300:])


def read(row):
    for _ in range(30):  # the package service may still be starting: not an early "none"
        row["app"] = installed()
        if row["app"] != "none":
            break
        time.sleep(1)
    row["boots"] = int(adb("shell", "settings get global boot_count")) - row.pop("count")
    for name, want in row.pop("files").items():
        size = adb("shell", f"stat -c %s /data/local/tmp/{name}")
        got = adb("shell", f"sha256sum /data/local/tmp/{name}").split()[0]
        row[name.split("-")[0]] = "same content" if got == want else f"LOST ({size} bytes)" if size.isdigit() else "LOST (no file)"
    log = adb("shell", "logcat -d -b all -v time -s PackageManager PackageSettings")
    with open(f"{LOGS}/boot{boot}-packages.txt", "w") as f:
        f.write("\n".join(l for l in log.splitlines() if PKG in l or "/data/app" in l) + "\n")
    rows.append(row)
    with open(OUT + "/results.json", "w") as f:
        json.dump(rows, f, indent=1)
    say(f"RESULT {json.dumps(row)}")


def run_pass(number, which):
    install(which, "A")
    adb("shell", "sync")
    time.sleep(30)
    if installed() != "A":
        raise RuntimeError("A is not there: no start point")
    row = {"pass": number, "script": which, "count": int(adb("shell", "settings get global boot_count")), "files": {}}
    probes = {f"small-{number}": 4096, f"big-{number}": 20 << 20}
    for name, size in probes.items():
        with open(f"{OUT}/{name}", "wb") as f:
            f.write(os.urandom(size))
        row["files"][name] = sha(f"{OUT}/{name}")
    install(which, "B")
    done = time.time()
    for name in probes:
        adb("push", f"{OUT}/{name}", "/data/local/tmp/")
    row["install to stop, s"] = round(time.time() - done, 1)
    took, out = stop()
    row["stop, s"], row["warned"] = round(took, 1), "warn:" in out
    for name in probes:
        os.remove(f"{OUT}/{name}")
    return row


try:
    row = None
    for number, which in enumerate(ORDER, 1):
        start(which)
        if row:
            read(row)
        row = run_pass(number, which)
    start("changed")
    read(row)
    say("frozen guest: " + adb("emu", "avd", "pause").replace("\n", " "))
    took, out = stop()
    say(f"FROZEN stop took {took:.1f} s, warned={'warn:' in out}, last line: {out.strip().splitlines()[-1]}")
    say("ALL PASSES READ")
except BaseException as e:
    say(f"STOPPED: {e!r}")
finally:
    if running:
        try:
            stop()
        except Exception as e:
            say(f"last stop: {e!r}")
    say("SEQUENCE DONE")
