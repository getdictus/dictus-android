# Proofs for PR #457 (issue #434): suggestion bar capsules

- `434-light.png`, `434-dark.png`: columns iOS develop (capsules) | Android switch on | Android switch off (= develop); rows: word about to be corrected (`bonjout`), then undo offered (after Space).
- `android-on-*`, `android-off-*`: emulator `dictus_api35` (Pixel 4 profile, 1080 x 2280), x86_64 debug build of `feat/434-suggestion-bar-redesign` at 269f9dea, Dictus feedback form's message field, French keyboard. Switch: `debug_suggestion_capsules` set with `tools/keyboard-bench/dictus_prefs.py`; theme with `set theme light|dark`. `-b` = after typing `bonjout`, `-c` = after Space.
- `ios-on-*`: taken from iOS PR #1092 (`getdictus/dictus-ios`, branch `study/evidence-1092`, `docs/agents/evidence/1092/dictus-on-*`), iPhone 17 Pro simulator, iOS 27.2. Not re-captured.

Emulator only; nothing here is a device validation.
