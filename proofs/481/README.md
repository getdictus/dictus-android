# #479 fix (#481, swipe path from real samples only): proofs

Emulator dictus_api35 (API 35), `ro.input.resampling` left at its default (unset: resampling on), x86_64 debug builds, 2026-12-05.

- `twelve-swipes-develop-vs-branch.png` (and `emulator/`): 12 m-e-r-c-i swipes injected with `input motionevent` in one Dictus process (pid unchanged), field emptied between each, `debug_swipe_typing` on. develop 12c16c7b: Merci 5, Mardi 7. Branch: Merci 12 of 12.
- `jvm/`: `SwipeRealSamplesUiTest` (Robolectric, a real AZERTY keyboard with swipe typing on), the same test file on develop (fails: unbuffered=false, read mardi) and on the branch (passes: unbuffered=true, read merci).
- `cost-switch-on.txt`: local instrumentation (not committed) on develop and the branch, switch on: per swipe, the pointer events the key received, the path's samples, its duration and the time from the lift event to the word committed. Rows alternate a 300 ms `input swipe` along the first letter row and an m-e-r-c-i swipe.
- `bench/`: keyboard bench, every switch off: develop (developA, developB) and the branch (branch, branch2), fr and en; `latency.md`. The reports' `commit:` line is the tree run.sh ran from, not the APK replayed.
