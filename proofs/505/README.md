# Proofs for PR #505 (closes #504): the 56 misspellings iOS pruned, removed from the English spell trie

Emulator `dictus_api35` (API 35), 2026-12-09, one session. Two builds `:app:assembleLibreDebug -Pdictus.emulatorAbi=true`:
- **before**: #503 head `b9e1e149` (asset `ac7154ac…`);
- **after**: PR head `6c9feb72` (asset `8ba703de…`).
Both reports print `commit: 6c9feb72` (the HEAD `run.sh` reads); the asset inside each APK was checked by sha256.

- `bench-{before,after}-off-base.md`: `run.sh --serial emulator-5554 --keyboard dictus --spatial off --bilingual off --langs fr,en`.
- `bench-{before,after}-on-mixed.md`: same with `--bilingual on --langs mixed-1071,mixed-1077,mixed,mixed-heldout,mixed-heldout-2` (French keyboard).
- `words-{before,after}-en.md`, `en-504.txt`/`.tsv`: ad-hoc run of five of the misspellings on the key centres (`make_runs.py --sigma-x 0 --sigma-y 0`), English keyboard, bilingual off. Not committed to the repo.
- `rows-{before,after}/`: taps, commits, texts, keys of every run.
- `sentences-changed.txt` (`compare.py`): the 122 standard sentences identical, the five ad-hoc ones corrected.
- `trie-diff.txt`: `dtri_diff.py` word-by-word diff of the decoded tries (56 removed, 0 added, 0 score changed, all 56 present before), and `compare_ios.py`: iOS `en_frequency.json` `e8a83934` → develop `adba3c52` is exactly minus the 56 of `ios-removed-en-adba3c52.tsv` (iOS `tools/misspellings/removed-en.tsv`, CC BY-SA 4.0, Wikipedia contributors).
- `unit-test-red-green.txt`: `EnglishSpellAssetTest` on #503's asset (2 of 5 fail) and on the branch; `./gradlew lint test` exit 0.
- `bench.sh`: the script that booted the emulator, ran both builds and killed it.
