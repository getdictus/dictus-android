# Proofs for #467 (refs #433, PR 2/5): the partner's corrections behind `debug_bilingual_autocorrect`

Build: `d24c715e`, `./gradlew :app:assembleDebug -Pdictus.emulatorAbi=true`, AVD `dictus_api35` (API 35), 2026-12-04.

- `android-adternoon-on.png` → `See you this afternoon` (undo chip `adterno…`); `android-adternoon-off.png` → `Ses ou tais adternoon`; `side-by-side-adternoon.png`: both. French keyboard, typed in the bench's `FieldActivity` with `adb shell input swipe x y x y 60` on the key centres of the bench's `keys.tsv`.
- No iOS capture: the iOS PRs and `proofs/*` branches have none of a partner fix.
- `bench-off-*.md`, `bench-on-*.md`: `tools/keyboard-bench/run.sh --serial emulator-5554 --keyboard dictus --bilingual off|on`, with `--langs fr,en,mixed-1077`, and `--langs mixed|mixed-heldout|mixed-heldout-2 --sentences <the sentences without an apostrophe>` (README of the bench). fr and en: `commits.tsv`, `texts.tsv` identical off and on.
