# #432 PR 2 (swipe trail): proofs

- `side-by-side-01-trail-light.png`: iOS 948/01 next to the emulator, trail on, light theme, screencap before the UP of an `input motionevent` swipe m-e-r-c-i.
- `android-dark-on-and-trail-off.png`: dark theme with the trail; `debug_swipe_trail=false` (no line, the word still goes in).
- `android-held-and-after-lift.png`: finger held still 1 s (last stretch r→c kept); after the lift (trail gone, `Merci` typed).
- `07-android-held-then-lift.mp4`: screenrecord of the held swipe (only changed frames are recorded).
- `bench/`: keyboard bench, both switches off, develop b04b8d37 (developA, developB) and the branch, fr and en; `latency.md` is the down_us / up_us medians and p95 of taps.tsv. The reports' `commit:` line is the tree run.sh ran from, not the APK replayed.
