#!/usr/bin/env bash
# boot.sh <name> <nav: gestural|threebutton>
# Run as: flock /tmp/dictus-gradle.lock boot.sh ...  is NOT how this works: boot.sh takes the
# Gradle lock itself on fd 9 and hands it to qemu, which keeps it until `adb emu kill` (stop.sh).
# The adb server must already run (adb start-server) so it does not inherit the lock.
set -uo pipefail
export JAVA_HOME=/opt/jdk17 ANDROID_HOME=/opt/android-sdk
W=$(cd "$(dirname "$0")/.." && pwd)
APK=$W/app-libre-debug.apk
n="audit339v3_$1"; nav=$2; SER=emulator-5580; A="adb -s $SER"
adb start-server >/dev/null 2>&1
while :; do
  avail=$(free -m | awk '/^Mem/{print $7}'); q=$(pgrep -c '^qemu-system')
  [ "$avail" -ge 4096 ] && [ "$q" = 0 ] && break
  echo "$(date +%T) waiting: available=$avail MB qemu=$q"; sleep 30
done
exec 9>/tmp/dictus-gradle.lock
echo "$(date +%T) waiting for /tmp/dictus-gradle.lock"
flock 9
echo "$(date +%T) lock held"
QT_QPA_PLATFORM=offscreen setsid /opt/android-sdk/emulator/emulator -avd "$n" -port 5580 \
  -memory 2048 -qt-hide-window -no-snapshot -no-boot-anim -no-audio \
  -gpu swiftshader_indirect > "$W/emulator-$1.log" 2>&1 < /dev/null &
exec 9>&-
t0=$(date +%s)
until [ "$($A shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; do
  sleep 5
  if [ $(( $(date +%s) - t0 )) -gt 900 ] || ! pgrep -c '^qemu-system' >/dev/null; then echo "BOOT FAILED"; tail -5 "$W/emulator-$1.log"; $A emu kill; exit 1; fi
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
# On API 35 the overlay can read as enabled while the launcher still draws the other mode:
# switch to the other mode first, then to the wanted one.
other=gestural; [ "$nav" = gestural ] && other=threebutton
$A shell cmd overlay enable-exclusive --category "com.android.internal.systemui.navbar.$other"; sleep 4
$A shell cmd overlay enable-exclusive --category "com.android.internal.systemui.navbar.$nav"; sleep 6
$A shell settings put global window_animation_scale 0; $A shell settings put global transition_animation_scale 0
$A install -r "$APK" | tail -1
for i in 1 2 3 4 5 6; do
  $A shell ime enable dev.pivisolutions.dictus/.ime.DictusImeService >/dev/null 2>&1
  $A shell ime set dev.pivisolutions.dictus/.ime.DictusImeService >/dev/null 2>&1
  [ "$($A shell settings get secure default_input_method | tr -d '\r')" = dev.pivisolutions.dictus/.ime.DictusImeService ] && break; sleep 5
done
$A shell pm grant com.google.android.apps.messaging android.permission.POST_NOTIFICATIONS 2>/dev/null
$A shell pm grant dev.pivisolutions.dictus android.permission.POST_NOTIFICATIONS 2>/dev/null
$A shell cmd locale set-app-locales dev.pivisolutions.dictus --locales fr
echo "locale=$($A shell getprop persist.sys.locale | tr -d '\r') $($A shell wm size | tr '\n' ' ') $($A shell wm density | tr '\n' ' ') sdk=$($A shell getprop ro.build.version.sdk | tr -d '\r') ime=$($A shell settings get secure default_input_method | tr -d '\r') nav=$($A shell settings get secure navigation_mode | tr -d '\r') $($A shell dumpsys window | grep -m1 -o 'type=navigationBars frame=[^ ]*')"
echo READY
