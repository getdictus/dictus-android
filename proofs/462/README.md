# Proofs for PR #462 (issue #460): predictions beside the undo chip

Emulator `dictus_api35` (Pixel 4 profile, 1080 x 2280), x86_64 debug builds, French keyboard, light theme, Dictus feedback form's message field (a Compose text field). Emulator only; nothing here is a device validation.

- `460-before-after-light.png`: the board. Rows: develop `9114e81c` after `bonjout` + Space (`↶ Bonjout`, two empty slots); this branch `85a7f285` after the same keys (`↶ Bonjout | à | de`); then a tap on `à` (`Bonjour à `, chained `la | ta | ce`).
- `before-*.png`, `after-*.png`: the full screens (`-1-typed` before Space, `-2-after-space`, `after-3-tapped-prediction`). `repro-develop-compose.png`: first reproduction, dark theme, develop.
- `diag-logcat.txt`: the temporary diagnostic build (not in the PR) on the same keys: `extracted=true snapshot=false`, `partial=-1..8`. The Compose field reports `partialEndOffset` = text length, which the exact snapshot refuses, so no prediction context.
- `before-dictuslog.txt`, `after-dictuslog.txt`, `after-logcat.txt`: the bar's trace lines (`dictus.log` via `run-as`, logcat). Before: after Space `mode=COMPLETION computed=-` (nothing requested). After: `mode=PREDICTION computed=3 received=3 shown=3`.
- `bench-before.md`, `bench-after.md`, `bench-*/dictus-*/{commits,texts}.tsv`: `tools/keyboard-bench/run.sh --langs en,fr`, same emulator session, develop's APK then this branch's APK installed over it. The report header prints the checkout's commit (`85a7f285`) for both runs; the APKs differ. Broken 0 → 0 and miscorrected 3 → 3 in each language; `commits.tsv` and `texts.tsv` byte-identical. The bench field is an `EditText`, whose path the PR leaves unchanged.
