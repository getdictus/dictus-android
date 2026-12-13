#!/usr/bin/env bash
# dump.sh <label>: telephony + audio state of the emulator into the evidence dir
export PATH=/opt/android-sdk/platform-tools:$PATH
E=/home/pierre/Dev/dictus-proofs/523-call-guard; mkdir -p "$E"
S=emulator-5554
adb -s $S shell dumpsys telephony.registry > "$E/$1-telephony.registry.txt"
adb -s $S shell dumpsys audio > "$E/$1-dumpsys-audio.txt"
echo "$1: $(grep -m1 mCallState "$E/$1-telephony.registry.txt" | tr -d ' ') $(grep -m1 'Actual mode' "$E/$1-dumpsys-audio.txt" | sed 's/^- //')"
