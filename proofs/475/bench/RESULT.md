# Keyboard bench, swipe switch off (#432 PR 1)

Emulator dictus_api35, same session, 2026-12-04. develop = 2ab9f84c (built from the doc worktree, code identical to develop), branch = aa258886 with debug_swipe_typing=false. Both x86_64 debug builds (-Pdictus.emulatorAbi=true), replayed with the branch's tools/keyboard-bench/run.sh --keyboard dictus --langs fr|en.

```
fr commits.tsv: identical (cmp)
fr texts.tsv: identical (cmp)
fr keys.tsv: identical (cmp)
fr taps.tsv without its timing columns (down_us, up_us, late): identical
en commits.tsv: identical (cmp)
en texts.tsv: identical (cmp)
en keys.tsv: identical (cmp)
en taps.tsv without its timing columns (down_us, up_us, late): identical
```

taps.tsv holds the measured times of each tap, which change from one replay to the next; every other column is identical.

The reports' `commit:` line is the commit of the tree run.sh ran from (the branch worktree), not of the APK replayed: swipe432-bench-develop-en.md says aa258886 but replays the develop APK.
