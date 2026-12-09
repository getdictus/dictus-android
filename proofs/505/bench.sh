#!/usr/bin/env bash
# usage: bench.sh ; boots dictus_api35, benches the before (#503 head) and after (#504) APKs, kills it.
# Reports in /tmp/dictus-504-bench/<label>.
set -uo pipefail
export ANDROID_HOME=/opt/android-sdk JAVA_HOME=/opt/jdk17
R=/home/pierre/.t3/worktrees/dictus-android/fix-504-en-misspellings
B="$R/tools/keyboard-bench/run.sh"; W=/tmp/dictus-504-work
S=(--serial emulator-5554 --keyboard dictus --spatial off)
a() { adb -s emulator-5554 "$@"; }

"$ANDROID_HOME/emulator/emulator" -avd dictus_api35 -no-window -no-audio -gpu swiftshader_indirect \
  -no-snapshot-save > /tmp/dictus-504-bench-emulator.log 2>&1 &
a wait-for-device
for _ in $(seq 1 120); do [[ "$(a shell getprop sys.boot_completed | tr -d '\r')" == 1 ]] && break; sleep 5; done
echo "booted=$(a shell getprop sys.boot_completed | tr -d '\r')"

for L in before after; do
  O=/tmp/dictus-504-bench/$L; mkdir -p "$O"
  a install -r -t "$W/app-$L.apk" > "$O/install.log" 2>&1; echo "$L install=$?"
  "$B" "${S[@]}" --bilingual off --langs fr,en --out "$O/rows-base" > "$O/bench-$L-off-base.md" 2> "$O/base.err"; echo "$L base=$?"
  "$B" "${S[@]}" --bilingual on --langs mixed-1071,mixed-1077,mixed,mixed-heldout,mixed-heldout-2 \
    --out "$O/rows-mixed" > "$O/bench-$L-on-mixed.md" 2> "$O/mixed.err"; echo "$L mixed=$?"
  "$B" "${S[@]}" --bilingual off --langs en-504 --out "$O/rows-504" > "$O/words-$L-en.md" 2> "$O/w-en.err"; echo "$L w-en=$?"
done

a emu kill; sleep 5; echo "qemu=$(pgrep -c qemu-system)"
