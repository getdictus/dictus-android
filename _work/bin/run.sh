#!/usr/bin/env bash
# run.sh <avd> <profile> <nav: gestural|threebutton|keep> <portrait_rot> <landscape_rot>
# One emulator session for #365: emulator lock, boot, French/IME setup, then develop, app and kbd
# APKs in turn with the same captures, restore, kill, release. Never holds the Gradle lock.
set -uo pipefail
export JAVA_HOME=/opt/jdk17 ANDROID_HOME=/opt/android-sdk PATH=/opt/android-sdk/platform-tools:$PATH
BIN=$(cd "$(dirname "$0")" && pwd); SP=$(dirname "$BIN")
REPO=/home/pierre/.t3/worktrees/dictus-android/feat-365-bounded-width-2d31d271a8a87df0
H=$REPO/.claude/skills/verify-dictus-android/helpers
export DICTUS_LOCK_NAME=emulator DICTUS_VERIFY_SESSION=feat365-bounded-width DICTUS_LOCK_WAIT_MIN=240 DICTUS_LOCK_RETRY_SEC=60
avd=$1; prof=$2; nav=$3; PR=$4; LR=$5
export SER=emulator-5580 PROOFS=$SP/proofs/$prof
A="adb -s $SER"
mkdir -p "$PROOFS"
adb start-server >/dev/null 2>&1
while :; do
  avail=$(free -m | awk '/^Mem/{print $7}'); q=$(pgrep -c '^qemu-system')
  [ "$avail" -ge 3500 ] && [ "$q" = 0 ] && [ ! -d /home/pierre/Dev/dictus-proofs/.emulator-lock ] && break
  echo "$(date +%T) waiting: available=$avail MB qemu=$q lock=$(cat /home/pierre/Dev/dictus-proofs/.emulator-lock/label 2>/dev/null)"; sleep 60
done
"$H/lock.sh" acquire "365-bounded-width $prof" || exit 1
stop() {
  $A emu kill >/dev/null 2>&1
  for i in $(seq 1 30); do [ "$(pgrep -c '^qemu-system')" = 0 ] && break; sleep 2; done
  "$H/lock.sh" release
  echo "qemu=$(pgrep -c '^qemu-system')"
}
trap stop EXIT
snap=-no-snapshot; [ "$avd" = dictus_api35 ] && snap=-no-snapshot-save
QT_QPA_PLATFORM=offscreen setsid /opt/android-sdk/emulator/emulator -avd "$avd" -port 5580 \
  -memory 2048 -qt-hide-window $snap -no-boot-anim -no-audio \
  -gpu swiftshader_indirect > "$PROOFS/emulator.log" 2>&1 < /dev/null &
t0=$(date +%s)
until [ "$($A shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; do
  sleep 5
  if [ $(( $(date +%s) - t0 )) -gt 900 ] || ! pgrep -c '^qemu-system' >/dev/null; then echo "BOOT FAILED"; tail -5 "$PROOFS/emulator.log"; exit 1; fi
done
echo "booted in $(( $(date +%s) - t0 )) s"
if [ "$($A shell getprop persist.sys.locale | tr -d '\r')" != fr-FR ]; then
  $A root >/dev/null; sleep 3; $A wait-for-device
  $A shell setprop persist.sys.locale fr-FR
  $A shell 'stop; start'; sleep 8
  until [ "$($A shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; do sleep 3; done
  $A unroot >/dev/null 2>&1; sleep 3; $A wait-for-device
  until [ "$($A shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; do sleep 3; done
fi
# What the shared AVD had, to put back at the end.
ime0=$($A shell settings get secure default_input_method | tr -d '\r')
night0=$($A shell cmd uimode night | tr -d '\r' | awk '{print $NF}')
acc0=$($A shell settings get system accelerometer_rotation | tr -d '\r')
rot0=$($A shell settings get system user_rotation | tr -d '\r')
hk0=$($A shell settings get secure show_ime_with_hard_keyboard | tr -d '\r')
wa0=$($A shell settings get global window_animation_scale | tr -d '\r')
ta0=$($A shell settings get global transition_animation_scale | tr -d '\r')
echo "before: ime=$ime0 night=$night0 acc=$acc0 rot=$rot0 hardkbd=$hk0" | tee "$PROOFS/avd-state.txt"
$A shell settings put secure show_ime_with_hard_keyboard 1
if [ "$nav" != keep ]; then
  other=gestural; [ "$nav" = gestural ] && other=threebutton
  $A shell cmd overlay enable-exclusive --category "com.android.internal.systemui.navbar.$other"; sleep 4
  $A shell cmd overlay enable-exclusive --category "com.android.internal.systemui.navbar.$nav"; sleep 6
fi
$A shell settings put global window_animation_scale 0; $A shell settings put global transition_animation_scale 0
ad0=$($A shell settings get global animator_duration_scale | tr -d '\r')
# Animator scale 0: the onboarding scene shows its still frame, so two runs compare pixel for pixel.
$A shell settings put global animator_duration_scale 0
$A shell pm grant com.google.android.apps.messaging android.permission.POST_NOTIFICATIONS 2>/dev/null
if [ -n "${HOLD:-}" ]; then
  $A install -r -d "$SP/apks/${HOLD}.apk" | tail -1; $A shell ime enable dev.pivisolutions.dictus/.ime.DictusImeService >/dev/null; python3 "$BIN/cap.py" develop setup
  touch "$SP/hold"; echo HOLDING; while [ -e "$SP/hold" ]; do sleep 5; done
fi
for v in ${VARIANTS:-develop app kbd}; do
  $A install -r -d "$SP/apks/$v.apk" | tail -1
  for i in 1 2 3 4 5 6; do
    $A shell ime enable dev.pivisolutions.dictus/.ime.DictusImeService >/dev/null 2>&1
    $A shell ime set dev.pivisolutions.dictus/.ime.DictusImeService >/dev/null 2>&1
    [ "$($A shell settings get secure default_input_method | tr -d '\r')" = dev.pivisolutions.dictus/.ime.DictusImeService ] && break; sleep 5
  done
  $A shell pm grant dev.pivisolutions.dictus android.permission.POST_NOTIFICATIONS 2>/dev/null
  [ "$v" = develop ] && python3 "$BIN/cap.py" develop setup
  case $v in
    develop) python3 "$BIN/cap.py" develop app "$PR" "$LR"; python3 "$BIN/cap.py" develop kbd "$PR" "$LR" ;;
    app) python3 "$BIN/cap.py" app app "$PR" "$LR" ;;
    kbd) python3 "$BIN/cap.py" kbd kbd "$PR" "$LR" ;;
  esac
done
echo "screen: $($A shell wm size | tr '\n' ' ') $($A shell wm density | tr '\n' ' ') sdk=$($A shell getprop ro.build.version.sdk | tr -d '\r') nav=$($A shell settings get secure navigation_mode | tr -d '\r')" | tee -a "$PROOFS/avd-state.txt"
# Put the shared AVD back as found (dictus_api35); the audit365_* AVDs are deleted afterwards.
$A shell am broadcast -a com.android.systemui.demo -e command exit >/dev/null
$A shell settings put global sysui_demo_allowed 0
$A shell cmd uimode night "$night0" >/dev/null
rs() { if [ "$3" = null ] || [ -z "$3" ]; then $A shell settings delete "$1" "$2" >/dev/null; else $A shell settings put "$1" "$2" "$3"; fi; }
rs system user_rotation "$rot0"; rs system accelerometer_rotation "$acc0"
rs secure show_ime_with_hard_keyboard "$hk0"
rs global animator_duration_scale "$ad0"; rs global window_animation_scale "$wa0"; rs global transition_animation_scale "$ta0"
[ -n "$ime0" ] && [ "$ime0" != null ] && $A shell ime set "$ime0" >/dev/null
echo "after: ime=$($A shell settings get secure default_input_method | tr -d '\r') night=$($A shell cmd uimode night | tr -d '\r')" | tee -a "$PROOFS/avd-state.txt"
echo DONE
