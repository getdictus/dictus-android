#!/usr/bin/env python3
"""Wait for one event and return as soon as it happens, instead of a sleep loop.

  python3 -I tools/agent_wait.py log <file> <regex> [--fail <regex>] [--pid <pid>]
  python3 -I tools/agent_wait.py boot [--serial emulator-5554] [--pid <emulator pid>]
  python3 -I tools/agent_wait.py ci [<commit>] [--workflow CI] [--every 120]
  python3 -I tools/agent_wait.py lock <lock folder or flock file>

Exit codes:
  0  it happened
  1  it ended badly: the --fail pattern showed up, or the CI run did not succeed
  2  wrong usage
  3  the watched process (--pid) is dead and the event had not happened
  4  time limit (--timeout, default 1800 s)
  5  cannot watch: adb or gh missing, gh not signed in, no CI run for this commit

log   A line written before the call counts. The first matching line decides, --fail included.
lock  Says that it is free, does not take it. To take one: scripts that own the lock do it
      (helpers/lock.sh acquire, flock), as another session may be quicker than you.
ci    Watches the runs of that exact commit (default HEAD), never "the latest run". One request
      per 120 s (--every), as all agents share one API quota; an unchanged answer costs none of
      it (ETag). Waits, instead of failing, when the quota is used up.
"""
import argparse
import json
import os
import re
import subprocess
import sys
import time

DONE, FAILED, DEAD, TIMEOUT, CANNOT = 0, 1, 3, 4, 5
CI_APPEAR = 300  # a run shows up seconds after a push; none at all means a conflict or a path filter


class Finished(Exception):
    def __init__(self, code, message):
        super().__init__(message)
        self.code = code


def alive(pid):
    try:
        with open(f"/proc/{pid}/stat") as stat:
            return stat.read().rsplit(")", 1)[1].split()[0] not in "ZX"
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
    """Call look() until it returns a message. A dead process gets one last look: it may have
    written the awaited line, or released the lock, just before it ended."""
    deadline = time.monotonic() + args.timeout
    while True:
        dead = args.pid is not None and not alive(args.pid)
        message = look(dead)
        if message:
            raise Finished(DONE, message)
        if dead:
            raise Finished(DEAD, f"process {args.pid} is dead, it had not happened")
        left = deadline - time.monotonic()
        if left <= 0:
            raise Finished(TIMEOUT, f"not after {args.timeout:g} s")
        time.sleep(min(poll, left))


class Log:
    def __init__(self, path, ok, fail):
        self.path, self.ok, self.fail = path, ok, fail
        self.file, self.rest = None, b""

    def judge(self, line):
        text = line.decode("utf-8", "replace").rstrip("\r\n")
        if self.fail and self.fail.search(text):
            raise Finished(FAILED, f"failure line: {text[:300]}")
        return text[:300] if self.ok.search(text) else None

    def look(self, last):
        try:
            now = os.stat(self.path)
        except FileNotFoundError:
            return None
        if self.file:
            mine = os.fstat(self.file.fileno())
            if (mine.st_dev, mine.st_ino) != (now.st_dev, now.st_ino) or now.st_size < self.file.tell():
                self.file.close()  # replaced or emptied: read the new content from its start
                self.file, self.rest = None, b""
        if not self.file:
            self.file = open(self.path, "rb")
        new = self.file.read()
        *lines, self.rest = (self.rest + new).split(b"\n")
        for line in lines:
            found = self.judge(line)
            if found:
                return f"found: {found}"
        # A line without its end counts once nothing more comes (a prompt, a process that died).
        if self.rest and (last or not new):
            found = self.judge(self.rest)
            return found and f"found: {found}"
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


def booted(serial):
    try:
        answer = subprocess.run(["adb", "-s", serial, "shell", "getprop", "sys.boot_completed"],
                                capture_output=True, text=True, timeout=10, stdin=subprocess.DEVNULL)
    except FileNotFoundError:
        raise Finished(CANNOT, "adb is not in PATH")
    except subprocess.TimeoutExpired:
        return None
    return f"{serial} has booted" if answer.stdout.strip() == "1" else None


class Ci:
    def __init__(self, sha, workflow, repo):
        self.sha, self.workflow = sha, workflow
        self.url = f"repos/{repo}/actions/runs?head_sha={sha}&per_page=100"
        self.etag, self.runs, self.resume, self.start = "", [], 0, time.monotonic()

    def fetch(self):
        command = ["gh", "api", "-i", self.url]
        if self.etag:
            command += ["-H", f"If-None-Match: {self.etag}"]
        try:
            answer = subprocess.run(command, capture_output=True, text=True, timeout=60, stdin=subprocess.DEVNULL)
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

    def look(self, _last):
        if time.monotonic() < self.resume:
            return None
        self.fetch()
        # The newest run per event: a commit has one for its push and one for its pull request.
        runs = {}
        for run in self.runs:
            if run["head_sha"] == self.sha and run["name"] == self.workflow:
                runs.setdefault(run["event"], run)
        if not runs:
            if time.monotonic() - self.start > CI_APPEAR:
                raise Finished(CANNOT, f"no {self.workflow} run for {self.sha[:8]} (conflict with the base branch?)")
            return None
        if any(run["status"] != "completed" for run in runs.values()):
            return None
        result = "; ".join(f"{r['name']} ({e}) {r['conclusion']} {r['html_url']}" for e, r in runs.items())
        if any(run["conclusion"] not in ("success", "skipped", "neutral") for run in runs.values()):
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


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    common = argparse.ArgumentParser(add_help=False)
    common.add_argument("--timeout", type=float, default=1800, help="seconds, default 1800")
    common.add_argument("--pid", type=int, help="stop waiting when this process is dead")
    kinds = parser.add_subparsers(dest="kind", required=True)
    log = kinds.add_parser("log", parents=[common])
    log.add_argument("file")
    log.add_argument("regex", type=regex)
    log.add_argument("--fail", type=regex)
    boot = kinds.add_parser("boot", parents=[common])
    boot.add_argument("--serial", default="emulator-5554")
    ci = kinds.add_parser("ci", parents=[common])
    ci.add_argument("commit", nargs="?", default="HEAD")
    ci.add_argument("--workflow", default="CI")
    ci.add_argument("--every", type=float, default=120, help="seconds between two requests, at least 30")
    ci.add_argument("--repo", default="getdictus/dictus-android")
    kinds.add_parser("lock", parents=[common]).add_argument("path")
    args = parser.parse_args()

    start = time.monotonic()
    try:
        if args.kind == "log":
            wait(Log(args.file, args.regex, args.fail).look, 0.5, args)
        elif args.kind == "boot":
            wait(lambda _: booted(args.serial), 1, args)
        elif args.kind == "lock":
            wait(lambda _: f"{args.path} is free" if lock_free(args.path) else None, 0.5, args)
        else:
            sha = full_sha(args.commit)
            if not sha:
                parser.error(f"unknown commit {args.commit}")
            wait(Ci(sha, args.workflow, args.repo).look, max(args.every, 30), args)
    except Finished as end:
        word = {DONE: "OK", FAILED: "FAILED", DEAD: "DEAD", TIMEOUT: "TIMEOUT", CANNOT: "CANNOT WATCH"}[end.code]
        print(f"{word} after {time.monotonic() - start:.0f} s: {end}")
        return end.code


if __name__ == "__main__":
    sys.exit(main())
