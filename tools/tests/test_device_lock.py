"""python3 -m unittest tools/tests/test_device_lock.py (about 2 min). Linux only, no device.

Tests helpers/lock.sh, emulator-mic.sh and launch.sh with a lock folder (DICTUS_PROOFS) and a machine
lock (HEAVY_LOCK_FILE) of their own, never the real locks, and fake gradlew, pgrep, adb, emulator and PipeWire tools, so that an emulator running
on the machine changes nothing."""
import contextlib
import fcntl
import os
import shutil
import signal
import subprocess
import tempfile
import time
import unittest
from pathlib import Path

HELPERS = Path(__file__).parents[2] / ".claude/skills/verify-dictus-android/helpers"
LOCK_SH = HELPERS / "lock.sh"
MIC_SH = HELPERS / "emulator-mic.sh"
HEAVY_SH = Path(__file__).parents[2] / "scripts/heavy.sh"


class Helpers(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.dir = Path(folder.name)
        self.lock = self.dir / ".emulator-lock"
        self.machine = self.dir / "machine.lock"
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
                                # A shell's background job ignores INT, and so would all that these tests start.
                                preexec_fn=lambda: signal.signal(signal.SIGINT, signal.SIG_DFL),
                                env={**{k: v for k, v in os.environ.items() if k != "HEAVY_LOCK_HOLDER"},
                                     "HEAVY_LOCK_FILE": str(self.machine), "HEAVY_MIN_FREE_MB": "0", "DICTUS_PROOFS": str(self.dir), "DICTUS_LOCK_NAME": "emulator",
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

    def test_release_with_a_token_leaves_a_newer_lock(self):
        self.call("one", "acquire")
        code, out = self.call("one", "release", "an-older-token")
        self.assertEqual((1, True, True), (code, "REFUSED" in out, self.lock.exists()), out)
        token = (self.lock / "owner").read_text().split("\n")[0].removeprefix("token=")
        code, out = self.call("one", "release", token)
        self.assertEqual((0, False), (code, self.lock.exists()), out)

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


class EmulatorFakes(Helpers):
    """start and stop with fakes that look alive: processes named qemu-system and pw-loopback."""

    def setUp(self):
        super().setUp()
        self.tool("sdk/emulator/emulator", """[ "$1" = -list-avds ] && { echo dictus_api35; exit; }
echo $$ | tee -a "$D/pids" > "$D/qemu-pid"
exec -a qemu-system-fake sleep 60""")
        self.tool("jdk/bin/pgrep", 'case "$*" in "-f "*) p="$(cat "$D/qemu-pid" 2>/dev/null)" && kill -0 $p 2>/dev/null && echo $p ;; *qemu-system*) cat "$D/qemu" 2>/dev/null ;; *GradleDaemon*) cat "$D/daemon" 2>/dev/null && [[ "$1" = *a* ]] && echo FULL COMMAND LINE ;; esac; true')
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

    ANSWERS = 'case "$*" in *getprop*) echo 1 ;; *hostmicon*) echo OK ;; *"emu kill"*) kill $(cat "$D/qemu-pid") ;; esac'

    def begin(self, session, *args, script=MIC_SH, **env):
        return self.start(session, *args, script=script, ANDROID_HOME=str(self.dir / "sdk"), **env)

    def wrapped(self, wrapper, *command):
        """A command as a shell runs it, behind heavy.sh or flock."""
        return self.begin("one", "-c", '"$@"; exit $?', "_", *wrapper, *map(str, command), script="--norc")

    def machine_free(self):
        return subprocess.run(["flock", "-n", self.machine, "true"]).returncode == 0


class EmulatorStart(EmulatorFakes):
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
        1 = during the adb request, 2 = after adb's failure, 3 = between TERM and KILL. Unlike a
        real newcomer it was born as the emulator, so it drops the TERM due when the session ends."""
        (self.dir / "innocent").symlink_to("/bin/sleep")
        for turns in (1, 2, 3):
            with self.subTest(signals_before_it_ends=turns):
                (self.dir / "nodes").unlink(missing_ok=True)  # the fake audio nodes of the round before
                self.tool("jdk/bin/sleep", 'exec /bin/sleep "$@"')
                self.tool("sdk/emulator/emulator", """[ "$1" = -list-avds ] && { echo dictus_api35; exit; }
echo $$ | tee -a "$D/pids" > "$D/qemu-pid"
exec -a qemu-system-fake bash "$D/qemu.sh" """)
                self.tool("qemu.sh", f"""n=0
trap 'n=$((n + 1)); [ $n -lt {turns} ] || exec setpriv --pdeathsig clear "$D/innocent" 60' TERM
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
        code, out = self.mic("stop", "1", seconds=50)  # 10 s for the sync, 10 s for the kill
        self.assertEqual((0, False), (code, self.lock.exists()), out)


class MachineFakes(EmulatorFakes):
    def setUp(self):
        super().setUp()
        self.tool("sdk/platform-tools/adb", self.ANSWERS)

    def build(self):
        return self.start("builder", "touch", str(self.dir / "built"), script=HEAVY_SH)

    @contextlib.contextmanager
    def machine_taken(self):
        """By another process: a lock held by this one would be above the scripts it starts."""
        other = subprocess.Popen(["flock", "-o", self.machine, "sleep", "30"], start_new_session=True)
        try:
            self.until("the machine lock is taken", lambda: not self.machine_free())
            yield
        finally:
            os.killpg(other.pid, signal.SIGKILL)
            other.wait()

    def until(self, what, done, seconds=15):
        give_up = time.monotonic() + seconds
        while not done():
            self.assertLess(time.monotonic(), give_up, f"not within {seconds} s: {what}")
            time.sleep(0.05)

    def emulator_runs(self):
        try:
            pid = (self.dir / "qemu-pid").read_text().strip()
            return bool(pid) and Path(f"/proc/{pid}/stat").read_text().rsplit(")", 1)[1].split()[0] not in "ZX"
        except FileNotFoundError:
            return False

    def assert_all_free(self, after):
        self.until(f"machine lock free after {after}", self.machine_free)
        self.until(f"emulator gone after {after}", lambda: not self.emulator_runs())
        self.until(f"emulator lock free after {after}", lambda: not self.lock.exists())

    def fresh_nodes(self):
        """The fake audio nodes of the round before."""
        (self.dir / "nodes").unlink(missing_ok=True)

    def session_pid(self):
        """The child of heavy.sh that is not its idle witness."""
        holder = (self.dir / "emulator-mic/1/holder.pid").read_text().strip()
        children = Path(f"/proc/{holder}/task/{holder}/children").read_text().split()
        session, = [pid for pid in children if Path(f"/proc/{pid}/comm").read_text() != "tail\n"]
        return int(session)


class MachineLock(MachineFakes):
    """The emulator's session holds the machine lock of scripts/heavy.sh."""

    def test_a_build_waits_for_the_session_and_starts_when_it_stops(self):
        self.assertEqual(0, self.mic("start", "1")[0])
        build = self.build()
        time.sleep(1.5)
        self.assertFalse((self.dir / "built").exists(), "a build ran beside the emulator")
        code, out = self.mic("stop", "1")
        self.assertEqual(0, code, out)
        out = build.communicate(timeout=10)[0]
        self.assertEqual((0, True), (build.returncode, (self.dir / "built").exists()), out)
        self.assertRegex(out, r"waiting for the lock .* held by emulator-mic.sh \(pid \d+, in /\S+, since 20\S+ \d+:\d+\)")

    def test_what_the_emulator_leaves_behind_does_not_keep_the_lock(self):
        emulator = self.dir / "sdk/emulator/emulator"
        emulator.write_text(emulator.read_text().replace("exec -a", 'setsid sleep 60 & echo $! >> "$D/pids"\nexec -a'))
        self.assertEqual(0, self.mic("start", "1")[0])
        self.assertFalse(self.machine_free())
        self.assertEqual(0, self.mic("stop", "1")[0])
        self.assertTrue(self.machine_free())

    def test_all_is_free_after_a_kill_of_the_emulator(self):
        self.assertEqual(0, self.mic("start", "1")[0])
        self.assertFalse(self.machine_free())
        os.kill(int((self.dir / "qemu-pid").read_text()), signal.SIGKILL)
        self.assert_all_free("SIGKILL of the emulator")

    def test_all_is_free_after_a_kill_of_the_holder(self):
        self.assertEqual(0, self.mic("start", "1")[0])
        self.assertFalse(self.machine_free())
        os.kill(int((self.dir / "emulator-mic/1/holder.pid").read_text()), signal.SIGKILL)
        self.assert_all_free("SIGKILL of heavy.sh")

    def test_a_kill_of_the_session_stops_the_emulator_and_frees_the_machine(self):
        self.assertEqual(0, self.mic("start", "1")[0])
        os.kill(self.session_pid(), signal.SIGKILL)
        self.until("machine lock free", self.machine_free)
        self.until("emulator gone", lambda: not self.emulator_runs())
        code, out = self.mic("stop", "1")  # the emulator lock is left to its owner's stop or to the stale rule
        self.assertEqual((0, False), (code, self.lock.exists()), out)

    def test_all_is_free_after_start_is_killed_during_the_boot(self):
        self.tool("sdk/platform-tools/adb", 'case "$*" in *getprop*) echo 0 ;; *"emu kill"*) kill $(cat "$D/qemu-pid") ;; esac')
        for sig in (signal.SIGINT, signal.SIGTERM, signal.SIGKILL):
            with self.subTest(sig=sig.name):
                self.fresh_nodes()
                start = self.begin("one", "start", "1")
                self.until("the emulator runs", self.emulator_runs)
                self.until("the machine lock is held", lambda: not self.machine_free())
                time.sleep(1)
                os.killpg(start.pid, sig)  # the whole group: Ctrl-C, or the shell killed with it
                if sig != signal.SIGKILL:
                    out = start.communicate(timeout=30)[0]
                    self.assertEqual((True, False), (self.machine_free(), self.lock.exists()), f"start left before the end of its undoing: {out}")
                self.assert_all_free(sig.name)

    def test_a_start_killed_in_the_queue_never_starts_an_emulator(self):
        for sig in (signal.SIGINT, signal.SIGKILL):
            with self.subTest(sig=sig.name):
                with self.machine_taken():
                    start = self.begin("one", "start", "1")
                    time.sleep(1.5)
                    self.assertIsNone(start.poll())
                    os.killpg(start.pid, sig)
                    time.sleep(0.5)
                time.sleep(1.5)
                self.assertFalse((self.dir / "qemu-pid").exists(), "emulator started for a dead start")
                self.assert_all_free(f"{sig.name} in the queue")

    def test_stop_cancels_a_start_that_still_waits(self):
        for owner in (None, "two"):  # of the emulator lock meanwhile
            with self.subTest(owner=owner):
                if owner:
                    self.assertEqual(0, self.call(owner, "acquire")[0])
                with self.machine_taken():
                    start = self.begin("one", "start", "1")
                    self.until("start is in the queue", lambda: self.queued() == 1)
                    code, out = self.mic("stop", "1")
                    self.assertEqual((0, True, 0), (code, "STOPPED 1" in out, self.queued()), out)
                    self.assertIsNotNone(start.poll())
                time.sleep(1)
                self.assertFalse((self.dir / "qemu-pid").exists(), "emulator started after stop")
                self.assertEqual(bool(owner), self.lock.exists())
        self.assertEqual([], list(self.dir.glob("evidence/sessions/one/emulator-start*")))

    def test_stop_leaves_the_start_of_another_session_in_the_queue(self):
        with self.machine_taken():
            start = self.begin("two", "start", "1")
            self.until("start is in the queue", lambda: self.queued() == 1)
            self.assertEqual(0, self.mic("stop", "1")[0])
            self.assertEqual((None, 1), (start.poll(), self.queued()))
        self.assertEqual(0, start.wait(timeout=20))

    def test_stop_never_ends_a_session_that_starts_meanwhile(self):
        """The next session appears when stop first reads who holds the instance, or right after stop
        has checked the owner (our session, just ending, had already removed its state files)."""
        state = self.dir / "emulator-mic/1"
        state.mkdir(parents=True)
        # Is the emulator lock ours when stop begins? Is the next session one of the same checkout?
        for ours, late, same in ((True, False, False), (False, False, False), (True, True, False), (True, True, True)):
            with self.subTest(ours=ours, late=late, same=same):
                for file in (*state.iterdir(), self.dir / "looks"):
                    file.unlink(missing_ok=True)
                shutil.rmtree(self.lock, ignore_errors=True)
                if ours:
                    self.assertEqual(0, self.call("one", "acquire")[0])
                strangers = {file: subprocess.Popen(["bash", "-c", f"exec -a '{name}' sleep 60"])
                             for file, name in (("holder", "emulator-mic.sh session"), ("loopback", "pw-loopback"))}
                for stranger in strangers.values():
                    self.addCleanup(stranger.wait)
                    self.addCleanup(stranger.kill)
                pids = "; ".join(f'echo {s.pid} > "{state}/{file}.pid"' for file, s in strangers.items())
                appears = f'mkdir -p "$D/.emulator-lock"; echo token=next > "$D/.emulator-lock/owner"; {pids}'
                if same:
                    appears += '; echo next > "$D/evidence/sessions/one/token.emulator"'
                self.tool("jdk/bin/cat", "exec /bin/cat \"$@\"" if late else f'''if [[ "$*" = */holder.pid ]]; then {appears}; fi
exec /bin/cat "$@"''')
                # The second look at the owner is the check.
                self.tool("jdk/bin/sed", f'''/bin/sed "$@"; rc=$?
if [ {int(late)} = 1 ] && [[ "$*" = *.emulator-lock/owner ]]; then
  echo x >> "$D/looks"; if [ $(wc -l < "$D/looks") = 2 ]; then {appears}; fi
fi
exit $rc''')
                code, out = self.mic("stop", "1")
                self.assertEqual([None, None], [s.poll() for s in strangers.values()], f"the next session was ended: {out}")
                if late:
                    self.assertTrue(self.lock.exists(), f"the lock of the next session was released: {out}")
                    self.assertEqual((0, "token=next\n", True), (code, (self.lock / "owner").read_text(), (state / "holder.pid").exists()), out)
                else:
                    self.assertEqual((1, True), (code, "belongs to another session" in out), out)

    def test_a_failed_start_gives_both_back(self):
        self.tool("sdk/platform-tools/adb", 'case "$*" in *getprop*) flock -n "$D/machine.lock" true || touch "$D/was_held"; echo 0 ;; '
                                            '*"emu kill"*) kill $(cat "$D/qemu-pid") ;; esac')
        code, out = self.mic("start", "1", DICTUS_EMU_BOOT_TIMEOUT="2")
        self.assertEqual((1, True), (code, "no boot_completed" in out), out)
        self.assertTrue((self.dir / "was_held").exists(), "machine lock not held during the boot")
        self.assertEqual((True, False), (self.machine_free(), self.lock.exists()), out)

    def test_a_lock_that_cannot_be_written_ends_start_at_once(self):
        (self.dir / "evidence/sessions/one/token.emulator").mkdir(parents=True)  # a folder where the file goes
        code, out = self.mic("start", "1", seconds=10)
        self.assertEqual((1, 1), (code, out.count("LOCK ERROR")), out)
        self.assertEqual((True, False), (self.machine_free(), self.lock.exists()), out)

    def test_machine_lock_first_then_emulator_lock(self):
        self.tool("jdk/bin/mkdir", '[ "$*" != "$D/.emulator-lock" ] || { flock -n "$D/machine.lock" true && echo free || echo held; } >> "$D/order"\n'
                                   'exec /bin/mkdir "$@"')
        with self.machine_taken():
            start = self.begin("one", "start", "1")
            time.sleep(2)
            self.assertEqual((None, False), (start.poll(), self.lock.exists()), "emulator lock taken before the machine lock")
        out = start.communicate(timeout=20)[0]
        self.assertEqual(0, start.returncode, out)
        self.assertEqual("held\n", (self.dir / "order").read_text())
        self.assertRegex(out, r"held by flock \(pid \d+, in /\S+, since at least 20\S+ \d+:\d+, when that process started")

    def queued(self):
        """How many wait for the machine lock, in the kernel's list."""
        inode = os.stat(self.machine).st_ino if self.machine.exists() else 0
        return sum("-> FLOCK" in line and f":{inode} " in line for line in Path("/proc/locks").read_text().splitlines())

    def test_an_idle_daemon_does_not_send_start_away(self):
        (self.dir / "daemon").write_text("123 java\n")
        code, out = self.mic("start", "1", DICTUS_EMU_WAIT_MIN="0")
        self.assertEqual((0, True, False), (code, "123 java (Gradle daemon)" in out, "FULL COMMAND LINE" in out), out)

    def test_waits_for_the_emulator_lock_without_the_machine_lock(self):
        self.assertEqual(0, self.call("two", "acquire")[0])
        start = self.begin("one", "start", "1")
        time.sleep(5)
        self.assertEqual((None, True), (start.poll(), self.machine_free()))
        self.assertEqual(0, self.call("two", "release")[0])
        out = start.communicate(timeout=20)[0]
        self.assertEqual((0, True), (start.returncode, "session=two" in out), out)

    def test_a_start_that_gives_up_names_its_setting(self):
        with self.machine_taken():
            by_lock = self.mic("start", "1", DICTUS_EMU_WAIT_MIN="0")
        (self.dir / "qemu").write_text("123 qemu-system-x86\n")
        by_emulator = self.mic("start", "1", DICTUS_EMU_WAIT_MIN="0")
        for code, out in (by_lock, by_emulator):
            self.assertEqual((1, True), (code, "after 0 min, no emulator started. Try again later, or raise DICTUS_EMU_WAIT_MIN" in out), out)
        self.assertFalse((self.dir / "qemu-pid").exists(), "emulator started")
        self.assert_all_free("a start that gave up")

    def test_no_retry_after_the_limit(self):
        """The foreign emulator that sent start away is gone at the next look, but the time is over."""
        pgrep = self.dir / "jdk/bin/pgrep"
        pgrep.write_text(pgrep.read_text().replace('cat "$D/qemu" 2>/dev/null', 'cat "$D/qemu" 2>/dev/null; rm -f "$D/qemu"'))
        (self.dir / "qemu").write_text("123 qemu-system-x86\n")
        code, out = self.mic("start", "1", DICTUS_EMU_WAIT_MIN="0")
        self.assertEqual((1, True, True), (code, "123 qemu-system-x86" in out, "raise DICTUS_EMU_WAIT_MIN" in out), out)
        self.assertFalse((self.dir / "qemu-pid").exists(), "emulator started after the limit")
        self.assert_all_free("a start that gave up")

    def test_play_checks_the_owner_again_right_before_the_sound(self):
        self.assertEqual(0, self.call("one", "acquire")[0])
        (self.dir / "clip.wav").touch()
        # The next session takes over while play looks for the virtual mic.
        self.tool("jdk/bin/pw-cli", 'echo token=next > "$D/.emulator-lock/owner"; echo \'node.name = "dictus_feed_1"\'')
        self.tool("jdk/bin/pw-play", 'touch "$D/played"')
        code, out = self.mic("play", str(self.dir / "clip.wav"), "1")
        self.assertEqual((1, False), (code, (self.dir / "played").exists()), out)

    def test_a_foreign_emulator_sends_start_away_and_back_to_the_queue(self):
        (self.dir / "qemu").write_text("123 qemu-system-x86\n")
        start = self.begin("one", "start", "1")
        time.sleep(3)
        self.assertEqual((None, True, 0), (start.poll(), self.machine_free(), self.queued()), "gives the lock back and looks")
        with self.machine_taken():
            self.until("start queues behind who took the lock", lambda: self.queued() == 1, 8)
            (self.dir / "qemu").unlink()
        out = start.communicate(timeout=20)[0]
        self.assertEqual((0, True), (start.returncode, "123 qemu-system-x86" in out), out)

    def test_never_more_than_one_place_in_the_queue(self):
        (self.dir / "qemu").write_text("123 qemu-system-x86\n")
        start = self.begin("one", "start", "1")
        for _ in range(3):
            self.until("start is out of the queue", lambda: self.machine_free() and self.queued() == 0)
            with self.machine_taken():
                self.until("start is in the queue", lambda: self.queued() > 0, 8)
                seen = {(time.sleep(0.1), self.queued())[1] for _ in range(25)}
                self.assertEqual({1}, seen)
        self.assertIsNone(start.poll())
        (self.dir / "qemu").unlink()
        self.assertEqual(0, start.wait(timeout=20))

    def test_start_under_the_machine_lock_is_refused(self):
        for wrapper in ([str(HEAVY_SH)], ["flock", str(self.machine)], ["flock", "-o", str(self.machine)]):
            with self.subTest(wrapper=wrapper):
                process = self.wrapped(wrapper, MIC_SH, "start", "1")
                out = process.communicate(timeout=10)[0]
                self.assertEqual((1, True, False), (process.returncode, "takes the machine lock itself" in out, self.lock.exists()), out)

    def test_two_sessions_take_turns(self):
        waiting = {name: self.begin(name, "start", "1") for name in ("one", "two")}
        for turn in (1, 2):
            self.until(f"a session is up in turn {turn}", lambda: any(p.poll() is not None for p in waiting.values()), 90)
            first = next(name for name, process in waiting.items() if process.poll() is not None)
            out = waiting.pop(first).communicate()[0]
            self.assertIn("SERIAL emulator-5554", out)
            self.assertIn(f"session={first}", (self.lock / "owner").read_text())
            self.fresh_nodes()
            stop = self.begin(first, "stop", "1")
            out = stop.communicate(timeout=30)[0]
            self.assertEqual(0, stop.returncode, out)
        self.assert_all_free("both turns")

    def test_start_again_other_instance_and_forced_stop(self):
        self.assertEqual(0, self.mic("start", "2")[0])
        code, out = self.mic("start", "2", seconds=10)
        self.assertEqual((0, True, False), (code, "already running" in out, self.machine_free()), out)
        self.assertEqual((1, False), (self.begin("two", "stop", "2").wait(timeout=10), self.machine_free()))
        self.assertEqual(0, self.begin("two", "stop", "2", "--force").wait(timeout=30))
        self.assert_all_free("stop --force")


class SyncBeforeStop(MachineFakes):
    """stop has Android write its files to disk before it ends the emulator."""

    WARNING = "warn: 'adb shell sync' failed or took more than 10 s"

    def setUp(self):
        super().setUp()
        self.sync_is("true")

    def sync_is(self, body):
        """What the fake adb does for `shell sync`. It notes each sync and each kill, with the emulator it finds."""
        self.tool("sdk/platform-tools/adb", """case "$*" in *"shell sync"|*"emu kill")
  kill -0 $(cat "$D/qemu-pid") 2>/dev/null && state=up || state=down; echo "$* $state" >> "$D/asked" ;;
esac
case "$*" in *"shell sync") """ + body + " ;; esac\n" + self.ANSWERS)

    def asked(self):
        asked = self.dir / "asked"
        return asked.read_text().splitlines() if asked.exists() else []

    SYNC, KILL = "-s emulator-5554 shell sync up", "-s emulator-5554 emu kill up"

    def test_sync_then_kill_and_no_second_sync(self):
        self.assertEqual(0, self.mic("start", "1")[0])
        code, out = self.mic("stop", "1")
        self.assertEqual((0, [self.SYNC, self.KILL], False), (code, self.asked(), "warn:" in out), out)
        self.assert_all_free("stop")
        code, out = self.mic("stop", "1")
        self.assertEqual((0, 2, True), (code, len(self.asked()), "STOPPED 1" in out), out)

    def test_a_failed_sync_warns_once_and_stop_goes_on(self):
        self.sync_is("exit 1")
        # --force: the warning also reaches a stop from another checkout.
        for session, force in (("one", []), ("two", ["--force"])):
            with self.subTest(session=session):
                self.fresh_nodes()
                (self.dir / "asked").unlink(missing_ok=True)
                self.assertEqual(0, self.mic("start", "1")[0])
                stop = self.begin(session, "stop", "1", *force)
                out = stop.communicate(timeout=30)[0]
                self.assertEqual((0, [self.SYNC, self.KILL], 1), (stop.returncode, self.asked(), out.count(self.WARNING)), out)
                self.assert_all_free("a failed sync")
                self.assertNotIn("warn:", self.mic("stop", "1")[1])
                self.assertEqual([], list((self.dir / "emulator-mic/1").glob("unsynced*")))

    def test_a_blocked_sync_is_given_up_after_ten_seconds(self):
        self.sync_is("exec sleep 60")
        self.assertEqual(0, self.mic("start", "1")[0])
        begun = time.monotonic()
        code, out = self.mic("stop", "1", seconds=40)
        took = time.monotonic() - begun
        self.assertEqual((0, [self.SYNC, self.KILL], 1), (code, self.asked(), out.count(self.WARNING)), out)
        self.assertTrue(10 <= took < 20, f"stop took {took:.1f} s")
        self.assert_all_free("a blocked sync")

    def test_no_sync_without_an_emulator_or_for_that_of_another_session(self):
        self.assertEqual(0, self.mic("stop", "1")[0])
        self.assertEqual(0, self.begin("two", "start", "1").wait(timeout=25))
        code, out = self.mic("stop", "1")
        self.assertEqual((1, True, []), (code, self.emulator_runs(), self.asked()), out)
        os.kill(int((self.dir / "qemu-pid").read_text()), signal.SIGKILL)
        self.assert_all_free("a crash")
        self.assertEqual(0, self.begin("two", "stop", "1").wait(timeout=25))
        self.assertEqual([], self.asked())

    def test_the_time_limit_syncs_too_and_the_next_command_repeats_the_warning(self):
        self.tool("jdk/bin/timeout", '[ "$2" != tail ] || { shift; set -- 2 "$@"; }\nexec /usr/bin/timeout "$@"')
        for body, warnings in (("true", 0), ("exit 1", 1)):
            with self.subTest(sync=body):
                self.sync_is(body)
                self.fresh_nodes()
                (self.dir / "asked").unlink(missing_ok=True)
                self.assertEqual(0, self.mic("start", "1")[0])
                self.assert_all_free("the limit")
                self.assertEqual([self.SYNC, self.KILL], self.asked())
                out = self.mic("status")[1]
                self.assertEqual((True, warnings), ("limit of 30 min reached" in out, out.count(self.WARNING)), out)


class SessionLimit(MachineFakes):
    """The longest session. The fake timeout notes the limit in seconds and its pid, and makes it short."""

    def setUp(self):
        super().setUp()
        self.tool("jdk/bin/timeout", """if [ "$2" = tail ]; then
  echo "$1" > "$D/limit"; echo $$ > "$D/clock-pid"; shift; exec /usr/bin/timeout "$(cat "$D/short" 2>/dev/null || echo 60)" "$@"
fi
exec /usr/bin/timeout "$@\"""")

    def killed(self, *pids):
        for pid in pids:
            os.kill(int(pid), signal.SIGKILL)

    def test_at_the_limit_all_is_given_back_in_order_and_the_next_command_says_so(self):
        (self.dir / "short").write_text("3")
        stranger = subprocess.Popen(["bash", "-c", "exec -a qemu-system-stranger sleep 60"], start_new_session=True)
        self.addCleanup(stranger.wait)
        self.addCleanup(stranger.kill)
        self.tool("jdk/bin/rmdir", """if [ "$*" = "$D/.emulator-lock" ]; then
  for pid in $(cat "$D/pids"); do kill -0 $pid 2>/dev/null && echo "$pid still runs"; done >> "$D/order"
  { flock -n "$D/machine.lock" true && echo "machine free" || echo "machine held"; } >> "$D/order"
fi
exec /bin/rmdir "$@\"""")
        code, out = self.mic("start", "1")
        self.assertEqual((0, True), (code, "session limit: 30 min, until " in out), out)
        self.assertIn(int((self.dir / "limit").read_text()), range(1770, 1801))
        self.assert_all_free("the limit")
        self.assertEqual("machine held\n", (self.dir / "order").read_text(), "emulator and mic first, then the emulator lock, then the machine")
        self.assertIsNone(stranger.poll(), "another emulator was stopped")
        why = "session ended after 0 min: limit of 30 min reached"
        self.assertIn(why, (self.dir / "emulator-mic/1/session.log").read_text())
        clip = self.dir / "clip.wav"
        clip.touch()
        for command in (["install", "1"], ["play", str(clip), "1"], ["status"], ["stop", "1"]):
            code, out = self.mic(*command)
            self.assertIn(why, out, command)
        (self.dir / "short").unlink()
        self.fresh_nodes()
        self.assertEqual(0, self.mic("start", "1")[0])
        self.assertNotIn("session ended", self.mic("status")[1])

    def test_the_limit_cannot_be_turned_off(self):
        for value in ("0", "121", "9999", "-1", "off", "030", ""):
            with self.subTest(value=value):
                code, out = self.mic("start", "1", DICTUS_EMU_MAX_MIN=value, seconds=10)
                if value == "":  # as if unset
                    self.assertEqual((0, True), (code, "session limit: 30 min" in out), out)
                    self.assertEqual(0, self.mic("stop", "1")[0])
                else:
                    self.assertEqual((1, True, False), (code, "must be 1..120" in out, (self.dir / "qemu-pid").exists()), out)

    def test_a_kill_of_what_watches_the_time_ends_the_session(self):
        self.assertEqual(0, self.mic("start", "1")[0])
        self.killed((self.dir / "clock-pid").read_text())
        self.assert_all_free("SIGKILL of the clock")
        self.assertIn("the process that watches its time was killed", self.mic("status")[1])

    def test_a_kill_of_the_session_and_the_emulator_together_frees_the_machine(self):
        self.assertEqual(0, self.mic("start", "1")[0])
        self.killed(self.session_pid(), (self.dir / "qemu-pid").read_text())
        self.until("machine lock free", self.machine_free)
        self.assertEqual(0, self.mic("stop", "1")[0])
        self.assertFalse(self.lock.exists())

    def test_the_end_of_the_shell_that_ran_start_stops_nothing(self):
        shell = self.begin("one", "-c", 'bash "$@"; echo UP; sleep 60', "_", str(MIC_SH), "start", "1", script="--norc")
        for line in shell.stdout:
            if line == "UP\n":
                break
        os.killpg(shell.pid, signal.SIGKILL)
        shell.wait()
        time.sleep(3)
        self.assertEqual((True, False), (self.emulator_runs(), self.machine_free()))
        self.assertEqual(0, self.mic("stop", "1")[0])
        self.assert_all_free("stop")

    def test_a_crash_is_named_and_the_emulator_of_the_next_session_is_left_alone(self):
        self.assertEqual(0, self.mic("start", "1")[0])
        self.killed((self.dir / "qemu-pid").read_text())
        self.assert_all_free("a crash")
        self.fresh_nodes()
        other = self.begin("two", "start", "1")
        out = other.communicate(timeout=25)[0]
        self.assertEqual(0, other.returncode, out)
        code, out = self.mic("install", "1")
        self.assertEqual((1, True, True), (code, "session ended after 0 min: the emulator ended by itself" in out, "session=two" in out), out)
        self.assertEqual(1, self.mic("stop", "1")[0])
        self.assertTrue(self.emulator_runs())
        self.assertEqual(0, self.begin("two", "stop", "1").wait(timeout=30))


class Builds(EmulatorFakes):
    """emulator-mic.sh build and launch.sh in a repository of their own, with a fake gradlew."""

    LOOK = '{ flock -n "$D/machine.lock" true && echo "%s free" || echo "%s held"; } >> "$D/seen"'

    def setUp(self):
        super().setUp()
        self.repo = self.dir / "repo"
        shutil.copytree(HELPERS, self.repo / "helpers")
        (self.repo / "scripts").mkdir()
        shutil.copy(HEAVY_SH, self.repo / "scripts/heavy.sh")
        git = ["git", "-C", self.repo, "-c", "user.name=t", "-c", "user.email=t@example.com"]
        subprocess.run([*git, "init", "-q"], check=True)
        subprocess.run([*git, "commit", "-q", "--allow-empty", "-m", "t"], check=True)
        self.tool("repo/gradlew", self.LOOK.replace("%s", "$1"))
        self.tool("repo/tools/init-submodules.sh", "true")

    def seen(self):
        return (self.dir / "seen").read_text().splitlines()

    def test_build_takes_the_lock_bare_or_wrapped(self):
        for wrapper in ([], [str(HEAVY_SH)]):
            with self.subTest(wrapper=wrapper):
                (self.dir / "seen").unlink(missing_ok=True)
                process = self.wrapped(wrapper, self.repo / "helpers/emulator-mic.sh", "build")
                out = process.communicate(timeout=10)[0]
                self.assertEqual((0, ["assembleLibreDebug held", "--stop held"]), (process.returncode, self.seen()), out)
                self.assertTrue(self.machine_free())

    def test_a_failed_build_still_fails(self):
        self.tool("repo/gradlew", '[ "$1" = --stop ]')
        process = self.begin("one", "build", script=self.repo / "helpers/emulator-mic.sh")
        out = process.communicate(timeout=10)[0]
        self.assertEqual((1, False), (process.returncode, "BUILT" in out), out)

    def test_launch_gives_the_lock_back_before_the_install(self):
        self.tool("sdk/platform-tools/adb", 'case "$*" in *" install "*) ' + self.LOOK.replace("%s", "install") + "; exit 1 ;; esac")
        apk = self.repo / "app/build/outputs/apk/libre/debug/app-libre-debug.apk"
        apk.parent.mkdir(parents=True)
        apk.touch()
        self.assertEqual(0, self.call("one", "acquire", DICTUS_LOCK_NAME="pixel")[0])
        launch = self.begin("one", script=self.repo / "helpers/launch.sh", DICTUS_LOCK_NAME="pixel")
        out = launch.communicate(timeout=15)[0]
        self.assertEqual(["assembleLibreDebug held", "install free"], self.seen(), out)


if __name__ == "__main__":
    unittest.main()
