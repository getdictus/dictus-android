"""run.sh --baseline against a fake device: what is reused, what invalidates it, what is never kept.

The real run.sh, dictus_prefs.py, baseline_cache.py and score.py run on a copy of the bench in a
throwaway repository; only `adb` and `sleep` are fake. No emulator, no build.

    python3 -m unittest tools/tests/test_keyboard_bench_baseline.py
"""

import importlib.util
import json
import os
import shutil
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

BENCH = Path(__file__).resolve().parents[1] / "keyboard-bench"
sys.dont_write_bytecode = True
SPEC = importlib.util.spec_from_file_location("dictus_prefs", BENCH / "dictus_prefs.py")
PREFS = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(PREFS)

# The device is a directory: state.json (properties, settings, versions), prefs.pb, base.apk, log.
FAKE_ADB = r'''#!/usr/bin/python3 -IS
import json, os, sys
D = os.environ["FAKE_DEVICE"]
p = lambda *a: os.path.join(D, *a)
state = json.load(open(p("state.json")))
args = sys.argv[3:]                                     # after -s <serial>
open(p("log"), "a").write(" ".join(args) + "\n")
if args[0] == "exec-out":
    if state.get("prefs_unreadable"): sys.exit(0)       # an empty answer, as seen on the emulator
    sys.stdout.buffer.write(open(p("prefs.pb"), "rb").read())
elif args[0] == "exec-in":
    open(p("prefs.pb"), "wb").write(sys.stdin.buffer.read())
elif args[0] == "pull":
    import shutil
    shutil.copytree(p("sdcard"), os.path.join(args[2], os.path.basename(args[1])))
elif args[0] == "shell":
    c = args[1:]
    if c[0] == "getprop": print(state["props"].get(c[1], ""))
    elif c[:2] == ["settings", "get"]:
        print(state["ime"] if c[3] == "default_input_method" else state["settings"].get(c[2] + " " + c[3], "null"))
    elif c[:2] == ["ime", "set"]:
        state["ime"] = c[2]; json.dump(state, open(p("state.json"), "w"))
    elif c[0] == "wm": print(state["wm"][c[1]])
    elif c[0] == "cat": print(state["boot"])
    elif c[0] == "pm": print("package:/data/app/base.apk")
    elif c[0] == "sha256sum": import hashlib; print(hashlib.sha256(open(p("base.apk"), "rb").read()).hexdigest(), c[1])
    elif c[0] == "dumpsys": print("    versionName=" + state["version"])
    elif c[:2] == ["am", "instrument"]:
        import shutil
        fault = state.get("fault")
        if fault == "failed": print("FAILURES!!!"); sys.exit(0)
        lang = c[c.index("lang") + 1]
        only = c[c.index("sentences") + 1].split(",") if "sentences" in c else None
        rows = [l.rstrip("\n").split("\t") for l in open(os.path.join(os.environ["FAKE_RUNS"], lang + ".tsv"))
                if not l.startswith("#")][1:]
        rows = [r for r in rows if only is None or r[0] in only]
        if fault == "partial": rows = rows[:-3]
        shutil.rmtree(p("sdcard"), ignore_errors=True); os.makedirs(p("sdcard"))
        w = lambda n, h, b: open(p("sdcard", n), "w").write("\n".join([h] + b) + "\n")
        w("taps.tsv", "lang\tsentence\ttap\tintended\tresolved\tx\ty\tdown_us\tup_us\tafter\tlate",
          ["\t".join([lang, r[0], r[1], r[2], r[2], "1", "1", "9000", "5000", "x", "0"]) for r in rows])
        w("texts.tsv", "lang\tsentence\tintended\tfinal",
          [lang + "\t" + s + "\tje suis\t" + state["typed"] for s in dict.fromkeys(r[0] for r in rows)])
        w("commits.tsv", "lang\tsentence\tintended\ttyped\tfinal", [lang + "\t0\tje\tje\tje"])
        w("keys.tsv", "key\tx", ["a\t1"])
        if fault == "cut":
            t = open(p("sdcard", "taps.tsv")).read(); open(p("sdcard", "taps.tsv"), "w").write(t[:-1])
        if "prefs_after" in state: shutil.copyfile(p(state["prefs_after"]), p("prefs.pb"))
        if "apk_after" in state: open(p("base.apk"), "w").write(state["apk_after"])
        if fault == "killed": os.kill(os.getppid(), 9); sys.exit(1)
        print("OK (1 test)")
'''


def prefs(**values):
    out = b""
    for name, value in values.items():
        if isinstance(value, (list, tuple)):
            items = b"".join(b"\x0a" + PREFS.varint(len(v.encode())) + v.encode() for v in value)
            encoded = b"\x32" + PREFS.varint(len(items)) + items
        else:
            encoded = (PREFS.bool_value if value in ("true", "false") else PREFS.string_value)(value)
        out += PREFS.preference_entry(name, encoded)
    return out


class BaselineTest(unittest.TestCase):

    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.repo, self.device, bin_dir = self.root / "repo", self.root / "device", self.root / "bin"
        self.bench = self.repo / "tools/keyboard-bench"
        shutil.copytree(BENCH, self.bench, ignore=shutil.ignore_patterns("harness", "__pycache__"))
        for apk in ("debug/keyboard-bench-harness-debug.apk",
                    "androidTest/debug/keyboard-bench-harness-debug-androidTest.apk"):
            path = self.bench / "harness/build/outputs/apk" / apk
            path.parent.mkdir(parents=True)
            path.write_text(apk)
        self.git("init", "-q", "-b", "develop")
        self.develop = self.commit("develop")
        self.git("update-ref", "refs/remotes/origin/develop", "HEAD")
        self.branch = self.commit("branch")

        bin_dir.mkdir()
        (bin_dir / "adb").write_text(FAKE_ADB)
        (bin_dir / "sleep").write_text("#!/bin/sh\n")
        for tool in bin_dir.iterdir():
            tool.chmod(0o755)
        self.device.mkdir()
        self.state = {
            "props": {"ro.build.fingerprint": "sdk:15", "ro.boot.qemu.avd_name": "dictus_api35",
                      "persist.sys.locale": "fr-FR"},
            "settings": {"system font_scale": "1.0"}, "wm": {"size": "1080x2280", "density": "440"},
            "boot": "boot-1", "ime": "none", "version": f"1.6.0-3-g{self.develop[:8]}", "typed": "je suis",
        }
        (self.device / "base.apk").write_text("develop apk")
        self.set_prefs(autocorrect_enabled="true", personal_dictionary=("je", "tu"))
        self.cache = self.root / "cache"
        self.env = {**os.environ, "PATH": f"{bin_dir}:{os.environ['PATH']}", "FAKE_DEVICE": str(self.device),
                    "FAKE_RUNS": str(self.bench / "runs"), "DICTUS_BENCH_CACHE": str(self.cache)}

    def git(self, *args):
        return subprocess.run(["git", "-c", "user.name=t", "-c", "user.email=t@example.invalid", "-C", str(self.repo),
                               *args], check=True, capture_output=True, text=True).stdout.strip()

    def commit(self, message):
        self.git("commit", "-q", "--allow-empty", "-m", message)
        return self.git("rev-parse", "HEAD")

    def set_prefs(self, **values):
        (self.device / "prefs.pb").write_bytes(prefs(**values))

    def run_bench(self, *args, langs="fr"):
        (self.device / "state.json").write_text(json.dumps(self.state))
        (self.device / "log").write_text("")
        done = subprocess.run(["bash", str(self.bench / "run.sh"), "--serial", "emulator-5554", "--keyboard", "dictus",
                               "--langs", langs, *args], env=self.env, capture_output=True, text=True)
        self.replays = (self.device / "log").read_text().count("shell am instrument")
        return done

    def kept(self):
        return sorted(p.name for p in self.cache.iterdir()) if self.cache.exists() else []

    def assert_run(self, replays, *args, **kwargs):
        done = self.run_bench(*args, **kwargs)
        self.assertEqual(0, done.returncode, done.stderr)
        self.assertEqual(replays, self.replays, done.stderr)
        return done

    def test_second_baseline_is_reused_and_says_so(self):
        first = self.assert_run(1, "--baseline")
        self.assertNotIn("reused", first.stdout)
        self.assertIn(f"commit: `{self.develop[:8]}`", first.stdout)
        second = self.assert_run(0, "--baseline")
        self.assertRegex(second.stdout, r"\*\*fr: reused, not replayed\.\*\* Kept baseline of 20\d\d-\d\d-\d\dT")
        self.assertIn("REUSED", second.stderr)
        # Same counts and, in the same emulator session, same times.
        self.assertEqual(first.stdout.split("## Final text")[1], second.stdout.split("## Final text")[1])
        self.assertTrue((self.repo / "build/keyboard-bench/dictus-fr/taps.tsv").exists())

    def test_times_are_left_out_after_a_restart(self):
        self.assert_run(1, "--baseline")
        self.state["boot"] = "boot-2"
        report = self.assert_run(0, "--baseline").stdout
        self.assertIn("its times are left out", report)
        self.assertNotIn("| fr | letter |", report)
        self.assertIn("| fr | 20 |", report)

    def test_fresh_replays_and_replaces(self):
        self.assert_run(1, "--baseline")
        self.state["typed"] = "je sais"
        self.assertNotIn("reused", self.assert_run(1, "--baseline", "--fresh").stdout)
        self.assertEqual(1, len(self.kept()))
        self.assertIn("| 20 | 40 | 20 |", self.assert_run(0, "--baseline").stdout)

    def test_a_branch_is_always_replayed_and_never_kept(self):
        self.assert_run(1, "--baseline")
        kept = self.kept()
        self.assert_run(1)                       # same develop build, without --baseline
        self.state["version"] = f"1.6.0-4-g{self.branch[:8]}"
        self.assert_run(1)
        self.assert_run(1)
        self.assertEqual(kept, self.kept())
        for version in (self.state["version"], f"1.6.0-3-g{self.develop[:8]}-dirty", "1.6.0"):
            with self.subTest(version=version):
                self.state["version"] = version
                done = self.run_bench("--baseline")
                self.assertNotEqual(0, done.returncode)
                self.assertEqual(0, self.replays)
                self.assertIn("Replay a branch without --baseline", done.stderr)

    def test_any_difference_replays(self):
        def change(path, text):
            with open(path, "a", encoding="utf-8") as f:
                f.write(text)
        keep = {"autocorrect_enabled": "true", "personal_dictionary": ("je", "tu")}
        changes = {
            "develop commit": lambda: self.new_develop(),
            "installed APK": lambda: change(self.device / "base.apk", "rebuilt"),
            "corpus content": lambda: change(self.bench / "corpus/fr.txt", "\n"),
            "run content": lambda: change(self.bench / "runs/fr.tsv", "# comment\n"),
            "bench script": lambda: change(self.bench / "run.sh", "\n# changed\n"),
            "harness APK": lambda: change(next(self.bench.glob("harness/**/*Test.apk")), "rebuilt"),
            "Android version": lambda: self.state["props"].update({"ro.build.fingerprint": "sdk:16"}),
            "device": lambda: self.state["props"].update({"ro.boot.qemu.avd_name": "audit339_tab"}),
            "system language": lambda: self.state["props"].update({"persist.sys.locale": "en-US"}),
            "screen size": lambda: self.state["wm"].update({"size": "1080x1920"}),
            "screen density": lambda: self.state["wm"].update({"density": "420"}),
            "font scale": lambda: self.state["settings"].update({"system font_scale": "1.3"}),
            "a setting": lambda: self.set_prefs(**{**keep, "autocorrect_enabled": "false"}),
            "an unknown setting": lambda: self.set_prefs(**keep, some_future_switch="true"),
            "learned words": lambda: self.set_prefs(**{**keep, "personal_dictionary": ("je", "tu", "nous")}),
        }
        self.assert_run(1, "--baseline")
        for name, apply in changes.items():      # each one on top of the last, kept state
            with self.subTest(change=name):
                self.assert_run(0, "--baseline")
                apply()
                done = self.assert_run(1, "--baseline")
                self.assertIn("no kept baseline", done.stderr)
        self.assert_run(0, "--baseline")

    def new_develop(self):
        self.develop = self.commit("next")
        self.git("update-ref", "refs/remotes/origin/develop", "HEAD")
        self.state["version"] = f"1.6.0-5-g{self.develop[:8]}"

    def test_options_are_part_of_the_key(self):
        self.assert_run(1, "--baseline")
        self.assert_run(1, "--baseline", "--sentences", "0,2")
        self.assert_run(0, "--baseline", "--sentences", "0,2")
        self.assert_run(1, "--baseline", "--keyboard-language", "en")
        self.assert_run(1, "--baseline", "--spatial", "on")
        self.assert_run(0, "--baseline", "--spatial", "on")
        self.assert_run(1, "--baseline", "--spatial", "off")

    def test_each_language_is_kept_on_its_own(self):
        self.assert_run(1, "--baseline", langs="fr")
        report = self.assert_run(1, "--baseline", langs="fr,en").stdout
        self.assertIn("**fr: reused", report)
        self.assertNotIn("**en: reused", report)
        self.assert_run(0, "--baseline", langs="fr,en")

    def test_what_does_not_change_a_score_still_reuses(self):
        self.assert_run(1, "--baseline")
        # Another order in the file and in the set, and what a dictation leaves behind.
        self.set_prefs(personal_dictionary=("tu", "je"), last_transcription="bonjour",
                       dictation_tally_words_20261224="3", autocorrect_enabled="true")
        self.assert_run(0, "--baseline")

    def test_words_the_replay_teaches_do_not_stop_it_being_kept(self):
        taught = prefs(autocorrect_enabled="true", keyboard_language="fr", personal_dictionary=("je", "tu", "la"))
        (self.device / "taught.pb").write_bytes(taught)
        self.state["prefs_after"] = "taught.pb"
        self.assert_run(1, "--baseline")
        self.assertEqual(1, len(self.kept()))
        done = self.assert_run(1, "--baseline")  # it now starts knowing them: another state
        self.assertIn("changed: preferences/personal_dictionary", done.stderr)
        self.assert_run(0, "--baseline")

    def test_bad_runs_are_never_kept(self):
        for fault in ("failed", "partial", "cut", "killed"):
            with self.subTest(fault=fault):
                self.state["fault"] = fault
                self.assertNotEqual(0, self.run_bench("--baseline").returncode)
                self.assertEqual([], self.kept())
        del self.state["fault"]
        self.assert_run(1, "--baseline")

    def test_a_device_changed_during_the_replay_is_not_kept(self):
        self.state["apk_after"] = "someone installed over it"
        done = self.assert_run(1, "--baseline")
        self.assertIn("changed during the replay: apk", done.stderr)
        self.assertEqual([], self.kept())

    def test_unreadable_settings_stop_the_run(self):
        self.assert_run(1, "--baseline")
        self.state["prefs_unreadable"] = True
        self.assertNotEqual(0, self.run_bench("--baseline").returncode)
        self.assertEqual(0, self.replays)

    def test_damaged_kept_rows_are_replayed(self):
        self.assert_run(1, "--baseline")
        with open(next(self.cache.glob("*/taps.tsv")), "a", encoding="utf-8") as f:
            f.write("extra\n")
        self.assert_run(1, "--baseline")
        self.assert_run(0, "--baseline")

    def test_kept_files_hold_no_setting_value(self):
        self.set_prefs(personal_dictionary=("motsecret",), vocabulary_entries="motsecret")
        self.assert_run(1, "--baseline")
        for path in self.cache.rglob("*"):
            if path.is_file():
                self.assertNotIn("motsecret", path.read_text())

    def test_options_that_make_no_sense_are_refused(self):
        self.assertEqual(2, self.run_bench("--fresh").returncode)
        self.assertEqual(2, self.run_bench("--baseline", "--mode", "probe").returncode)
        self.assertEqual(2, self.run_bench("--baseline", "--keyboard", "gboard").returncode)


if __name__ == "__main__":
    unittest.main()
