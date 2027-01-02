# PR #615: an automatic capital serves one letter (refs #614)

20 tries per row, 30 for the keyboard just opened, same settings as #614: AZERTY, portrait, autocorrect, suggestions and swipe typing off. Kernel touches on an API 35 emulator, develop (da71c08f) then this branch (022cab0b) in one session.

| Typing `bonj` | develop | this branch |
|---|---|---|
| Test app, taps 80 ms apart | 20 `Bonj` | 20 `Bonj` |
| Test app, taps 50 ms apart | 19 `Bonj`, 1 `BOnj` | 20 `Bonj` |
| Test app, two thumbs overlapping | 12 `BOnj`, 8 `BONj` | 20 `Bonj` |
| Test app, keyboard just opened, 80 ms | 29 `BOnj`, 1 `Bonj` | 30 `Bonj` |
| Messages, taps 80 ms apart | 18 `Bonj`, 2 `BOnj` | 20 `Bonj` |
| Messages, taps 50 ms apart | 3 `Bonj`, 17 `BOnj` | 20 `Bonj` |
| Messages, two thumbs overlapping | 20 `BONj` | 20 `Bonj` |
| Caps lock, taps 50 ms apart | 20 `BONJ` | 20 `BONJ` |
| Caps lock, two thumbs overlapping | 20 `BONJ` | 20 `BONJ` |
| `CAP_CHARACTERS` field, taps 50 ms apart | none right: 15 `BoNj`, 2 `BonJ`, 1 each of `BONj`, `BOnJ`, `Bonj` | 20 `BONJ` |
| `CAP_CHARACTERS` field, two thumbs | 7 `BONJ`, 9 `BOnj`, 4 `BOnJ` | 20 `BONJ` |

Letters lost, doubled or inverted: none in 230 tries on either. The field all in capitals was already wrong on develop when typed fast; the same change fixes it.

- `results/develop`, `results/pr`: one line per try. Columns: id, worst lateness of a touch (us), time of the change, lift of the field tap, first finger-down (ms, monotonic clock), what the field held after each change (`time=text`, separated by U+241F). In `messages.tsv` the last column is the field as read on the screen.
- `unit-tests-red-on-develop.txt`: the new tests run on develop's own code, and on the branch without the swipe fix.
- `tools`: the touch injector, the test app, and the script that played the table. Local paths are replaced by `<...>`.
- APK (emulator debug build, 022cab0b): sha256 `0b54d1d1f9c3d00850c12636fe8f09c98edb047cb33ddcc3ed2465416f17b399`.
- Not measured here: a real phone, a real thumb.
