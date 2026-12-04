# Proofs for #468 (refs #433, PR 3/5): the language window behind `debug_bilingual_autocorrect`

Emulator `dictus_api35` (API 35), French keyboard, 2026-12-04. Bench: build `8e287ea9`; captures and logs: build `5cea8a09` (the head `090f540f` differs only by the verification map).

- `side-by-side-afternoon.png`: `see you this adternoon` + Space. iOS develop `48acfa2c`, bilingual on (`ios-bilingual-autocorrect-afternoon.png`, from `getdictus/dictus-ios@17893872`, `docs/agents/evidence/android-467/`, spatial on) → `See you this afternoon`; Android on → `See you this afternoon`; Android off → `Ses ou tais adternoon`.
- `log-afternoon-on.txt`: `adternoon` (4th word) is `read in en, rule ACTIVE`: the English window's own correction, as iOS's `branch=trie`, not the partner's fix (`OTHER_FIXES`, #467). The window flips on `you` (logged at the next lookup). `log-afternoon-off.txt`: no partner, no bilingual line.
- `side-by-side-see-you-tom.png`: `see you tom` without Space. On: the bar completes in English (`tom`, `tomorrow`, `tommy`); off: French (`tomber`, `tombe`). English next-word predictions cannot be shown on this emulator: the English n-grams do not load (`ngram=false`, develop too).
- Logs are logcat lines filtered to `Bilingual` and the dictionary activation; they hold no typed text.
- `bench-*.md`: `tools/keyboard-bench/run.sh --serial emulator-5554 --keyboard dictus --bilingual off|on`, `--langs fr,en,mixed-1077`, and `--langs mixed|mixed-heldout|mixed-heldout-2 --sentences <the sentences without an apostrophe>`. `bench-develop-off-fr-en.md`: develop `a8050683`'s own build, switch off; fr and en `commits.tsv`/`texts.tsv` identical byte for byte with this branch off and on.
- Captures typed with `adb shell input swipe x y x y 60` on the key centres of the bench's `keys.tsv`.
- Review fixes (`7997311d`, CodeRabbit on #468): `bench-review-7997311d-off-fr-en.md` and `bench-review-develop-a8050683-off-fr-en.md`, switch off, replayed in one emulator session; fr and en `commits.tsv`/`texts.tsv` identical byte for byte.
