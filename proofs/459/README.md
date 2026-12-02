# Proofs for getdictus/dictus-android#459 (#456)

Emulator `dictus_api35` (x86_64, API 35), Gboard's spell checker selected, English keyboard, `debug_english_rules` on, field: the keyboard bench's `FieldActivity`. Typed through the Dictus keys (60 ms swipes on key centres): `i texted my coworker on venmo `.

- `before-en-rules-on.png` / `before-crop.png`: origin/develop `b9f31a69` → `I tested my coworkers on venom`.
- `after-en-rules-on.png` / `after-crop.png`: PR head `235260a5` → `I texted my coworker on venom`.
- `probe-names.png`: `on hulu and uber and zillow with jaxon ` → kept lowercase (earlier APK of the branch, same rule).
- `latency-logcat-final.txt`: `System spell checker` log lines over the final English + French bench run (timings only).
- `gboard-answers-diagnostic-build.txt`: Gboard's raw answers (attributes, suggestions) for the test words, from a temporary diagnostic build not in the PR.
- `bench-*.md` and `bench-before/`, `bench-after-first-run`, `bench-final/`: `tools/keyboard-bench/run.sh --langs en,fr --english-rules on` reports and raw files. `bench-after/` is the first run (sentence 2 scrambled once, not reproduced).
