"""python3 -m unittest tools/tests/test_device_lock.py (about 60 s). Linux only, no device.

Tests helpers/lock.sh and helpers/emulator-mic.sh with a lock folder of their own (DICTUS_PROOFS),
never the real locks, and fake pgrep, adb, emulator and PipeWire tools, so that an emulator running
on the machine changes nothing."""
import fcntl
import os
import signal
import subprocess
import tempfile
import time
import unittest
from pathlib import Path

HELPERS = Path(__file__).parents[2] / ".claude/skills/verify-dictus-android/helpers"
LOCK_SH = HELPERS / "lock.sh"
MIC_SH = HELPERS / "emulator-mic.sh"


class Helpers(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.dir = Path(folder.name)
        self.lock = self.dir / ".emulator-lock"
        # env.sh puts $JAVA_HOME/bin first in PATH.
        self.tool("jdk/bin/pgrep", 'case "$*" in *qemu*) cat "$D/qemu" 2>/dev/null ;; esac; true')

    def tool(self, name, body):
        path = self.dir / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(f'#!/bin/bash\nD="{self.dir}"\n{body}\n')
        path.chmod(0o755)

    @staticmethod
    def reap(process):
        """Kill what is left of a script and of its children, whatever the test did."""
        try:
            os.killpg(process.pid, signal.SIGKILL)
        except ProcessLookupError:
            pass
        if not process.stdout.closed:
            process.communicate(timeout=5)

    def start(self, session, *args, script=LOCK_SH, **env):
        process = subprocess.Popen(["bash", str(script), *args], start_new_session=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True,
                                env={**os.environ, "DICTUS_PROOFS": str(self.dir), "DICTUS_LOCK_NAME": "emulator",
                                     "DICTUS_VERIFY_SESSION": session, "DICTUS_EVIDENCE_ROOT": str(self.dir / "evidence"),
                                     "JAVA_HOME": str(self.dir / "jdk"), **env})
        self.addCleanup(self.reap, process)
        return process

    def call(self, session, *args, **env):
        process = self.start(session, *args, **env)
        out = process.communicate(timeout=30)[0]
        return process.returncode, out


class DeviceLock(Helpers):
    def age(self, minutes):
        owner = self.lock / "owner"
        since = time.strftime("%Y-%m-%dT%H:%M:%S%z", time.localtime(time.time() - minutes * 60))
        lines = [line for line in owner.read_text().splitlines() if not line.startswith("since=")]
        owner.write_text("\n".join([*lines, f"since={since}"]) + "\n")

    def test_waiter_takes_the_lock_within_two_seconds_and_prints_one_line(self):
        self.assertEqual(0, self.call("one", "acquire", "first")[0])
        waiter = self.start("two", "acquire", "second")
        time.sleep(4)
        self.assertEqual(0, self.call("one", "release")[0])
        released = time.monotonic()
        out = waiter.communicate(timeout=10)[0]
        self.assertLess(time.monotonic() - released, 2, out)
        self.assertEqual(["emulator lock held by:", "LOCK ACQUIRED token"],
                         [line.split("=")[0].replace(" token", " token") if "ACQUIRED" in line else line[:22] for line in out.splitlines()], out)

    def test_one_new_line_when_the_owner_changes(self):
        self.call("one", "acquire")
        waiter = self.start("two", "acquire", DICTUS_LOCK_POLL_SEC="0.2")
        time.sleep(1)
        owner = self.lock / "owner"
        (self.dir / "next").write_text(owner.read_text().replace("session=one", "session=three"))
        os.replace(self.dir / "next", owner)
        time.sleep(1)
        (owner).unlink(), self.lock.rmdir()
        out = waiter.communicate(timeout=10)[0]
        self.assertEqual((1, 1, 3), (out.count("session=one"), out.count("session=three"), len(out.splitlines())), out)

    def test_many_waiters_never_hold_it_together(self):
        self.call("one", "acquire")
        waiters = {name: self.start(name, "acquire", DICTUS_LOCK_POLL_SEC="0.1") for name in "abcd"}
        self.call("one", "release")
        give_up = time.monotonic() + 20
        while waiters:
            self.assertLess(time.monotonic(), give_up, f"still waiting: {sorted(waiters)}")
            time.sleep(0.4)
            got = [name for name, process in waiters.items() if process.poll() is not None]
            self.assertLessEqual(len(got), 1)
            for name in got:
                waiters.pop(name).communicate()
                self.assertIn(f"session={name}", (self.lock / "owner").read_text())
                self.assertEqual(0, self.call(name, "release")[0])

    def test_only_the_owner_releases(self):
        self.call("one", "acquire")
        code, out = self.call("two", "release")
        self.assertEqual((1, True, True), (code, "REFUSED" in out, self.lock.exists()), out)

    def test_zero_minutes_tries_once(self):
        self.call("one", "acquire")
        start = time.monotonic()
        code, out = self.call("two", "acquire", DICTUS_LOCK_WAIT_MIN="0")
        self.assertEqual((1, True, True), (code, "LOCK TIMEOUT" in out, time.monotonic() - start < 2), out)

    def test_guard_held_by_another_does_not_outlast_the_limit(self):
        with open(self.dir / ".emulator-lock.flock", "w") as guard:
            fcntl.flock(guard, fcntl.LOCK_EX)
            start = time.monotonic()
            code, out = self.call("two", "acquire", DICTUS_LOCK_WAIT_MIN="0")
        self.assertEqual((1, True), (code, time.monotonic() - start < 4), out)

    def test_sleep_is_capped_by_the_limit(self):
        self.call("one", "acquire")
        self.tool("jdk/bin/sleep", 'echo "$1" >> "$D/slept"; exec /bin/sleep 3')
        self.start("two", "acquire", DICTUS_LOCK_WAIT_MIN="1", DICTUS_LOCK_POLL_SEC="600")
        time.sleep(1.5)
        self.assertLessEqual(int((self.dir / "slept").read_text().split()[0]), 60)

    def test_lock_is_given_back_when_the_token_or_the_owner_cannot_be_written(self):
        token = self.dir / "evidence/sessions/two/token.emulator"
        token.mkdir(parents=True)  # a folder where the file goes: the write fails
        code, out = self.call("two", "acquire")
        self.assertEqual((1, True, False), (code, "LOCK ERROR" in out, self.lock.exists()), out)
        self.assertEqual(0, self.call("one", "acquire")[0], "free for the others")

    def test_stale_lock_is_taken_over_at_once(self):
        self.call("one", "acquire")
        self.age(50)
        code, out = self.call("two", "acquire", DICTUS_LOCK_STALE_MIN="45")
        self.assertEqual((0, True), (code, "STALE" in out), out)

    def test_lock_that_becomes_stale_during_the_wait_is_taken_over(self):
        self.call("one", "acquire")
        waiter = self.start("two", "acquire", DICTUS_LOCK_STALE_MIN="45", DICTUS_LOCK_RETRY_SEC="1")
        time.sleep(1.5)
        self.assertIsNone(waiter.poll())
        self.age(50)
        self.assertIn("STALE", waiter.communicate(timeout=10)[0])

    def test_old_lock_is_kept_while_an_emulator_runs_and_without_the_stale_setting(self):
        self.call("one", "acquire")
        self.age(50)
        self.assertEqual(1, self.call("two", "acquire", DICTUS_LOCK_WAIT_MIN="0")[0])
        (self.dir / "qemu").write_text("123\n")
        waiter = self.start("two", "acquire", DICTUS_LOCK_STALE_MIN="45", DICTUS_LOCK_RETRY_SEC="1", DICTUS_LOCK_POLL_SEC="0.2")
        time.sleep(3)
        waiter.terminate()
        out = waiter.communicate(timeout=10)[0]
        self.assertEqual((True, 1), (self.lock.exists(), out.count("not stale")), out)


class EmulatorStart(Helpers):
    """start and stop with fakes that look alive: processes named qemu-system and pw-loopback."""

    def setUp(self):
        super().setUp()
        self.tool("sdk/emulator/emulator", """[ "$1" = -list-avds ] && { echo dictus_api35; exit; }
echo $$ | tee -a "$D/pids" > "$D/qemu-pid"
exec -a qemu-system-fake sleep 60""")
        self.tool("jdk/bin/pgrep", 'case "$*" in "-f "*) cat "$D/qemu-pid" 2>/dev/null ;; esac; true')
        self.tool("jdk/bin/pw-loopback", """grep -o 'node.name=[a-z_0-9]*' <<<"$*" | sed 's/.*=\\(.*\\)/node.name = "\\1"/' >> "$D/nodes"
echo $$ >> "$D/pids"
exec -a pw-loopback sleep 60""")
        self.tool("jdk/bin/pw-cli", 'cat "$D/nodes" 2>/dev/null; true')
        self.addCleanup(self.kill_fakes)

    def kill_fakes(self):
        pids = self.dir / "pids"
        for pid in pids.read_text().split() if pids.exists() else []:
            try:
                if Path(f"/proc/{pid}/comm").read_text().strip() in ("sleep", "innocent", "bash"):
                    os.kill(int(pid), signal.SIGKILL)
            except (FileNotFoundError, ProcessLookupError):
                pass

    def mic(self, *args, seconds=25, **env):
        process = self.start("one", *args, script=MIC_SH, ANDROID_HOME=str(self.dir / "sdk"), **env)
        try:
            out = process.communicate(timeout=seconds)[0]
        except subprocess.TimeoutExpired:
            self.fail(f"emulator-mic.sh {args} still runs after {seconds} s, lock held: {self.lock.exists()}")
        return process.returncode, out

    def test_start_then_stop(self):
        self.tool("sdk/platform-tools/adb", """case "$*" in
*getprop*) echo 1 ;; *hostmicon*) echo OK ;; *"emu kill"*) kill $(cat "$D/qemu-pid") ;; esac""")
        code, out = self.mic("start", "1")
        self.assertEqual((0, True, True), (code, "SERIAL emulator-5554" in out, self.lock.exists()), out)
        code, out = self.mic("stop", "1")
        self.assertEqual((0, False), (code, self.lock.exists()), out)

    def test_stalled_adb_gives_the_lock_back(self):
        self.tool("sdk/platform-tools/adb", "exec sleep 60")
        code, out = self.mic("start", "1", DICTUS_EMU_BOOT_TIMEOUT="2")
        self.assertEqual((1, True, False), (code, "no boot_completed" in out, self.lock.exists()), out)

    ANSWERS = 'case "$*" in *getprop*) echo 1 ;; *hostmicon*) echo OK ;; *"emu kill"*) kill $(cat "$D/qemu-pid") ;; esac'

    def test_second_start_asks_a_slow_adb_again(self):
        self.tool("sdk/platform-tools/adb", self.ANSWERS)
        self.assertEqual(0, self.mic("start", "1")[0])
        self.tool("sdk/platform-tools/adb", '[ -e "$D/asked" ] || { touch "$D/asked"; exit 1; }; ' + self.ANSWERS)
        # As on a real machine, the running emulator now shows up in pgrep.
        self.tool("jdk/bin/pgrep", 'case "$*" in *qemu*) cat "$D/qemu-pid" ;; esac; true')
        code, out = self.mic("start", "1", seconds=10)
        self.assertEqual((0, True), (code, "already running" in out), out)

    def test_boot_that_ends_during_the_last_pause_counts(self):
        # Not booted at the first look; booted once the limit has passed during the pause.
        self.tool("sdk/platform-tools/adb", '[ -e "$D/asked" ] || { touch "$D/asked"; exit 1; }; ' + self.ANSWERS)
        code, out = self.mic("start", "1", DICTUS_EMU_BOOT_TIMEOUT="1")
        self.assertEqual(0, code, out)

    def test_stop_never_signals_a_pid_that_is_no_longer_the_emulator(self):
        """The fake emulator turns into another program under the same pid, as a reused number would:
        1 = during the adb request, 2 = after adb's failure, 3 = between TERM and KILL."""
        (self.dir / "innocent").symlink_to("/bin/sleep")
        for turns in (1, 2, 3):
            with self.subTest(signals_before_it_ends=turns):
                (self.dir / "nodes").unlink(missing_ok=True)  # the fake audio nodes of the round before
                self.tool("jdk/bin/sleep", 'exec /bin/sleep "$@"')
                self.tool("sdk/emulator/emulator", """[ "$1" = -list-avds ] && { echo dictus_api35; exit; }
echo $$ | tee -a "$D/pids" > "$D/qemu-pid"
exec -a qemu-system-fake bash "$D/qemu.sh" """)
                self.tool("qemu.sh", f"""n=0
trap 'n=$((n + 1)); [ $n -lt {turns} ] || exec "$D/innocent" 60' TERM
while :; do /bin/sleep 0.1; done""")
                self.tool("sdk/platform-tools/adb", """case "$*" in *getprop*) echo 1 ;; *hostmicon*) echo OK ;;
*"emu kill"*) kill $(cat "$D/qemu-pid"); /bin/sleep 0.5; exit 1 ;; esac""")
                self.assertEqual(0, self.mic("start", "1")[0])
                self.tool("jdk/bin/sleep", '[ "$1" = 2 ] && exec /bin/sleep 0.5; exec /bin/sleep 0.05')  # 30 s in 2
                code, out = self.mic("stop", "1")
                name = Path("/proc") / (self.dir / "qemu-pid").read_text().strip() / "comm"
                self.assertTrue(name.exists() and name.read_text() == "innocent\n", f"killed: {out}")
                self.assertEqual((0, False), (code, self.lock.exists()), out)

    def test_stop_keeps_lock_and_pids_when_a_process_survives(self):
        self.tool("sdk/platform-tools/adb", self.ANSWERS)
        fake = (self.dir / "jdk/bin/pw-loopback").read_text().split("\n", 2)[2]
        self.tool("jdk/bin/pw-loopback", "trap '' TERM\n" + fake)
        self.assertEqual(0, self.mic("start", "1")[0])
        code, out = self.mic("stop", "1")
        self.assertEqual((1, True, False), (code, self.lock.exists(), "STOPPED" in out), out)
        self.assertTrue((self.dir / "emulator-mic/1/loopback.pid").exists())

    def test_stop_with_a_stalled_adb_gives_the_lock_back(self):
        self.tool("sdk/platform-tools/adb", 'case "$*" in *getprop*) echo 1 ;; *hostmicon*) echo OK ;; esac')
        self.assertEqual(0, self.mic("start", "1")[0])
        self.tool("sdk/platform-tools/adb", "exec sleep 60")
        code, out = self.mic("stop", "1")
        self.assertEqual((0, False), (code, self.lock.exists()), out)


if __name__ == "__main__":
    unittest.main()
