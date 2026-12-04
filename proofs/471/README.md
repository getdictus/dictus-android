# Proofs for #471 (refs #433, PR 4/5): `its raining` → `it's raining` and the spatial decoder, behind `debug_bilingual_autocorrect`

Emulator `dictus_api35` (API 35), 2026-12-04. Builds `-Pdictus.emulatorAbi=true`: this branch `c7ad018c`, develop `71035fd8` (#468 merged), replayed in one session.

- `android-its-raining-on.png` → `It's raining` (undo chip `Its raini…`); `android-its-raining-off.png` → `Ils raining`; `side-by-side-its-raining.png`: both. French keyboard, bench `FieldActivity`, typed with `adb shell input swipe x y x y 60` on the key centres of the bench's `keys.tsv`.
- `log-its-raining-on.txt`: `Bilingual Space: read in fr, rule KEPT_AT_SENTENCE_START` (`Its`), then `Bilingual Space: contraction across the space` (`raining`). Logcat lines filtered to `Bilingual` and the dictionary activation; no typed text.
- `bench-*.md`: `tools/keyboard-bench/run.sh --serial emulator-5554 --keyboard dictus --bilingual off|on --spatial off|on`. `develop-off-base` / `branch-off-base` / `branch-on-base`: fr and en, `commits.tsv`/`texts.tsv` identical byte for byte. `develop-on-mixed` (= #468) and `branch-off|on-mixed`: `mixed-1071,mixed-1077,mixed,mixed-heldout,mixed-heldout-2`, every sentence; all 11 apostrophe taps typed `'` (Dictus's AZERTY apostrophe key, #438). `*-spatial-1071`: `mixed-1071` with spatial autocorrect on.
