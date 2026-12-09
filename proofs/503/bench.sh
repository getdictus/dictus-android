#!/usr/bin/env bash
# usage: bench.sh <label>   (develop|branch); reports in /tmp/473-bench/<label>
set -uo pipefail
L="${1:?}"; R=/home/pierre/.t3/worktrees/dictus-android/fix-473-en-trie-noise; B="$R/tools/keyboard-bench/run.sh"
O=/tmp/473-bench/$L; mkdir -p "$O"
S=(--serial emulator-5554 --keyboard dictus --spatial off)
"$B" "${S[@]}" --bilingual off --langs fr,en --out "$O/rows-base" > "$O/bench-$L-off-base.md" 2> "$O/base.err"; echo "base=$?"
"$B" "${S[@]}" --bilingual on --langs mixed-1071,mixed-1077,mixed,mixed-heldout,mixed-heldout-2 --out "$O/rows-mixed" > "$O/bench-$L-on-mixed.md" 2> "$O/mixed.err"; echo "mixed=$?"
"$B" "${S[@]}" --bilingual off --langs en-473 --out "$O/rows-473" > "$O/words-$L-en.md" 2> "$O/w-en.err"; echo "w-en=$?"
"$B" "${S[@]}" --bilingual on --langs mixed-473 --out "$O/rows-473" > "$O/words-$L-mixed.md" 2> "$O/w-mixed.err"; echo "w-mixed=$?"
