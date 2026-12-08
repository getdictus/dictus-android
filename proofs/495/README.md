# #135 number row: proofs for PR #495

Emulator `dictus_api35` (x86_64, API 35, 1080x2280 at 440 dpi = 393x829 dp), 2026-12-08.
Branch `c4780c67` (develop `194c9290` merged in), develop `194c9290`, both `assembleLibreDebug -Pdictus.emulatorAbi=true`.

## Bench, debug switch off (`bench/`)

`tools/keyboard-bench/run.sh --serial emulator-5554 --keyboard dictus --langs fr,en`, in the order develop A, branch, develop B.
`commits.tsv` and `texts.tsv`, fr and en: identical byte for byte in all three (`cmp`, `sha256.txt`).

| | develop A | branch | develop B |
|---|---|---|---|
| fr letter p50 / p95 (ms) | 3.14 / 49.30 | 1.89 / 2.97 | 1.88 / 2.81 |
| fr space | 3.03 / 10.80 | 2.25 / 3.75 | 2.22 / 3.67 |
| en letter | 1.94 / 39.59 | 1.91 / 2.39 | 1.90 / 2.43 |
| en space | 2.32 / 4.34 | 2.26 / 3.54 | 2.24 / 3.27 |

Develop A ran first after boot (warm-up); develop B, after the branch, matches it.

## Captures

- `keyboard-{fr,en,es,de}-portrait-off-on.png`: switch visible, « Rangée de chiffres » off then on. On: `1…0` above the letters, keyboard one row (53 dp, 146 px) taller, letter keys unchanged.
- `keyboard-portrait-on-fr-en-es-de.png`: the four layouts with the row (AZERTY, QWERTY, QWERTY, QWERTZ with ü ö ä).
- `keyboard-typing-and-123-page.png`: `1 2 3` typed from the row; the 123 page with the row on keeps the height, four taller rows, no extra row.
- `keyboard-fr-landscape-off-on.png`, `keyboard-landscape-on-en-es-de.png`: landscape never draws the row; field visible. On vs off differ only in the system navigation bar strip (994-1289 x 942-952 px).
- `settings-fr.png`: debug switch off (no row, = develop) / switch on, setting off / on / iOS's footer while on.
- `keyboard-fr-switch-off-identical.png`: debug switch off with `keyboard_number_row` stored true: pixel-identical to the row off below the status bar (PIL `ImageChops.difference(...).getbbox()` = None).
- `raw/`: full-size screencaps.

No iOS capture of the number row exists on dictus-ios develop except `docs/agents/screens/iphone-duo/keyboard-number-row__open-landscape.png` (the inner panel of the foldable, a known bug), so there is no side by side with iOS.

`emu-crash/`: a QEMU crash report moved out of `/tmp/android-pierre/emu-crash-37.1.11.db/completed/` (hanging-thread detector under host load ~110) so the next boot did not wait on the hidden consent dialog.

## Font fix, 2026-12-08 (head 4c9ad1f8)

Pierre's decision: the number row's digits in the system font (Roboto, `FontFamily.Default`), same size and weight; the letters and the 123 page keep DM Sans.

- `side-by-side-ios-android-fr-portrait-row-on-roboto.png`: Iris's iOS capture (dictus-ios develop 2419594e, iPhone 17) next to Android light and dark, row on.
- `digit-row-dm-sans-vs-roboto-zoom.png`: the row before (DM Sans, 0 reads as O), after (Roboto), and the 123 page's DM Sans digits, unchanged.
- `roboto-row-light-dark-and-123-page.png`: row on in light and dark, and the 123 page in both.
- `raw/roboto-*.png`: full-size screencaps.
- `bench-fontfix/`: debug switch off, develop 194c9290 vs branch 4c9ad1f8, `run.sh --langs fr,en`: fr and en `commits.tsv` / `texts.tsv` identical (`cmp`, `sha256.txt`).

## Preview bubble, 2026-12-09 (head db9e9594)

The bubble of a held number-row digit uses the key's font (`keyLabelFontFamily(key)`): Roboto; letters and the 123 page keep DM Sans.

- `bubble-0-roboto-light-dark-vs-123.png`: the row's `0` held in light and dark (Roboto in the bubble), and the 123 page's `0` held (DM Sans, unchanged).
- `raw/bubble-0-row-on-light.png`, `raw/bubble-0-row-on-dark.png`, `raw/bubble-0-123-page-dark.png`: full-size screencaps, the key held 2.5 s and captured at 1 s.
