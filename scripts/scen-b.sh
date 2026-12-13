#!/usr/bin/env bash
# scen-b.sh <prefix>: app dictation fed by the virtual mic, a call rings at the end of the clip
P=$1
export PATH=/opt/android-sdk/platform-tools:$PATH
SP=/tmp/claude-1000/-home-pierre--t3-worktrees-dictus-android-feat-523-call-guard-e2b08f0a264a3329/801a9768-a61f-4b22-a303-12bc86e5a599/scratchpad
R=/home/pierre/.t3/worktrees/dictus-android/feat-523-call-guard-e2b08f0a264a3329
E=/home/pierre/Dev/dictus-proofs/523-call-guard
S=emulator-5554
date '+%m-%d %H:%M:%S.000' > $SP/t-$P
adb -s $S shell input tap 157 2148; sleep 1.5
adb -s $S shell input tap 540 1304; sleep 0.3
$R/.claude/skills/verify-dictus-android/helpers/emulator-mic.sh play $R/.claude/skills/verify-dictus-android/fixtures/audio/fr-bonjour-test.wav 1 | tail -1
adb -s $S exec-out screencap -p > $E/$P-1-recording-before-call.png
adb -s $S emu gsm call 0611223344 >/dev/null
sleep 1.5
$SP/dump.sh $P-2-call-ringing
adb -s $S exec-out screencap -p > $E/$P-2-call-ringing.png
sleep 8
adb -s $S exec-out screencap -p > $E/$P-3-after-transcription.png
adb -s $S emu gsm cancel 0611223344 >/dev/null
sleep 4
$SP/dump.sh $P-4-call-ended
adb -s $S exec-out screencap -p > $E/$P-4-call-ended.png
PID=$(adb -s $S shell pidof dev.pivisolutions.dictus)
adb -s $S logcat -d -v time -T "$(cat $SP/t-$P)" --pid=$PID > $E/$P-dictus-logcat.txt
grep -E "call guard|Call during|Call stop|Stop sound|Recording (requested|stopped|start)|Stop tapped|No words|result shown|ACTION_START|Transcription pipeline done|Recording started|confirmAndTranscribe:" $E/$P-dictus-logcat.txt | cut -c1-220
