#!/usr/bin/env bash
# Replays the committed touch runs on a keyboard installed on a running emulator, then
# prints the report (#382). The keyboard is driven as a user drives it: the taps go through
# the system's input dispatch into its window, and what it types is read back from a field.
#
#   tools/keyboard-bench/run.sh --serial emulator-5554 --keyboard dictus > report.md
#   tools/keyboard-bench/run.sh --serial emulator-5554 --keyboard gboard --langs fr > report.md
#
# Before: the harness APKs built (below), the emulator booted, the keyboard installed.
#   ./gradlew -p tools/keyboard-bench/harness assembleDebug assembleDebugAndroidTest
# Dictus is switched to each run's language by this script (dictus_prefs.py). Gboard is not:
# leave its keyboard on the run's language (docs/keyboard-measurement.md, "Gboard").
# --spatial on|off sets Dictus's spatial autocorrect switch (#385) before each run; without it
# the switch stays as it is (off on a fresh install). --english-rules on|off does the same for the
# English rules from iOS 2.1 (#437), --spatial-context on|off for the word before in spatial
# autocorrect (#438, which acts only with --spatial on), and --bilingual on|off for bilingual
# autocorrect (#433).
# A run named after its layout (`--langs fr-1109`, #438) is typed on that language's keyboard.
#
# A run types on the keyboard of its language: fr on the French keyboard, en on the English one.
# The mixed runs ported from iOS (mixed-1077) type French and English in one message on the French
# keyboard, as iOS's `--pair fr,en`; --keyboard-language en types them on the English one
# (`--pair en,fr`). Pass --out too, so the two replays keep their own files.
#
# Writes taps.tsv, commits.tsv, texts.tsv and keys.tsv per language under
# build/keyboard-bench/<keyboard>-<lang>/ and prints the report on stdout.
set -euo pipefail

BENCH="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(cd "$BENCH/../.." && pwd)"
HARNESS="$BENCH/harness/build/outputs/apk"
APP_ID=dev.pivisolutions.dictus.keyboardbench
SERIAL=""
KEYBOARD=""
LANGS="fr,en"
MODE=replay
SENTENCES=""
SPATIAL=""
ENGLISH=""
CONTEXT=""
BILINGUAL=""
KEYBOARD_LANGUAGE=""
OUT="$ROOT/build/keyboard-bench"

while [[ $# -gt 0 ]]; do
  case "$1" in
    --serial) SERIAL="$2"; shift 2 ;;
    --keyboard) KEYBOARD="$2"; shift 2 ;;
    --langs) LANGS="$2"; shift 2 ;;
    --mode) MODE="$2"; shift 2 ;;
    --sentences) SENTENCES="$2"; shift 2 ;;
    --spatial) SPATIAL="$2"; shift 2 ;;
    --english-rules) ENGLISH="$2"; shift 2 ;;
    --spatial-context) CONTEXT="$2"; shift 2 ;;
    --bilingual) BILINGUAL="$2"; shift 2 ;;
    --keyboard-language) KEYBOARD_LANGUAGE="$2"; shift 2 ;;
    --out) OUT="$2"; shift 2 ;;
    *) echo "unknown argument $1" >&2; exit 2 ;;
  esac
done
[[ -n "$SERIAL" ]] || { echo "pass --serial" >&2; exit 2; }
case "$SPATIAL" in
  "") ;;
  on) SPATIAL=true ;;
  off) SPATIAL=false ;;
  *) echo "pass --spatial on|off" >&2; exit 2 ;;
esac
case "$ENGLISH" in
  "") ;;
  on) ENGLISH=true ;;
  off) ENGLISH=false ;;
  *) echo "pass --english-rules on|off" >&2; exit 2 ;;
esac
case "$CONTEXT" in
  "") ;;
  on) CONTEXT=true ;;
  off) CONTEXT=false ;;
  *) echo "pass --spatial-context on|off" >&2; exit 2 ;;
esac
case "$BILINGUAL" in
  "") ;;
  on) BILINGUAL=true ;;
  off) BILINGUAL=false ;;
  *) echo "pass --bilingual on|off" >&2; exit 2 ;;
esac
case "$KEYBOARD_LANGUAGE" in
  ""|fr|en) ;;
  *) echo "pass --keyboard-language fr|en" >&2; exit 2 ;;
esac
case "$KEYBOARD" in
  dictus) IME=dev.pivisolutions.dictus/.ime.DictusImeService ;;
  gboard) IME=com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME ;;
  *) echo "pass --keyboard dictus|gboard" >&2; exit 2 ;;
esac

adbs() { adb -s "$SERIAL" "$@"; }

# The keyboard the run is about, or a failure: stopping the Dictus app to set its language can
# leave the system on another keyboard, and a replay on the wrong one says nothing.
current_ime() { adbs shell settings get secure default_input_method | tr -d '\r'; }
select_ime() {
  for _ in 1 2 3 4 5; do
    adbs shell ime set "$IME" > /dev/null
    sleep 2
    [[ "$(current_ime)" == "$IME" ]] && return 0
  done
  echo "the keyboard is $(current_ime), not $IME" >&2
  exit 1
}

adbs install -r -t "$HARNESS/debug/keyboard-bench-harness-debug.apk" >&2
adbs install -r -t "$HARNESS/androidTest/debug/keyboard-bench-harness-debug-androidTest.apk" >&2
adbs shell ime enable "$IME" >&2
COMMIT="$(git -C "$ROOT" rev-parse --short HEAD)"
dirs=()
IFS=, read -r -a langs <<< "$LANGS"
for lang in "${langs[@]}"; do
  name="$KEYBOARD-$lang"
  layout="${KEYBOARD_LANGUAGE:-${lang%%-*}}"
  [[ "$layout" == mixed ]] && layout=fr
  if [[ "$KEYBOARD" == dictus ]]; then
    python3 -I "$BENCH/dictus_prefs.py" --serial "$SERIAL" set keyboard_language "$layout" >&2
    if [[ -n "$SPATIAL" ]]; then
      python3 -I "$BENCH/dictus_prefs.py" --serial "$SERIAL" set --bool debug_spatial_autocorrect "$SPATIAL" >&2
    fi
    if [[ -n "$ENGLISH" ]]; then
      python3 -I "$BENCH/dictus_prefs.py" --serial "$SERIAL" set --bool debug_english_rules "$ENGLISH" >&2
    fi
    if [[ -n "$CONTEXT" ]]; then
      python3 -I "$BENCH/dictus_prefs.py" --serial "$SERIAL" set --bool debug_spatial_context "$CONTEXT" >&2
    fi
    if [[ -n "$BILINGUAL" ]]; then
      python3 -I "$BENCH/dictus_prefs.py" --serial "$SERIAL" set --bool debug_bilingual_autocorrect "$BILINGUAL" >&2
    fi
    # An English keyboard pairs with French only once the user chose it (#433 part 5, iOS #1144),
    # as iOS's `--pair en,fr` does.
    if [[ "$BILINGUAL" == true && "$layout" == en ]]; then
      python3 -I "$BENCH/dictus_prefs.py" --serial "$SERIAL" set keyboard_partner_language fr >&2
    fi
  fi
  select_ime
  extra=()
  [[ -n "$SENTENCES" ]] && extra=(-e sentences "$SENTENCES")
  log="$(adbs shell am instrument -w -e lang "$lang" -e layout "$layout" -e out "$name" -e mode "$MODE" "${extra[@]}" \
    "$APP_ID.test/androidx.test.runner.AndroidJUnitRunner")"
  echo "$log" >&2
  grep -q '^OK (1 test)' <<< "$log" || { echo "replay failed: $name" >&2; exit 1; }
  [[ "$(current_ime)" == "$IME" ]] || { echo "the keyboard changed during $name: $(current_ime)" >&2; exit 1; }
  mkdir -p "$OUT"
  rm -rf "${OUT:?}/$name"
  adbs pull "/sdcard/Android/data/$APP_ID/files/$name" "$OUT/" >&2
  dirs+=(--dir "$OUT/$name")
done

if [[ "$MODE" == replay ]]; then
  label="$KEYBOARD, emulator replay"
  [[ "$KEYBOARD" == dictus && -n "$SPATIAL" ]] && label="$label, spatial autocorrect $([[ "$SPATIAL" == true ]] && echo on || echo off)"
  [[ "$KEYBOARD" == dictus && -n "$ENGLISH" ]] && label="$label, English rules $([[ "$ENGLISH" == true ]] && echo on || echo off)"
  [[ "$KEYBOARD" == dictus && -n "$CONTEXT" ]] && label="$label, spatial context $([[ "$CONTEXT" == true ]] && echo on || echo off)"
  [[ "$KEYBOARD" == dictus && -n "$BILINGUAL" ]] && label="$label, bilingual autocorrect $([[ "$BILINGUAL" == true ]] && echo on || echo off)"
  [[ -n "$KEYBOARD_LANGUAGE" ]] && label="$label, $KEYBOARD_LANGUAGE keyboard"
  python3 -I "$BENCH/score.py" "${dirs[@]}" --keyboard "$label" --commit "$COMMIT"
fi
