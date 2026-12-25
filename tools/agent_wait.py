#!/usr/bin/env python3
"""Wait for one event and return as soon as it happens, instead of a sleep loop.

  python3 -I tools/agent_wait.py log <file> <regex> [--fail <regex>] [--partial] [--pid <pid>]
  python3 -I tools/agent_wait.py boot [--serial emulator-5554] [--pid <emulator pid>]
  python3 -I tools/agent_wait.py ci [<commit>] [--workflow CI] [--every 120]
  python3 -I tools/agent_wait.py lock <lock folder or flock file>

Exit codes:
  0  it happened
  1  it ended badly: the --fail pattern showed up, or a CI run ended with anything but
     "success" (failure, cancelled, skipped, neutral...)
  2  wrong usage
  3  the watched process (--pid) is dead and the event had not happened
  4  time limit (--timeout, default 1800 s); a request to adb or gh is cut short by it too
  5  cannot watch: not a regular file, adb or gh missing, gh not signed in, no CI run for this commit

log   A line written before the call counts. The first matching line decides, --fail included.
      Only whole lines count, and the last fragment once --pid is dead. For a prompt that never
      ends its line, --partial also accepts an unfinished line that did not grow for one look.
lock  Says that it is free, does not take it. To take one: scripts that own the lock do it
      (helpers/lock.sh acquire, flock), as another session may be quicker than you.
ci    Watches the runs of that exact commit (default HEAD), never "the latest run". All of them
      must succeed, except a cancelled one that a newer run replaced. One request
      per 120 s (--every), as all agents share one API quota; an unchanged answer costs none of
      it (ETag). Waits, instead of failing, when the quota is used up.
"""
import argparse
import json
import math
import os
import re
import signal
import stat
import subprocess
import sys
import time

DONE, FAILED, DEAD, TIMEOUT, CANNOT = 0, 1, 3, 4, 5
CI_LOOK = 1  # how often "ci" checks --pid and the time; requests are --every apart
CI_APPEAR = 300  # a run shows up seconds after a push; none at all means a conflict or a path filter


class Finished(Exception):
    def __init__(self, code, message):
        super().__init__(message)
        self.code = code


def alive(pid):
    try:
        with open(f"/proc/{pid}/stat") as line:
            return line.read().rsplit(")", 1)[1].split()[0] not in "ZX"
    except FileNotFoundError:
        if os.path.isdir("/proc/self"):
            return False
    try:
        os.kill(pid, 0)
        return True
    except ProcessLookupError:
        return False
    except PermissionError:
        return True


def wait(look, poll, args):
    """Call look(last, seconds left) until it returns a message. A dead process gets one last
    look: it may have written the awaited line, or released the lock, just before it ended."""
    deadline = time.monotonic() + args.timeout
    while True:
        dead = args.pid is not None and not alive(args.pid)
        # Never 0, which some calls take for "no limit".
        message = look(dead, max(deadline - time.monotonic(), 0.01))
        if message is not None:
            raise Finished(DONE, message)
        if dead:
            raise Finished(DEAD, f"process {args.pid} is dead, it had not happened")
        left = deadline - time.monotonic()
        if left <= 0:
            raise Finished(TIMEOUT, f"not after {args.timeout:g} s")
        time.sleep(min(poll, left))


class Log:
    def __init__(self, path, ok, fail, partial):
        self.path, self.ok, self.fail, self.partial = path, ok, fail, partial
        self.file, self.rest = None, b""

    def judge(self, line):
        """The message if the line matches, else None: a blank line can match too."""
        text = line.decode("utf-8", "replace").rstrip("\r\n")
        if self.fail and self.fail.search(text):
            raise Finished(FAILED, f"failure line: {text[:300]}")
        return f"found: {text[:300]}" if self.ok.search(text) else None

    def open(self):
        # Without O_NONBLOCK, opening a pipe waits for a writer, for ever.
        file = open(os.open(self.path, os.O_RDONLY | os.O_NONBLOCK), "rb")
        if not stat.S_ISREG(os.fstat(file.fileno()).st_mode):
            raise Finished(CANNOT, f"{self.path} is not a regular file")
        return file

    def look(self, last, _left):
        try:
            return self.read(last)
        except FileNotFoundError:
            return None
        except OSError as error:
            raise Finished(CANNOT, str(error))

    def read(self, last):
        now = os.stat(self.path)
        if self.file:
            mine = os.fstat(self.file.fileno())
            if (mine.st_dev, mine.st_ino) != (now.st_dev, now.st_ino) or now.st_size < self.file.tell():
                self.file.close()  # replaced or emptied: read the new content from its start
                self.file, self.rest = None, b""
        if not self.file:
            self.file = self.open()
        # Up to the size seen now: a writer that never pauses must not keep us here.
        new = self.file.read(max(os.fstat(self.file.fileno()).st_size - self.file.tell(), 0))
        *lines, self.rest = (self.rest + new).split(b"\n")
        for line in lines:
            found = self.judge(line)
            if found is not None:
                return found
        if self.rest and (last or (self.partial and not new)):
            return self.judge(self.rest)
        return None


def lock_free(path):
    """A lock folder (mkdir) is free when it is gone. A flock file is free when the kernel lists no
    lock on it: reading that list disturbs nobody, a test `flock -n` could make another one fail."""
    try:
        found = os.stat(path)
    except FileNotFoundError:
        return True
    if os.path.isdir(path):
        return False
    where = f"{os.major(found.st_dev):02x}:{os.minor(found.st_dev):02x}:{found.st_ino}"
    try:
        with open("/proc/locks") as locks:
            return not any(f" {where} " in line and " FLOCK " in line for line in locks)
    except FileNotFoundError:
        raise Finished(CANNOT, "no /proc/locks here: only a lock folder can be watched")


def booted(serial, left):
    try:
        answer = subprocess.run(["adb", "-s", serial, "shell", "getprop", "sys.boot_completed"],
                                capture_output=True, text=True, timeout=min(10, left), stdin=subprocess.DEVNULL)
    except FileNotFoundError:
        raise Finished(CANNOT, "adb is not in PATH")
    except subprocess.TimeoutExpired:
        return None
    return f"{serial} has booted" if answer.returncode == 0 and answer.stdout.strip() == "1" else None


class Ci:
    def __init__(self, sha, workflow, repo, every):
        self.sha, self.workflow, self.every = sha, workflow, every
        self.url = f"repos/{repo}/actions/runs?head_sha={sha}&per_page=100"
        self.etag, self.runs, self.resume, self.next, self.start = "", [], 0, 0, time.monotonic()

    def fetch(self, left):
        command = ["gh", "api", "-i", self.url]
        if self.etag:
            command += ["-H", f"If-None-Match: {self.etag}"]
        try:
            answer = subprocess.run(command, capture_output=True, text=True, timeout=min(60, left), stdin=subprocess.DEVNULL)
        except FileNotFoundError:
            raise Finished(CANNOT, "gh is not in PATH")
        except subprocess.TimeoutExpired:
            return
        head, _, body = answer.stdout.replace("\r\n", "\n").partition("\n\n")
        status = re.match(r"HTTP/\S+ (\d+)", head)
        headers = {k.lower(): v.strip() for k, _, v in (h.partition(":") for h in head.split("\n")[1:])}
        code = int(status[1]) if status else 0
        if code == 200:
            self.etag, self.runs = headers.get("etag", ""), json.loads(body)["workflow_runs"]
        elif code in (403, 429) and "rate limit" in body:
            pause = float(headers.get("retry-after") or float(headers.get("x-ratelimit-reset", 0)) - time.time())
            pause = max(pause, 60)
            self.resume = self.start = time.monotonic() + pause
            print(f"API quota used up, asking again in {pause:.0f} s", flush=True)
        elif code in (401, 403, 404) or "gh auth login" in answer.stderr:
            raise Finished(CANNOT, f"GitHub refused ({code or 'not signed in'})")
        # 304: unchanged. Anything else (5xx, network): ask again at the next turn.

    def look(self, last, left):
        now = time.monotonic()
        if now < self.resume or (now < self.next and not last):
            return None
        self.next = now + self.every
        self.fetch(left)
        # Every run counts: a commit has one for its push and one for each pull request, and nothing
        # in a run says which pull request. Only a cancelled one that a newer run replaced is left out.
        runs, events = [], set()
        for run in self.runs:  # newest first
            if run["head_sha"] == self.sha and run["name"] == self.workflow:
                if run["conclusion"] != "cancelled" or run["event"] not in events:
                    runs.append(run)
                events.add(run["event"])
        if not runs:
            if time.monotonic() - self.start > CI_APPEAR:
                raise Finished(CANNOT, f"no {self.workflow} run for {self.sha[:8]} (conflict with the base branch?)")
            return None
        if any(run["status"] != "completed" for run in runs):
            return None
        result = "; ".join(f"{r['name']} ({r['event']}) {r['conclusion']} {r['html_url']}" for r in runs)
        if any(run["conclusion"] != "success" for run in runs):
            raise Finished(FAILED, result)
        return result


def full_sha(commit):
    if re.fullmatch(r"[0-9a-f]{40}", commit):
        return commit
    answer = subprocess.run(["git", "rev-parse", "--verify", "--quiet", commit + "^{commit}"], capture_output=True, text=True)
    return answer.stdout.strip()


def regex(text):
    try:
        return re.compile(text)
    except re.error as error:
        raise argparse.ArgumentTypeError(f"bad pattern: {error}")


def seconds(text):
    value = float(text)
    if not math.isfinite(value) or value <= 0:
        raise argparse.ArgumentTypeError("a finite number of seconds above 0 is needed")
    return value


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    common = argparse.ArgumentParser(add_help=False)
    common.add_argument("--timeout", type=seconds, default=1800, help="seconds, default 1800")
    common.add_argument("--pid", type=int, help="stop waiting when this process is dead")
    kinds = parser.add_subparsers(dest="kind", required=True)
    log = kinds.add_parser("log", parents=[common])
    log.add_argument("file")
    log.add_argument("regex", type=regex)
    log.add_argument("--fail", type=regex)
    log.add_argument("--partial", action="store_true", help="accept an unfinished line, such as a prompt")
    boot = kinds.add_parser("boot", parents=[common])
    boot.add_argument("--serial", default="emulator-5554")
    ci = kinds.add_parser("ci", parents=[common])
    ci.add_argument("commit", nargs="?", default="HEAD")
    ci.add_argument("--workflow", default="CI")
    ci.add_argument("--every", type=seconds, default=120, help="seconds between two requests, at least 30")
    ci.add_argument("--repo", default="getdictus/dictus-android")
    kinds.add_parser("lock", parents=[common]).add_argument("path")
    args = parser.parse_args()

    start = time.monotonic()

    def cut(*_):
        raise Finished(TIMEOUT, f"cut short, one look outlasted {args.timeout:g} s")

    try:
        # Backstop for what takes no limit of its own, such as a pattern that explodes on a long line.
        signal.signal(signal.SIGALRM, cut)
        signal.setitimer(signal.ITIMER_REAL, args.timeout + 0.5)
        if args.kind == "log":
            wait(Log(args.file, args.regex, args.fail, args.partial).look, 0.5, args)
        elif args.kind == "boot":
            wait(lambda _, left: booted(args.serial, left), 1, args)
        elif args.kind == "lock":
            wait(lambda *_: f"{args.path} is free" if lock_free(args.path) else None, 0.5, args)
        else:
            sha = full_sha(args.commit)
            if not sha:
                parser.error(f"unknown commit {args.commit}")
            wait(Ci(sha, args.workflow, args.repo, max(args.every, 30)).look, CI_LOOK, args)
    except Finished as end:
        word = {DONE: "OK", FAILED: "FAILED", DEAD: "DEAD", TIMEOUT: "TIMEOUT", CANNOT: "CANNOT WATCH"}[end.code]
        print(f"{word} after {time.monotonic() - start:.0f} s: {end}")
        return end.code


if __name__ == "__main__":
    sys.exit(main())
