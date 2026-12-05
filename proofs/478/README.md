# #432 PR 4 (swipe bar, #478): proofs

Emulator dictus_api35, x86_64 debug builds, 2026-12-05. Swipes injected with `adb shell input motionevent` through the key centres.

- `side-by-side-02-fr-merci-readings.png`: iOS 948/02 next to Android, French keyboard, m-e-r-c-i swiped: `Merci`, the bar offers Menu, **Perçu**, Mercredi (iOS: menu, **perçu**, mercredi).
- `side-by-side-03-en-world-readings.png`: iOS 948/03 next to Android, English keyboard, h-e-l-l-o then w-o-r-l-d: `Hello world`, the bar offers approved, **works**, appellee (the decoder's readings of this injected path; iOS reads worked, works, worlds).
- `side-by-side-04-reading-tapped.png`: iOS 948/04 next to Android: a tap on the centre reading puts `works` in the word's place (`Hello works`) and offers `world` back in the centre.
- `live-preview.png`: iOS 948/01 next to Android: a screencap before the UP of a b-o-n-j-o-u-r swipe shows `bonjour` alone and bold in the bar; after the lift `Merci bonjour` and its readings.
- `switch-off.png`: `debug_swipe_typing=false`: the drag types `B` and the bar shows develop's completions.
- `bench/`: keyboard bench, every switch off. develop 37e6c687 (developA..E) and the branch (branch, branch2..4); fr and en for A, branch, B, branch2, C; fr only for the alternating runs branch3, developD, branch4, developE. `latency.md` gives down_us / up_us medians and p95 of taps.tsv. The reports' `commit:` line is the tree run.sh ran from, not the APK replayed.

Seen while capturing, on develop as well as on the branch: the same injected m-e-r-c-i path reads `Merci` on the first swipe after Dictus starts and often `Mardi` on later swipes in the same process (develop: Merci, Mardi, Mardi; branch: Merci, Mardi, Merci; 12 of 12 `Merci` when each swipe followed a reinstall). Not caused by this PR; worth its own look.
