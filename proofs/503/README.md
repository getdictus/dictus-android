# Proofs for PR #503 (closes #473): six non-words removed from the English spell trie

Emulator `dictus_api35` (API 35), 2026-12-09, one session. Two builds `:app:assembleLibreDebug -Pdictus.emulatorAbi=true`:
- **develop**: develop's `en_spellcheck.dict` (`2721a68a…`) and `NativeTrie.kt` pin, every other app/ime/core/trie file identical to develop `8a80cb4a`;
- **branch**: PR head `b9e1e149` (asset `ac7154ac…`).
Both reports print `commit: b9e1e149` (the HEAD `run.sh` reads); the asset inside each APK was checked by sha256.

- `bench-{develop,branch}-off-base.md`: `run.sh --serial emulator-5554 --keyboard dictus --spatial off --bilingual off --langs fr,en`.
- `bench-{develop,branch}-on-mixed.md`: same with `--bilingual on --langs mixed-1071,mixed-1077,mixed,mixed-heldout,mixed-heldout-2` (French keyboard).
- `rows-{develop,branch}/`: taps, commits, texts, keys of every run.
- `sentences-changed.txt`: every sentence whose final text differs between the builds (`compare.py`). 116 of the 122 standard sentences identical; the `en-473`/`mixed-473` rows are the two ad-hoc runs below.
- `en4-rerun-*.tsv`: en sentence 4 replayed twice per build (`--sentences 4`): deterministic, the cursor fault after « thursday » happens on both.
- `en-473.txt`/`.tsv`, `mixed-473.txt`/`.tsv`, `words-*.md`: ad-hoc runs of the issue's typos on the key centres (`make_runs.py --sigma-x 0 --sigma-y 0`), en keyboard bilingual off, French keyboard bilingual on. Not committed to the repo.
- `suggestions-{develop,branch}.png`: per case, the field with the word typed, the suggestion bar before Space, the field after Space (`suggest.sh`, `montage.py`).
- `trie-diff.txt`: `dump.py` word-by-word diff of the decoded tries: develop vs branch (6 removed, 0 added, 0 score changed), and Android develop vs iOS develop `dbcdf47b` (iOS lacks only its #995 misspellings; the six tokens are in both with the same scores).
- `unit-test-red-green.txt`: `EnglishSpellAssetTest` on develop's asset (2 of 3 fail) and on the branch (green); `./gradlew lint test` exit 0.
