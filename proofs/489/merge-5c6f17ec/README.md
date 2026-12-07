# After merging develop `5c6f17ec` (#451 French slang, #487, #488 swipe setting) into #489

Emulator `dictus_api35`, 2026-12-07, one session. Builds `-Pdictus.emulatorAbi=true`: develop `5c6f17ec`, this branch `9537449d`.

- `bench-develop-off-A.md`, `bench-develop-off-B.md`, `bench-branch-off.md`: `run.sh --keyboard dictus --spatial off --bilingual off --langs fr,en`. `commits.tsv` and `texts.tsv` identical byte for byte across the three (`off-sha256.txt`, each hash three times). fr 8 wrong / 23 fixed / 0 broken, en 13 / 11 / 0.
- `android-off-fr.png`: both debug switches off: Réglages as develop, no swipe card, no « Corrections ».
- `android-visible-swipe-and-bilingual.png`: `debug_swipe_setting_visible` and `debug_bilingual_setting_visible` on: #488's swipe card, then « Corrections » › « Correction bilingue », iOS's order.
- `side-by-side-ios-android-fr.png`: iOS Réglages › Clavier (dictus-ios `proofs/1129`), Android with both switches visible, Android with both off.

The mixed runs (switch on) were not replayed on this merge. Their numbers in the parent README are on develop `6eba0f6a`.
