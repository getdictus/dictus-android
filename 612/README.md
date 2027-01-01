# Proofs for #612 (second letter of a double letter lost, #609)

Emulator, Android 15, 1080 x 2280, kernel touch events. Not a real phone. `develop` is `daae46bf`, `pr` is `85840fe3`, both in one session.

- `table.txt`: every gesture, read by `tools/table.py`. Each line of `results/*/*.tsv` is one gesture: section, gesture, worst injection lateness (us), then the field after every change.
- `results/develop/swipe on`: the machine was busy, touch events up to 293 ms late. Its two corpus cells are not the normal rate of `develop`.
- `wrap` section: at the end of these sentences the field had already gone to its second line (« pers », « jour »), seen on screenshots that are not published.
- `one line`: « elle appelle ce soir » typed 21 times after itself, so the field never leaves its first line.
- `results/trace`: `develop` with `tools/trace.patch`, never pushed in the PR. Times in ms, the clock of the touch events.
  - `read_trace.py`: sent, at the window, at the key, started, typed.
  - `read_gaps.py`: release, typed, listening again, next finger-down, for each pair.
  - `slow_keys.py`: where in the sentence a letter takes long.
- `unit/`: the new test on `develop` (red) and on the PR (green), then the full suite.
- `REPO`, `WORK` and `LOCAL` stand for local folders. The space key is not in the trace: its gestures are counted from the field.
