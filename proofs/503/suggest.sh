#!/usr/bin/env bash
# usage: suggest.sh <label> ; captures the suggestion bar before Space and the field after it
set -uo pipefail
L="${1:?}"; R=/home/pierre/.t3/worktrees/dictus-android/fix-473-en-trie-noise
K=/tmp/473-bench/develop/rows-473; O=/tmp/473-bench/$L/suggest; mkdir -p "$O"
a() { adb -s emulator-5554 "$@"; }
IME=dev.pivisolutions.dictus/.ime.DictusImeService
tap() { # key name, keys file
  read -r x y < <(awk -F'\t' -v k="$1" '$1==k{print int($7), int($8); exit}' "$2")
  a shell input swipe "$x" "$y" "$x" "$y" 60; sleep 0.35
}
typeit() { local s="$1" f="$2" i c
  for ((i=0;i<${#s};i++)); do c="${s:i:1}"; [[ "$c" == " " ]] && c=space; tap "$c" "$f"; done; }
setup() { # layout bilingual
  python3 -I "$R/tools/keyboard-bench/dictus_prefs.py" --serial emulator-5554 set keyboard_language "$1" >&2
  python3 -I "$R/tools/keyboard-bench/dictus_prefs.py" --serial emulator-5554 set --bool debug_bilingual_autocorrect "$2" >&2
  python3 -I "$R/tools/keyboard-bench/dictus_prefs.py" --serial emulator-5554 set --bool debug_spatial_autocorrect false >&2
  a shell ime set "$IME" >/dev/null; sleep 2; }
one() { # name prefix word keysfile
  a shell am start -S -W -n dev.pivisolutions.dictus.keyboardbench/.FieldActivity >/dev/null; sleep 4
  a shell ime set "$IME" >/dev/null; sleep 1
  typeit "$2$3" "$4"; sleep 1.5
  a exec-out screencap -p > "$O/$1-typed.png"
  tap space "$4"; sleep 1.5
  a exec-out screencap -p > "$O/$1-space.png"
  a shell uiautomator dump /sdcard/473-ui.xml >/dev/null 2>&1
  printf '%s\t%s\n' "$1" "$(a shell cat /sdcard/473-ui.xml | grep -o 'class="android.widget.EditText"[^>]*' | head -1 | grep -o ' text="[^"]*"')" >> "$O/fields.tsv"
  a shell rm /sdcard/473-ui.xml
}
: > "$O/fields.tsv"
EN=$K/dictus-en-473/keys.tsv; FR=$K/dictus-mixed-473/keys.tsv
setup en false
one en-een "i have " een "$EN"; one en-een-start "" een "$EN"; one en-bern "i have " bern "$EN"; one en-s "this " s "$EN"
one en-ti "i want " ti "$EN"; one en-xine "a glass of " xine "$EN"; one en-yn "i have " yn "$EN"
setup fr true
one fr-yn "il a " yn "$FR"; one fr-yn-en "i have " yn "$FR"; one fr-xine "a glass of " xine "$FR"; one fr-ti "i want " ti "$FR"
cat "$O/fields.tsv"
