#!/usr/bin/env bash
# Run under: flock /tmp/dictus-gradle.lock emu-run.sh
# Boots dictus_api35, installs develop's debug APK, captures audio focus / media session /
# input devices with a test tone playing, without any dictation. Always kills the emulator.
set -u
export ANDROID_HOME=/opt/android-sdk JAVA_HOME=/opt/jdk17
SP=/tmp/claude-1000/-home-pierre--t3-worktrees-dictus-android-docs-25-bluetooth-audio-77cfda8df6796377/f6710367-2a29-44db-a3e5-4d269b76a527/scratchpad
OUT=$SP/proofs25/emulator
REPO=/home/pierre/.t3/worktrees/dictus-android/docs-25-bluetooth-audio-77cfda8df6796377
H=$REPO/.claude/skills/verify-dictus-android/helpers
APK=$REPO/app/build/outputs/apk/libre/debug/app-libre-debug.apk
PORT=5596
S=emulator-$PORT
mkdir -p "$OUT"
log() { echo "[$(date +%T)] $*" | tee -a "$OUT/run.log"; }
cap() { # name
  adb -s $S shell dumpsys audio > "$OUT/$1-dumpsys-audio.txt" 2>&1
  adb -s $S shell dumpsys media_session > "$OUT/$1-dumpsys-media_session.txt" 2>&1
  adb -s $S exec-out screencap -p > "$SP/shots/$1.png" 2>/dev/null
  log "captured $1"
}
mkdir -p "$SP/shots"

cd "$REPO"
DICTUS_LOCK_NAME=emulator DICTUS_LOCK_RETRY_SEC=5 DICTUS_LOCK_WAIT_MIN=30 $H/lock.sh acquire issue25 || { log "emulator lock refused"; exit 1; }
cleanup() {
  kill "${HTTP_PID:-0}" 2>/dev/null
  adb -s $S reverse --remove-all 2>/dev/null
  adb -s $S emu kill 2>/dev/null
  sleep 5
  DICTUS_LOCK_NAME=emulator $H/lock.sh release
  log "cleanup done"
}
trap cleanup EXIT

log "boot dictus_api35 on $S"
$ANDROID_HOME/emulator/emulator -avd dictus_api35 -port $PORT -no-window -no-audio -gpu swiftshader_indirect \
  -no-snapshot-save -no-boot-anim -memory 2048 > "$SP/emulator.log" 2>&1 &
adb -s $S wait-for-device
for i in $(seq 1 120); do
  [ "$(adb -s $S shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break; sleep 3
done
log "boot_completed=$(adb -s $S shell getprop sys.boot_completed | tr -d '\r')"
adb -s $S shell input keyevent KEYCODE_WAKEUP; adb -s $S shell wm dismiss-keyguard

log "install develop APK"
adb -s $S install -r "$APK" 2>&1 | tail -1 | tee -a "$OUT/run.log"
{ echo "\$ getprop ro.build.version.release / sdk / product.model"
  adb -s $S shell getprop ro.build.version.release; adb -s $S shell getprop ro.build.version.sdk; adb -s $S shell getprop ro.product.model
  echo "\$ dumpsys package dev.pivisolutions.dictus | grep versionName"
  adb -s $S shell dumpsys package dev.pivisolutions.dictus | grep -E "versionName|versionCode" | head -2
} > "$OUT/device-and-apk.txt"

# Inputs/outputs the emulator exposes (no Bluetooth, no wired headset).
adb -s $S shell dumpsys media.audio_policy > "$OUT/0-dumpsys-media.audio_policy.txt" 2>&1
cap 0-baseline

# Test tone in Chrome (generated 440 Hz sine, no voice), served from the host.
( cd "$SP/tone" && exec python3 -I -m http.server 8765 --bind 127.0.0.1 ) > /dev/null 2>&1 &
HTTP_PID=$!
adb -s $S reverse tcp:8765 tcp:8765
adb -s $S shell am set-debug-app --persistent com.android.chrome
adb -s $S shell 'echo "_ --disable-fre --no-default-browser-check --no-first-run --autoplay-policy=no-user-gesture-required" > /data/local/tmp/chrome-command-line'
adb -s $S shell am start -a android.intent.action.VIEW -d http://localhost:8765/tone-440hz-600s.wav com.android.chrome
sleep 15
cap 1-chrome-playing

log "launch Dictus (Accueil), idle"
adb -s $S shell monkey -p dev.pivisolutions.dictus -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1
sleep 10
cap 2-dictus-foreground-idle

log "media key pause with Dictus in front"
adb -s $S shell input keyevent KEYCODE_MEDIA_PAUSE
sleep 3
cap 3-after-media-pause
log "media key play with Dictus in front"
adb -s $S shell input keyevent KEYCODE_MEDIA_PLAY
sleep 3
cap 4-after-media-play

log "simulated incoming call (emulator gsm), Dictus idle"
adb -s $S emu gsm call 0600000000
sleep 6
cap 5-call-ringing
adb -s $S shell dumpsys telephony.registry | grep -E "mCallState" | head -3 > "$OUT/5-call-ringing-callstate.txt"
adb -s $S emu gsm cancel 0600000000
sleep 5
cap 6-call-ended
adb -s $S shell dumpsys telephony.registry | grep -E "mCallState" | head -3 > "$OUT/6-call-ended-callstate.txt"

adb -s $S shell am force-stop com.android.chrome
adb -s $S shell am clear-debug-app
adb -s $S shell rm /data/local/tmp/chrome-command-line
log "done"
