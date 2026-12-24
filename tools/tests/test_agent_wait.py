"""python3 -m unittest tools/tests/test_agent_wait.py (about 10 s, no device, no network)."""
import fcntl
import json
import os
import subprocess
import sys
import tempfile
import threading
import time
import unittest
from pathlib import Path

SCRIPT = Path(__file__).parents[1] / "agent_wait.py"
SHA = "a" * 40


class AgentWait(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.dir = Path(folder.name)
        self.log = self.dir / "build.log"

    def run_wait(self, *args, env=None):
        start = time.monotonic()
        done = subprocess.run([sys.executable, "-I", str(SCRIPT), *map(str, args)], capture_output=True, text=True,
                              timeout=30, cwd=self.dir, env={**os.environ, **(env or {})})
        return done.returncode, done.stdout + done.stderr, time.monotonic() - start

    def later(self, delay, action):
        timer = threading.Timer(delay, action)
        timer.start()
        self.addCleanup(timer.join)

    def append(self, text):
        with open(self.log, "a") as log:
            log.write(text)

    def fake(self, name, body):
        """A fake adb or gh, first in PATH."""
        tool = self.dir / name
        tool.write_text(f"#!{sys.executable}\nimport json, os, sys, time\n" + body)
        tool.chmod(0o755)
        return {"PATH": f"{self.dir}:{os.environ['PATH']}"}

    # log
    def test_line_already_there(self):
        self.log.write_text("a\nBUILD SUCCESSFUL\nb\n")
        code, out, took = self.run_wait("log", self.log, "BUILD SUCC")
        self.assertEqual((0, True), (code, took < 1.5), out)

    def test_line_written_later_in_a_file_that_does_not_exist_yet(self):
        self.later(1, lambda: self.log.write_text("BUILD SUCCESSFUL\n"))
        code, out, took = self.run_wait("log", self.log, "BUILD SUCC", "--timeout", 10)
        self.assertEqual((0, True), (code, 1 <= took < 2.5), out)

    def test_line_written_in_two_halves(self):
        self.log.write_text("")
        self.later(0.6, lambda: self.append("BUILD "))
        self.later(1.4, lambda: self.append("FAILED\n"))
        code, out, _ = self.run_wait("log", self.log, "SUCC", "--fail", "BUILD FAILED", "--timeout", 10)
        self.assertEqual(1, code, out)

    def test_prompt_without_a_line_end(self):
        self.log.write_text("ready>")
        self.assertEqual(0, self.run_wait("log", self.log, "ready>", "--timeout", 5)[0])

    def test_first_matching_line_decides(self):
        self.log.write_text("OK\nFAILED\n")
        self.assertEqual(0, self.run_wait("log", self.log, "OK", "--fail", "FAILED")[0])
        self.log.write_text("FAILED\nOK\n")
        self.assertEqual(1, self.run_wait("log", self.log, "OK", "--fail", "FAILED")[0])

    def test_file_emptied_or_replaced(self):
        self.log.write_text("old content, longer than the new one\n")
        self.later(0.8, lambda: self.log.write_text("DONE\n"))
        self.assertEqual(0, self.run_wait("log", self.log, "DONE", "--timeout", 10)[0])

    def test_dead_process(self):
        child = subprocess.Popen(["sleep", "1"])
        self.later(1.5, child.wait)  # until then a zombie, which is dead too
        code, out, took = self.run_wait("log", self.log, "never", "--pid", child.pid, "--timeout", 20)
        self.assertEqual((3, True), (code, took < 3), out)

    def test_last_words_of_a_dead_process_count(self):
        child = subprocess.Popen(["true"])
        child.wait()
        self.log.write_text("DONE")
        self.assertEqual(0, self.run_wait("log", self.log, "DONE", "--pid", child.pid)[0])

    def test_time_limit_and_usage(self):
        code, _, took = self.run_wait("log", self.log, "never", "--timeout", 1)
        self.assertEqual((4, True), (code, took < 2.5))
        self.assertEqual(2, self.run_wait("log", self.log, "(")[0])
        self.assertEqual(2, self.run_wait("nothing")[0])

    # lock
    def test_lock_folder(self):
        lock = self.dir / ".emulator-lock"
        lock.mkdir()
        self.assertEqual(4, self.run_wait("lock", lock, "--timeout", 0.5)[0])
        self.later(1, lock.rmdir)
        code, out, took = self.run_wait("lock", lock, "--timeout", 10)
        self.assertEqual((0, True), (code, took < 2.5), out)

    def test_flock_file(self):
        with open(self.dir / "l.lock", "w") as lock:
            self.assertEqual(0, self.run_wait("lock", lock.name)[0])
            fcntl.flock(lock, fcntl.LOCK_EX)
            self.assertEqual(4, self.run_wait("lock", lock.name, "--timeout", 0.5)[0])
            self.later(1, lambda: fcntl.flock(lock, fcntl.LOCK_UN))
            code, out, took = self.run_wait("lock", lock.name, "--timeout", 10)
            self.assertEqual((0, True), (code, took < 2.5), out)

    # boot
    def test_boot(self):
        env = self.fake("adb", "print(1 if os.path.exists('booted') else '')\n")
        self.later(1, (self.dir / "booted").touch)
        code, out, took = self.run_wait("boot", "--timeout", 10, env=env)
        self.assertEqual((0, True), (code, took < 3.5), out)

    def test_emulator_dies_during_boot(self):
        env = self.fake("adb", "sys.exit(1)\n")
        child = subprocess.Popen(["true"])
        child.wait()
        self.assertEqual(3, self.run_wait("boot", "--pid", child.pid, env=env)[0])

    def test_no_adb(self):
        self.assertEqual(5, self.run_wait("boot", env={"PATH": str(self.dir)})[0])

    # ci
    def gh(self, runs, status="200 OK", body=None):
        body = body or json.dumps({"workflow_runs": runs})
        return self.fake("gh", f"assert 'head_sha={SHA}' in sys.argv[3], sys.argv\n"
                               f"print({f'HTTP/2.0 {status}'!r})\nprint('Etag: x')\nprint()\nprint({body!r})\n")

    @staticmethod
    def ci_run(conclusion, sha=SHA, name="CI", event="pull_request", status="completed"):
        return dict(head_sha=sha, name=name, event=event, status=status, conclusion=conclusion, html_url="url")

    def ci(self, env, *args):
        return self.run_wait("ci", SHA, "--timeout", 1, *args, env=env)[0]

    def test_ci_results(self):
        run = self.ci_run
        self.assertEqual(0, self.ci(self.gh([run("success")])))
        self.assertEqual(1, self.ci(self.gh([run("failure")])))
        self.assertEqual(1, self.ci(self.gh([run("cancelled")])))
        self.assertEqual(4, self.ci(self.gh([run(None, status="in_progress")])))
        self.assertEqual(4, self.ci(self.gh([])), "no run yet")
        self.assertEqual(4, self.ci(self.gh([run("success", sha="b" * 40)])), "another commit's run")
        self.assertEqual(4, self.ci(self.gh([run("success", name="PR labels")])), "another workflow")
        self.assertEqual(4, self.ci(self.gh([run("success"), run(None, event="push", status="queued")])), "both events")
        self.assertEqual(0, self.ci(self.gh([run("success"), run("cancelled")])), "the newest run of an event counts")

    def test_ci_quota_used_up_is_not_a_failure(self):
        env = self.gh([], status="403 Forbidden", body='{"message": "API rate limit exceeded"}')
        code, out, _ = self.run_wait("ci", SHA, "--timeout", 1, env=env)
        self.assertEqual((4, True), (code, "quota" in out), out)

    def test_ci_refused_or_impossible(self):
        self.assertEqual(5, self.ci(self.gh([], status="401 Unauthorized", body="{}")))
        self.assertEqual(5, self.ci({"PATH": str(self.dir / "none")}))
        self.assertEqual(2, self.run_wait("ci", "no-such-commit")[0])


if __name__ == "__main__":
    unittest.main()
