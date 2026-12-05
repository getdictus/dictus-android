# #432 PR 6 (own words and brands in swipe typing, #483): proofs

Emulator dictus_api35, x86_64 debug builds, 2026-12-05. French keyboard, `debug_swipe_typing` on, `text_replacements_enabled` on, a personal-dictionary entry « Zofiak » (shortcut « zof ») added through Settings › Personal dictionary. Each run types « chez » then swipes a-p-p-l-e, s-a-m-s-u-n-g and z-o-f-i-a-k (`input motionevent`).

- `own-words-branch.png`: the branch (3df60f97): `chez Apple Samsung Zofiak`. Log: `Personal dictionary shortcuts: 1`.
- `own-words-develop-vs-branch.png`: develop 1d230108, same swipes: `chez apogée s'amusent social`.
- `replacements-off-and-switch-off.png`: text replacements off: `chez Apple Samsung social` (no « Zofiak », the brands stay); `debug_swipe_typing` off: each drag types its first letter (`chez asz`).
- `android/`: every capture. `branch-on-notr-*` and `branch-off-*` were taken with 32c948ea, whose only difference from 3df60f97 is a TextReplacements regression (its shortcut table came out empty while its switch was on), fixed before the push; neither run reads that table.
- `bench/`: keyboard bench, every switch off: develop (developA, developB) and the branch (32c948ea; the fix touches only TextReplacements, built only with its switch on, off here), fr and en; `latency.md`.
- Not available on Android, so not captured: a learned word (Android keeps no usage count or casing of a learned word), a contact name (no contacts lexicon).
