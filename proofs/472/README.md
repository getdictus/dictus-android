# Proofs for #472 (refs #433): the bilingual vote reads the trie scorer's first correction

Emulator `dictus_api35` (API 35), French keyboard, 2026-12-04. Builds `-Pdictus.emulatorAbi=true`: develop `b30a37f0`, this fix `2faa9106`, benched in one session.

- `side-by-side-before-after.png`: `its raining franchement its a good idea `, switch on. develop → `It's raining franchement ils a good idea`; this fix → `It's raining franchement it's a good idea`.
- `log-develop-on.txt`, `log-branch-on.txt`: the path of each word (language that read it, bilingual rule, window flips), logcat filtered to `Bilingual`; no typed text.
- `unit-test-develop-red.txt` / `unit-test-branch-green.txt`: `NativeTrieBilingualTest` on develop's code with the new test (`expected null, but was:<ils>`), then on this branch.
- `en-trie-words.txt`, `ios-en-trie-words.txt`: `it's`, `its`, `yn` in Android's and iOS's English tries (neither has a word with an apostrophe), read with `dtri_words.py`.
- `scorer-probe-fr.txt`: Android's scorer (`trie/src/main/cpp`, built on the host with `probe.cpp`, no proximity map) for French `its`, `raining`, `yn` and English `yn`.
- `bench-*.md`: `tools/keyboard-bench/run.sh --serial emulator-5554 --keyboard dictus --spatial off --bilingual off|on`; `*-off-base`: fr and en, `commits.tsv`/`texts.tsv` identical byte for byte; `*-on-mixed`: `mixed-1071,mixed-1077,mixed,mixed-heldout,mixed-heldout-2`, whole.
