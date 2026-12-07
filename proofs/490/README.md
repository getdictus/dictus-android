# #432: the trail row's label, as on iOS (follow-up of #488): proofs

Emulator dictus_api35, x86_64 debug build of the branch (bdf2e145), 2026-12-07, `debug_swipe_setting_visible` on.

- `side-by-side-ios-android.png`: iOS (Titus's captures from getdictus/dictus-ios `proofs/488-ios`, `ios-swipe-typing-on.png` and `ios-swipe-typing-off.png`) beside Android, swipe typing on, then off; under it, #488's Android with swipe typing off (from `432/pr8/android/branch-settings-on-swipe-off.png`), whose « Afficher la trace » label was greyed.
- `android-swipe-on.png`, `android-swipe-off.png`: the branch's Réglages, swipe typing on, then off after a tap on « Saisie par glissement ». `android-swipe-off-trail-tapped.png`: a tap on the greyed trail row changes nothing (`keyboard_swipe_trail` still unset).
- Measured on the captures, brightest pixel (0-255):

| capture | « Saisie par glissement » label | « Afficher la trace » label | trail switch |
|---|---:|---:|---:|
| this PR, swipe typing on | 255 | 255 | 255 |
| this PR, swipe typing off | 255 | 255 | 120 |
| #488, swipe typing off | 255 | 120 | (greyed) |

No render test: the repo has none for these rows, and a Robolectric `captureToImage` of the Settings screen timed out (its redraw is never signalled under Robolectric 4.14), so the colours are measured on the emulator instead.

The AVD was left as found: `debug_swipe_setting_visible` false, `keyboard_swipe_typing` true, Gboard the input method.
