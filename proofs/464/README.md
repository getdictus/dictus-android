# Proofs for #464 (refs #433): bilingual keep rules behind `debug_bilingual_autocorrect`

Build: `ef22108f`, `./gradlew :app:assembleDebug -Pdictus.emulatorAbi=true`, AVD `dictus_api35` (API 35), 2026-12-04.

- `side-by-side-its-tail.png`: French keyboard, `its tail is long ` typed key by key. iOS #1116 on, Android on, Android off, iOS #1116 off.
- `android-its-bilingual-on.png` → `Its tail is long`; `android-its-bilingual-off.png` → `Ils t'ail ils long`. Typed in the bench's `FieldActivity` with `adb shell input swipe x y x y 60` on the key centres of the bench's `keys.tsv`.
- `ios-1116-*.png`: iOS's own captures, from dictus-ios branch `proofs/1116`, `docs/agents/evidence/1077/` (iOS simulator), unchanged.
- `bench-*.md`: `tools/keyboard-bench/run.sh --serial emulator-5554 --keyboard dictus --bilingual off|on --langs fr,en,mixed-1077`, and `--keyboard-language en --langs mixed-1077`. fr and en: `commits.tsv`, `texts.tsv` identical off and on.
