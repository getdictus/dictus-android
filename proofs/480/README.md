# #432 PR 5 (English contractions in swipe typing, #480): proofs

Emulator dictus_api35, x86_64 debug builds, 2026-12-05. Swipes injected with `adb shell input motionevent` through the key centres, each the first swipe after Dictus restarts (#479: later swipes in a process get a resampled extra point).

- `dont-on-off.png`: `debug_swipe_typing` on, English keyboard, d-o-n-t: `Don't`; switch off: `D` and develop's completions. develop with the switch on also reads `Don't` (`android/en-dont-on-develop.png`): the model knows that form; the bar's order differs.
- `wont-develop-vs-branch.png`: w-o-n-t, switch on: develop writes `Wont`, the branch `Won't` (with `Wont` in the bar).
- `lets-develop-vs-branch.png`: l-e-t-s, switch on: develop writes `Letters`, the branch `Let's`.
- No iOS capture of a contraction exists (docs/agents/evidence/948 01 to 07 has none).
- `bench/`: keyboard bench, every switch off: develop 5693a293 (developA, developB, developC fr only) and the branch (branch, branch2), fr and en; `latency.md`. The reports' `commit:` line is the tree run.sh ran from, not the APK replayed.
