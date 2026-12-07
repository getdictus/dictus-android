# #432 PR 8 (swipe typing setting): proofs

Emulator dictus_api35, x86_64 debug builds, 2026-12-07. Order: develop 6eba0f6a (A, the PR's base), the branch be662847, develop (B). The first emulator boot died under host load (load average 54, QEMU's hang detector); every run below is from the second boot.

## Switch off (`debug_swipe_setting_visible` off, `debug_swipe_typing` and `debug_swipe_trail` off)

- `bench/`: keyboard bench fr and en (`tools/keyboard-bench/run.sh --keyboard dictus`). commits.tsv, texts.tsv and keys.tsv of the branch and of develop B are identical to develop A (`cmp`); taps.tsv identical without its timing columns.
- `bench/latency.md`: down→text, up→text and down→up medians and p95. The branch's first English run hit a load spike on the host (81 taps over 100 ms, all in sentences 9 to 18; develop A had 7): English was replayed alternating branch, develop, branch (`branch-en-2nd`, `develop-en-3rd`, `branch-en-3rd`), all three level; their files are identical to develop A's too.
- `android/*-settings-off.png`: Réglages scrolled to the end of « Clavier »: no swipe row on develop A, the branch or develop B (the UI dump lists none). The screens differ only by a few pixels of scroll and the version string.
- `logs/*-off.txt`: Dictus's keyboard log over each run: `Swipe typing: off` and `Swipe trail: off` at each keyboard start, on every build.

## Switch on (branch, `debug_swipe_setting_visible` on, nothing else set)

- `android/branch-settings-on.png`: a card after « Clavier »: « Saisie par glissement » and « Afficher la trace », both on (iOS's default with nothing stored), iOS's footer under it.
- `android/branch-on-swipe-merci.png`, `logs/branch-setting-on.txt`: with `debug_swipe_typing` off, the keyboard logs `Swipe typing: on` and `Swipe trail: on`, and m-e-r-c-i swiped types `Merci`.
- `android/branch-settings-on-swipe-off.png`: a tap on « Saisie par glissement » turns it off (DataStore `keyboard_swipe_typing` false) and greys « Afficher la trace »; `branch-settings-on-trail-tap-ignored.png`: a tap on the greyed row changes nothing (`keyboard_swipe_trail` still unset).
- `settings-develop-off-branch-off-on-swipe-off.png`: develop off, branch off, branch on, branch on with swipe typing turned off.

## iOS

No iOS capture of the swipe section exists: `ios-reglages-clavier-2026-11-24-before-swipe.png` is iOS's `docs/agents/evidence/keyboard-settings/02-clavier.png` (58eba9a9, 2026-11-24), taken before the section was added.

The AVD was left as found: `debug_swipe_setting_visible` false, `keyboard_swipe_typing` true (the default), Gboard the input method.
