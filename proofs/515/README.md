# Proof for PR #515 (issue #501): every keyboard digit in the system font

Emulator `dictus_api35` (x86_64, API 35, 1080x2280), French AZERTY keyboard, debug build with `-Pdictus.emulatorAbi=true`, the number row on (`debug_number_row_visible` and `keyboard_number_row` set to true with `tools/keyboard-bench/dictus_prefs.py`), light and dark themes. Host field: the message field of Réglages › « Envoyer un retour ». Captured 2026-12-11 with `adb exec-out screencap`.

- **Before:** develop `f2040032` (versionName `1.5.0-336-gf2040032`).
- **After:** PR head `ecdf4b79` (versionName `1.5.0-337-gecdf4b79`).

## Zoom: the letter O next to every 0

![0 vs O zoom](zero-vs-O-zoom.png)

Columns: the `O` key of the letter page (shift on at the start of the field), the `0` of the number row, the `0` of the 123 page, and the `0` held on the 123 page with its preview bubble. Rows: before and after, light and dark, at 3x.

- Before: the number row's `0` is already in Roboto (#495), but the 123 page's `0` and its bubble are in DM Sans, as round as the letter `O`.
- After: the 123 page's `0` and its bubble are the narrow Roboto `0` of the number row. The letter `O` is unchanged (DM Sans).

## Overview

![overview](overview-before-after-light-dark.png)

Letter page with the number row, the 123 page, and the `0` held on the 123 page, for each build and theme. The letters, symbols, `123`, `#+=` and `ABC` look the same before and after; only the digits of the 123 page and the bubble change.

## Raw captures

`raw/<build>-<theme>-<screen>.png`, full screen:

| | letters + number row | 123 page | `0` held on the 123 page |
|---|---|---|---|
| before, light | [png](raw/before-light-letters.png) | [png](raw/before-light-123.png) | [png](raw/before-light-123-bubble.png) |
| before, dark | [png](raw/before-dark-letters.png) | [png](raw/before-dark-123.png) | [png](raw/before-dark-123-bubble.png) |
| after, light | [png](raw/after-light-letters.png) | [png](raw/after-light-123.png) | [png](raw/after-light-123-bubble.png) |
| after, dark | [png](raw/after-dark-letters.png) | [png](raw/after-dark-123.png) | [png](raw/after-dark-123-bubble.png) |

Not shown: an accent strip with a digit, since no key offers one today; the unit test `KeyLabelFontTest` covers that case.
