"""python3 -m unittest tools/tests/test_device_lock.py (about 10 s). Linux only, no device.

Tests helpers/lock.sh with a lock folder of its own (DICTUS_PROOFS), never the real locks, and a
fake pgrep, so that an emulator running on the machine changes nothing."""
import os
import subprocess
import tempfile
import time
import unittest
from pathlib import Path

LOCK_SH = Path(__file__).parents[2] / ".claude/skills/verify-dictus-android/helpers/lock.sh"


class DeviceLock(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.dir = Path(folder.name)
        self.lock = self.dir / ".emulator-lock"
        tools = self.dir / "jdk/bin"  # env.sh puts $JAVA_HOME/bin first in PATH
        tools.mkdir(parents=True)
        (tools / "pgrep").write_text(f'#!/bin/sh\ncase "$*" in *qemu*) cat "{self.dir}/qemu" 2>/dev/null ;; esac\n')
        (tools / "pgrep").chmod(0o755)

    def start(self, session, *args, **env):
        return subprocess.Popen(["bash", str(LOCK_SH), *args], stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True,
                                env={**os.environ, "DICTUS_PROOFS": str(self.dir), "DICTUS_LOCK_NAME": "emulator",
                                     "DICTUS_VERIFY_SESSION": session, "DICTUS_EVIDENCE_ROOT": str(self.dir / "evidence"),
                                     "JAVA_HOME": str(self.dir / "jdk"), **env})

    def call(self, session, *args, **env):
        process = self.start(session, *args, **env)
        out = process.communicate(timeout=30)[0]
        return process.returncode, out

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
        while waiters:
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


if __name__ == "__main__":
    unittest.main()
