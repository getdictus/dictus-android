#!/usr/bin/env bash
# boot.sh <name> <nav: gestural|threebutton>
# Waits OUTSIDE any lock for >= 4096 MB available and no qemu, then takes the emulator lock and
# boots audit339v2_<name> with 2 GB. Never touches the Gradle lock.
set -uo pipefail
export JAVA_HOME=/opt/jdk17 ANDROID_HOME=/opt/android-sdk DICTUS_VERIFY_SESSION=audit339v2 DICTUS_LOCK_NAME=emulator
W=/home/pierre/OpenBot/Shared/pilotage/dictus-android/proofs/339-v2/_work
R=/home/pierre/.t3/worktrees/dictus-android/audit-339-v2-multi-device
H=$R/.claude/skills/verify-dictus-android/helpers
n="audit339v2_$1"; nav=$2; A="adb -s emulator-5554"
cd "$R"
while :; do
  avail=$(free -m | awk '/^Mem/{print $7}'); q=$(pgrep -c '^qemu-system')
  if [ "$avail" -ge 4096 ] && [ "$q" = 0 ] && [ ! -d /home/pierre/Dev/dictus-proofs/.emulator-lock ]; then
    if DICTUS_LOCK_WAIT_MIN=0 "$H/lock.sh" acquire "339v2-$1" | grep -q 'LOCK ACQUIRED'; then
      [ "$(pgrep -c '^qemu-system')" = 0 ] && break
      "$H/lock.sh" release >/dev/null
    fi
  fi
  [ $(( $(date +%s) % 300 )) -lt 15 ] && echo "$(date +%T) waiting: available=${avail} MB qemu=$q lock=$([ -d /home/pierre/Dev/dictus-proofs/.emulator-lock ] && echo held || echo free) load=$(cut -d' ' -f1 /proc/loadavg)"
  sleep 15
done
echo "$(date +%T) emulator lock held, available=$(free -m | awk '/^Mem/{print $7}') MB"
QT_QPA_PLATFORM=offscreen setsid /opt/android-sdk/emulator/emulator -avd "$n" -port 5554 \
  -memory 2048 -qt-hide-window -no-snapshot -no-boot-anim -no-audio \
  -gpu swiftshader_indirect > "$W/emulator-$1.log" 2>&1 < /dev/null &
t0=$(date +%s)
until [ "$($A shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; do
  sleep 5
  if [ $(( $(date +%s) - t0 )) -gt 900 ] || ! pgrep -c '^qemu-system' >/dev/null; then echo "BOOT FAILED"; tail -5 "$W/emulator-$1.log"; exit 1; fi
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
$A shell settings put secure show_ime_with_hard_keyboard 1
$A shell cmd overlay enable-exclusive --category "com.android.internal.systemui.navbar.$nav" || true
$A shell settings put global window_animation_scale 0; $A shell settings put global transition_animation_scale 0
$A install -r "$W/app-libre-debug-194c929.apk" | tail -1
for i in 1 2 3 4 5; do $A shell ime enable dev.pivisolutions.dictus/.ime.DictusImeService 2>&1 | grep -q -i unknown || break; sleep 3; done
$A shell ime set dev.pivisolutions.dictus/.ime.DictusImeService
$A shell pm grant com.google.android.apps.messaging android.permission.POST_NOTIFICATIONS 2>/dev/null
echo "locale=$($A shell getprop persist.sys.locale | tr -d '\r') $($A shell wm size | tr '\n' ' ') $($A shell wm density | tr '\n' ' ') sdk=$($A shell getprop ro.build.version.sdk | tr -d '\r') ime=$($A shell settings get secure default_input_method | tr -d '\r')"
echo READY
