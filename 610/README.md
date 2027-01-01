# Proofs for #610 (typing fixes for everyone, #443)

Measured on an emulator (Android 15, 1080 x 2280), not on a real phone. `develop` is `1ff9dacf` with the switch never set, `pr` is `429817a6` with the old `false` still stored. The PR then merged develop `7f327903`, which adds only #607 (dictated numbers) and no keyboard file.

- `table.txt`: everything below, read by `tools/table.py`.
- `results/develop`, `results/pr`: one file per configuration. Each line is one gesture: section, gesture, worst injection lateness (µs), then the field after every change.
- `results/pr/again, …`: English in landscape, measured again. In the PR's first session the script aimed below the space bar there, so all 137 spaces are missing from `swipe off, landscape` and `swipe on, landscape`; no letter is. Use the `again` files for that row.
- `results/*/doubles`: the two sentences that lose the second letter of a pair, six tries each (#609).
- `results/pr/upgrade 1` and `upgrade 2`: `develop` with the switch at `false`, then the PR installed over it.
- In the held-letter section, the accent strip sometimes sits one key further for the same slide, on both versions. At the ends of the strip the slide types the letter.
- `unit/`: the unit test corpus on both versions. `logs/`: the sessions, and the test runs.
- `tools/`: the injector, the field and the script. `REPO` and `WORK` stand for local folders.

## Return's border with text selected, or in an address or password field

Added after the review, in `return-border/`: `429817a6` (same keyboard code as `7c7983f8`) beside `6bc3f509`, portrait, swipe typing off, three taps per case.

- `return-border.tsv`: version, field, text (`[hat]` is selected), try, then the field's text, whether its action ran, and how many times the keyboard read the text before the cursor during the tap.
- `unit.txt`: the four new tests, 3 of 4 red on `7c7983f8`, then green.
