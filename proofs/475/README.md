# Proofs for #475 (swipe typing base, refs #432)

Emulator `dictus_api35` (Pixel 4 profile), 2026-12-04, branch `aa258886`, x86_64 debug build.

- `side-by-side-02-fr.png`: iOS 948/02 (`Bonjour or merci`) next to Android with `debug_swipe_typing` on, French keyboard: b-o-n-j-o-u-r then m-e-r-c-i swiped (adb `input motionevent` through the key centres) give `Bonjour merci`. Log: `Swipe ended: points=13 decodeMs=69 readings=8 outcome=Word`, then `points=11 decodeMs=11 … outcome=Word`.
- `side-by-side-03-en.png`: iOS 948/03 next to Android, English keyboard: h-e-l-l-o then w-o-r-l-d give `Hello world` (decodeMs 73, 95).
- `side-by-side-06-off.png`: iOS 948/06 next to Android with the switch off: the same bonjour drag types `B` (the key it went down on, as develop), no `Swipe ended` line; log `Swipe typing: off`.
- `android/`: the Android captures alone (`00` the empty field, `01` after the bonjour swipe).
- `bench/RESULT.md`: keyboard bench fr and en with the switch off, develop `2ab9f84c` and the branch replayed in the same session: `commits.tsv`, `texts.tsv`, `keys.tsv` identical (`cmp`), `taps.tsv` identical without its timing columns. The four reports are next to it.

No trail and no bar readings yet: the bar shows develop's completions of the word (later parts of #432, plan in `docs/swipe-typing-plan.md`).
