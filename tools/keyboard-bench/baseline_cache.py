#!/usr/bin/env python3
"""
baseline_cache.py -- Keep the develop baseline of a replay, and find it again (run.sh --baseline).

A kept result is one language's rows (texts, taps, commits, keys), never a report: score.py
counts them again each time. It is found by the hash of everything known to change them (state()):
the develop commit and the installed APK, the run, the corpus and the bench by content, the
harness APKs, the device, its screen, locale and settings, and Dictus's own settings, learned
words included. Any difference is another key, so a result that no longer applies is not found.
Dictus's settings are kept as hashes only: they can hold personal words.

Used by run.sh, in this order:
    state --serial S --lang fr --layout fr --bench-dir D --harness H --root R > state.json
    get   --state state.json --out <run dir>       exit 3 when nothing is kept for this state
    keep  --before state.json --after after.json --dir <run dir>

Kept in $DICTUS_BENCH_CACHE, or ~/.cache/dictus-keyboard-bench. Safe to delete at any time.
"""

import argparse
import csv
import datetime
import glob
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile

sys.dont_write_bytecode = True   # a __pycache__ here would make the next build "-dirty"
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import dictus_prefs  # noqa: E402  (python3 -I leaves the script's directory out)

FILES = ("texts.tsv", "taps.tsv", "commits.tsv", "keys.tsv")
BENCH_FILES = ("run.sh", "dictus_prefs.py", "baseline_cache.py")
PROPERTIES = ("ro.build.fingerprint", "ro.boot.qemu.avd_name", "ro.product.model", "ro.product.cpu.abilist",
              "persist.sys.locale", "ro.product.locale")
SETTINGS = ("system font_scale", "system user_rotation", "system accelerometer_rotation", "system system_locales",
            "secure navigation_mode", "secure show_ime_with_hard_keyboard", "secure ui_night_mode",
            "secure spell_checker_enabled", "secure selected_spell_checker", "secure enabled_accessibility_services",
            "global animator_duration_scale", "global transition_animation_scale", "global window_animation_scale")
# What a dictation leaves behind: no key reads it. Any other setting counts, unknown ones included.
IGNORED_PREFS = re.compile(r"last_transcription(_saved_at)?|dictation_tally_(words|audio_seconds)_.*")
# The replay itself teaches Dictus the words it types twice, so this one moves during a good run.
LEARNED = "personal_dictionary"


def sha(data):
    return hashlib.sha256(data).hexdigest()


def file_sha(path):
    with open(path, "rb") as f:
        return sha(f.read())


def shell(serial, *command):
    try:
        out = dictus_prefs.adb(serial, "shell", *command).decode().strip()
    except subprocess.CalledProcessError as e:
        raise SystemExit(f"cannot read the device ({' '.join(command)}): {e.stderr.decode(errors='replace').strip()}")
    if not out:
        raise SystemExit(f"cannot read the device ({' '.join(command)}): no answer")
    return out


def installed_apks(serial):
    paths = [line.removeprefix("package:").strip()
             for line in shell(serial, "pm", "path", dictus_prefs.PACKAGE).splitlines()]
    return sorted(shell(serial, "sha256sum", path).split()[0] for path in paths)


def develop_commit(serial, root):
    """The develop commit the installed APK was built from, by its version name (<tag>-<N>-g<sha>)."""
    dump = shell(serial, "dumpsys", "package", dictus_prefs.PACKAGE)
    version = re.search(r"versionName=(\S+)", dump)
    version = version.group(1) if version else "unknown"
    built_from = re.search(r"g([0-9a-f]{7,40})$", version)
    if built_from:
        commits = subprocess.run(["git", "-C", root, "rev-list", "--first-parent", "origin/develop"],
                                 capture_output=True, text=True, check=True).stdout.split()
        match = [c for c in commits if c.startswith(built_from.group(1))]
        if len(match) == 1:
            return match[0]
    raise SystemExit(f"--baseline is for a clean build of a develop commit, and Dictus {version} is not one "
                     "(or origin/develop is behind: git fetch). Replay a branch without --baseline.")


def canonical(entry):
    """A setting's value, with a string set (Value field 6) in a fixed order: DataStore keeps none."""
    value = next(v for n, v, _ in dictus_prefs.fields(entry) if n == 2)
    parts = []
    for number, v, raw in dictus_prefs.fields(value):
        parts += [b"set"] + sorted(r for _, _, r in dictus_prefs.fields(v)) if number == 6 else [raw]
    return repr(parts).encode()


def preferences(serial):
    data = dictus_prefs.read_prefs(serial)
    if not data:   # run.sh has just written the language: an empty file is a failed read
        raise SystemExit("cannot read the settings of Dictus: empty answer")
    return {name: sha(canonical(entry)) for name, entry, _ in dictus_prefs.entries(data)
            if not IGNORED_PREFS.fullmatch(name)}


def state(args):
    bench = args.bench_dir
    apks = sorted(glob.glob(os.path.join(args.harness, "**", "*.apk"), recursive=True))
    if not apks:
        raise SystemExit(f"no harness APK in {args.harness}")
    shell_state = {name: dictus_prefs.adb(args.serial, "shell", "getprop", name).decode().strip()
                   for name in PROPERTIES}
    for name in SETTINGS:
        shell_state[name] = shell(args.serial, "settings", "get", *name.split())
    for name in ("size", "density"):
        shell_state[f"wm {name}"] = shell(args.serial, "wm", name)
    key = {
        "commit": develop_commit(args.serial, args.root),
        "lang": args.lang,
        "layout": args.layout,
        "sentences": args.sentences,
        "run": file_sha(os.path.join(bench, "runs", f"{args.lang}.tsv")),
        "corpus": file_sha(os.path.join(bench, "corpus", f"{args.lang}.txt")),
        "bench": {name: file_sha(os.path.join(bench, name)) for name in BENCH_FILES},
        "harness": {os.path.basename(path): file_sha(path) for path in apks},
        "apk": installed_apks(args.serial),
        "device": shell_state,
        "preferences": preferences(args.serial),
    }
    boot = shell(args.serial, "cat", "/proc/sys/kernel/random/boot_id")
    print(json.dumps({"key": key, "boot": boot}, indent=1, sort_keys=True))


def cache_dir():
    return os.environ.get("DICTUS_BENCH_CACHE") or os.path.join(
        os.environ.get("XDG_CACHE_HOME") or os.path.expanduser("~/.cache"), "dictus-keyboard-bench")


def entry_dir(key):
    name = f"{key['commit'][:12]}-{key['lang']}-{sha(json.dumps(key, sort_keys=True).encode())[:24]}"
    return os.path.join(cache_dir(), name)


def load(path):
    with open(path, encoding="utf-8") as f:
        return json.load(f)


def flat(value, prefix=""):
    if not isinstance(value, dict):
        return {prefix: value}
    return {k: v for name, child in value.items() for k, v in flat(child, f"{prefix}/{name}".lstrip("/")).items()}


def explain_miss(key):
    """Names (never values) of what changed since the last kept result of this commit and language."""
    entries = []
    for path in glob.glob(os.path.join(cache_dir(), f"{key['commit'][:12]}-{key['lang']}-*", "meta.json")):
        try:
            meta = load(path)
            entries.append((meta["date"], meta["key"]))
        except (OSError, ValueError, KeyError):
            continue
    if not entries:
        return "none for this develop commit and language"
    date, old = max(entries, key=lambda e: e[0])
    a, b = flat(old), flat(key)
    changed = sorted(name for name in a.keys() | b.keys() if a.get(name) != b.get(name))
    return f"the one from {date} does not apply, changed: {', '.join(changed) or 'its files'}"


def get(args):
    now = load(args.state)
    entry = entry_dir(now["key"])
    try:
        meta = load(os.path.join(entry, "meta.json"))
        good = meta["key"] == now["key"] and all(
            file_sha(os.path.join(entry, name)) == meta["files"][name] for name in FILES)
    except (OSError, ValueError, KeyError):
        good = False
    if not good:
        print(f"no kept baseline: {explain_miss(now['key'])}", file=sys.stderr)
        raise SystemExit(3)
    os.makedirs(args.out)
    for name in FILES:
        shutil.copyfile(os.path.join(entry, name), os.path.join(args.out, name))
    print(f"{'same' if meta['boot'] == now['boot'] else 'other'}-boot {meta['date']}")


def read_rows(path):
    with open(path, encoding="utf-8", newline="") as f:
        text = f.read()
    if not text.endswith("\n"):
        raise ValueError(f"{os.path.basename(path)} is cut")
    return list(csv.DictReader(text[:-1].split("\n"), delimiter="\t", quoting=csv.QUOTE_NONE))


def incomplete(directory, run_file, sentences):
    """Why the rows are not a whole replay of the run, or None."""
    with open(run_file, encoding="utf-8") as f:
        wanted = [line.split("\t")[:2] for line in f if line.strip() and not line.startswith("#")][1:]
    if sentences:
        only = {int(s) for s in sentences.split(",")}
        wanted = [w for w in wanted if int(w[0]) in only]
    try:
        rows = {name: read_rows(os.path.join(directory, name)) for name in FILES}
    except (OSError, ValueError) as e:
        return str(e)
    if [[r["sentence"], r["tap"]] for r in rows["taps.tsv"]] != wanted:
        return f"{len(rows['taps.tsv'])} taps, the run has {len(wanted)}"
    if [r["sentence"] for r in rows["texts.tsv"]] != list(dict.fromkeys(s for s, _ in wanted)):
        return "a sentence is missing in texts.tsv"
    if not rows["commits.tsv"] or not rows["keys.tsv"]:
        return "commits.tsv or keys.tsv is empty"
    return None


def keep(args):
    before, after = load(args.before), load(args.after)
    for s in (before, after):
        s["stable"] = {**s["key"], "preferences": {k: v for k, v in s["key"]["preferences"].items() if k != LEARNED}}
    key = before["key"]
    if (before["stable"], before["boot"]) != (after["stable"], after["boot"]):
        a, b = flat(before["stable"]), flat(after["stable"])
        changed = sorted(n for n in a.keys() | b.keys() if a.get(n) != b.get(n)) or ["the device restarted"]
        print(f"baseline not kept, changed during the replay: {', '.join(changed)}", file=sys.stderr)
        return
    reason = incomplete(args.dir, os.path.join(args.bench_dir, "runs", f"{key['lang']}.tsv"), key["sentences"])
    if reason:
        raise SystemExit(f"replay incomplete, not kept: {reason}")
    os.makedirs(cache_dir(), mode=0o700, exist_ok=True)
    entry = entry_dir(key)
    # Written aside, then renamed: a reader or an interrupted copy never sees half a result.
    with tempfile.TemporaryDirectory(prefix=".new-", dir=cache_dir()) as work:
        new = os.path.join(work, "new")
        os.mkdir(new)
        for name in FILES:
            shutil.copyfile(os.path.join(args.dir, name), os.path.join(new, name))
        meta = {"date": datetime.datetime.now().astimezone().isoformat(timespec="seconds"), "key": key,
                "boot": before["boot"], "files": {name: file_sha(os.path.join(new, name)) for name in FILES}}
        with open(os.path.join(new, "meta.json"), "w", encoding="utf-8") as f:
            json.dump(meta, f, indent=1, sort_keys=True)
        if os.path.exists(entry):
            os.rename(entry, os.path.join(work, "old"))
        os.rename(new, entry)
    print(f"baseline kept: {entry}", file=sys.stderr)


def main():
    parser = argparse.ArgumentParser()
    commands = parser.add_subparsers(required=True)
    p = commands.add_parser("state")
    for name in ("--serial", "--lang", "--layout", "--bench-dir", "--harness", "--root"):
        p.add_argument(name, required=True)
    p.add_argument("--sentences", default="")
    p.set_defaults(run=state)
    p = commands.add_parser("get")
    p.add_argument("--state", required=True)
    p.add_argument("--out", required=True)
    p.set_defaults(run=get)
    p = commands.add_parser("keep")
    for name in ("--before", "--after", "--dir", "--bench-dir"):
        p.add_argument(name, required=True)
    p.set_defaults(run=keep)
    args = parser.parse_args()
    args.run(args)


if __name__ == "__main__":
    main()
