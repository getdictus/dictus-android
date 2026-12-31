# PR #603 (#602): one finger, one letter

Emulator, API 35, 1080x2280 at 440 dpi, French AZERTY, `debug_ios_typing_fixes` off.

| APK | Commit | SHA-256 |
|---|---|---|
| `fix` | `01a7c720d15b79b2b46d60cfabb8726555dcc020` | `74129bbb0815ed38…` |
| `develop` | `8aa8469b6d91fcfa2113eac8802c5ed1870e4b8c` | `cfde6f12f33ff8c7…` |
| `develop+576` | `1d099476db33812f4faa124185c3a1c7ae164488` | `edb3b8c4c82bbbcc…` |
| `fix+576` | `60bbe060fbdb95b8b5daac39892495cde7269944` | `e300d5c1dd7f36ef…` |

The two `+576` commits are throwaway local merges of `c6db228e` (#576), never pushed.

- `table.txt`: what each pixel typed, for every edge and setting, and the totals. Written by `tools/table.py` from `results/`.
- `results/<orientation>/<APK> swipe-<on|off>.tsv`: section, gesture, worst lateness of an event (µs), every state of the text field. Position 0 is the middle of the gap between the two drawn keys; the number is the offset in px.
- `unit/red.txt`, `unit/green.txt`: the new test without and with the fix.
- `swipe-bench/`: the reports of `tools/swipe-bench/run.sh` on develop and on the fix. The per-word readings are identical in all 8 files; only decode times differ.
- `tools/inject.c`: writes the touches to the kernel's touchscreen device. `tools/Host.java`: the app with one text field, emptied before each gesture.

One finger: down, 45 ms, up, one tap per px from -26 to +26. Two fingers: 0, 20, 50, 100 ms apart, both lift orders, on key centres and 10 px each side of an edge. `merci`: one sample per letter in 80 ms, and at 120 Hz in 520 ms, 12 each in one process.

`control` lines are warm-up taps on key centres right after the keyboard opens. A few of the first ones reach the field late, so one line reads nothing or carries the letters of the one before. This happens on develop too, with swipe typing on or off. They are not in the totals.
