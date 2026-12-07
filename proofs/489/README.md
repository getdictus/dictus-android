# Proofs for #489 (refs #433, PR 5/5): the « Correction bilingue » setting, behind `debug_bilingual_setting_visible`

Emulator `dictus_api35` (API 35), 2026-12-07, one session. Builds `-Pdictus.emulatorAbi=true`: this branch `c344323e`, develop `6eba0f6a` (#471 and #472 included).

## Bench

`tools/keyboard-bench/run.sh --serial emulator-5554 --keyboard dictus --spatial off --bilingual off|on`, English rules and spatial context unset (off).

- `bench-develop-off-A.md`, `bench-develop-off-B.md`, `bench-branch-off.md`: fr and en, switch off. `commits.tsv` and `texts.tsv` are identical byte for byte across the three replays (`cmp/off-sha256.txt`, each hash three times).
- `bench-develop-on-mixed.md` (= PR 4 + #472), `bench-branch-on-mixed.md` (the debug alias `debug_bilingual_autocorrect`), `bench-branch-setting-mixed.md` (the alias off, `debug_bilingual_setting_visible` on, the setting unset so on by default): `mixed-1071,mixed-1077,mixed,mixed-heldout,mixed-heldout-2`, whole, French keyboard. The three are identical byte for byte (`cmp/on-sha256.txt`).

## Settings › Clavier

`android-*.png`: the bench's emulator, app in French, Réglages scrolled past « Clavier ».
- `android-off-fr.png`: switch hidden (default). No « Corrections » section, as develop.
- `android-visible-fr-on.png`: French keyboard, on by default. `android-visible-fr-off.png`: after one tap; the DataStore reads `keyboard_bilingual_autocorrect = false`.
- `android-visible-en-nosign.png`: English keyboard, setting stored on, no sign of French (dictation set to `follow`, the AVD's `fr=azerty` layout entry dropped from the emulator's copy of the DataStore): shows off, as iOS #1144. With the AVD's own data (dictation `fr`, `fr=azerty`) it showed on.
- `android-visible-en-after-tap.png`: one tap: on, and the DataStore reads `keyboard_partner_language = fr`.
- `android-visible-es.png`: Spanish keyboard: off, greyed, a tap changes nothing, « Indisponible pour la langue de ce clavier… ».
- `android-states.png`: those four side by side.

`ios-1129-after-release-fr.png`, `ios-1129-after-release-en.png`: iOS's Réglages › Clavier, from dictus-ios `proofs/1129` (`docs/agents/evidence/2.1-hide-rule-toggles/`). iOS has no capture of the switch off on an English keyboard: #1146's captures (`proofs/1146`) show the keyboard, not the settings page.
`side-by-side-ios-android-fr.png`: iOS, Android with the switch visible, Android with it off.
