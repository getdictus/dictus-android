# #432 PR 3 (swiped word, #477): proofs

Emulator dictus_api35, x86_64 debug builds, 2026-12-04.

- `side-by-side-05-delete-takes-word-back.png`: iOS 948/05 next to Android with `debug_swipe_typing` on, English keyboard: h-e-l-l-o then w-o-r-l-d swiped (`input motionevent`), then one Delete tap: `Hello world` becomes `Hello`. Log: `Backspace: swiped word taken back, length=6`. A second Delete removes one character (`android/A3-…`: `Hell`).
- `letter-after-swiped-word.png`: French keyboard, m-e-r-c-i swiped, then the t key: `Merci t`.
- `switch-off.png`: `debug_swipe_typing=false`, same two drags: `Hw` (each drag types its first letter), then Delete removes one character: `H`. No `Swipe ended` line.
- `delete-slide-after-swipe.png`: after `Hello world`, a slide on Delete two key widths left empties the field (the touch-down took back `world`, the second step `Hello`), and back to the start gives `Hello world` again (iOS `touchDownWord`).
- `bench/`: keyboard bench, every switch off, develop 9e007fe1 (developA, developB) and the branch (branch, branch2), fr and en; `latency.md` gives down_us / up_us medians and p95 of taps.tsv. The reports' `commit:` line is the tree run.sh ran from, not the APK replayed.
