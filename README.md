# Proof for PR #512: English rules on by default (#437)

Emulator proof, 2026-12-11. AVD `dictus_api35` (Android 15, x86_64, Pixel 4 screen), `emulator-5554`, headless.

## APKs

- Before: develop `f0e369c7`, `./gradlew :app:assembleLibreDebug -Pdictus.emulatorAbi=true`, built from a detached worktree (`develop-f0e369c7-x86_64.apk`).
- After: PR head `9aa31aa3`, same command, built on the PR branch.

Each one was installed with `adb -s emulator-5554 install -r -t`. The before and after builds share the same DataStore.

## Settings

Default settings. No debug key was written: `tools/keyboard-bench/dictus_prefs.py get` read `debug_english_rules` and `debug_system_spellchecker` as `(unset)` before each run. The only preference set was `keyboard_language` (`en`, then `fr`), with `tools/keyboard-bench/run.sh --mode keys`, which also recorded the key centres.

The field is the keyboard bench's `FieldActivity`, a text field with `TYPE_TEXT_FLAG_CAP_SENTENCES` (cap flag) and autocorrect. Each sentence was typed in a fresh field.

## How it was typed

Every letter and Space is a 60 ms press at the key's centre, `adb -s emulator-5554 shell input swipe x y x y 60`, using the centres from `keys.tsv`. The pause before each Space is 0.6 s. `.` and `,` are typed on the 123 layer: `123`, then the key, and the Space that follows brings the letters back. The screen was recorded with `screenrecord`; the PNG is a `screencap` taken after the last key.

## Files

| File | Build | Keyboard | Typed | Field shows |
|---|---|---|---|---|
| `01-before-en1-develop-f0e369c7.png` / `.mp4` | develop | English | `so i think im late ` | `So i think im late ` |
| `02-before-en2-develop-f0e369c7.png` / `.mp4` | develop | English | `its raining. well see, i wont go ` | `Its raining. Well see, i wont go ` |
| `03-after-en1-pr512-9aa31aa3.png` / `.mp4` | PR | English | `so i think im late ` | `So I think I'm late ` |
| `04-after-en2-pr512-9aa31aa3.png` / `.mp4` | PR | English | `its raining. well see, i wont go ` | `It's raining. We'll see, I won't go ` |
| `05-after-fr-pr512-9aa31aa3.png` / `.mp4` | PR | French (AZERTY) | `je pense que i ` | `Je pense que i ` (`i` unchanged) |

The red underline under `Je` in 05 comes from the field's own system spell checker, not from Dictus.

The first attempt at 03, typed right after the APK install, lost its first keys: the field showed `think I'm late `. That capture was discarded, and 03 was typed again once the keyboard had warmed up.

The before videos run to the recorder's 170 s limit after the typing ends. In the after videos, the recording stops right after the capture.
