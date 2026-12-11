# Proof for PR #510 (Fixes #509): English contractions typed without apostrophe

Emulator tier, `dictus_api35` (API 35, x86_64, headless), recorded on 2026-12-11.

## APKs

| Side | Commit | APK |
|---|---|---|
| Before | develop `f0e369c7` | `:app:assembleLibreDebug -Pdictus.emulatorAbi=true`, built from a detached worktree |
| After | PR head `9b5e9bb3` | same command, built from the PR branch |

## Settings (both sides)

Default keyboard settings, written explicitly with `tools/keyboard-bench/dictus_prefs.py` before each run:
`keyboard_language=en`, `autocorrect_enabled=true`, `debug_english_rules=false`,
`debug_spatial_autocorrect=false`, `debug_bilingual_autocorrect=false`
(`keyboard_bilingual_autocorrect` unset).

## Scenario

The bench's `FieldActivity` (`tools/keyboard-bench/harness`), a text field with
`TYPE_TEXT_FLAG_CAP_SENTENCES` and `TYPE_TEXT_FLAG_AUTO_CORRECT`, on the Dictus English keyboard.
Each letter is a 60 ms `adb shell input swipe` on the key centre (centres from
`tools/keyboard-bench/run.sh --mode keys --langs en`), each word followed by the space key:

`dont` `dont` `theyre` `cant` `well` `its`

The first `dont` starts the field, so the keyboard's auto-capital types it `Dont`: it is the
`Dont` step. A `screencap` is taken 1.5 s after each Space.

## Result

| Step | File | Before (develop) | After (PR) |
|---|---|---|---|
| 0 | `*-0-empty.png` | empty field | empty field |
| 1 | `*-1-dont.png` | `Dont` | `Don't` |
| 2 | `*-2-dont.png` | `Dont dont` | `Don't don't` |
| 3 | `*-3-theyre.png` | `… there` | `… they're` |
| 4 | `*-4-cant.png` | `… cant` | `… can't` |
| 5 | `*-5-well.png` | `… well` (kept) | `… well` (kept) |
| 6 | `*-6-its.png` | `Dont dont there cant well its` | `Don't don't they're can't well its` |

`before.mp4` and `after.mp4` are `adb shell screenrecord` videos of the whole sequence.

## Not shown here

The learned-word case (CodeRabbit on #510, fixed in `9b5e9bb3`) is covered by unit tests, not
by this capture: `AutocorrectInputCoordinatorTest` › `space writes the language override over a
learned word, and only the override`, and `NativeTrieEnglishRulesTest` › `the override outranks a
learned word, as on iOS`.
