#!/usr/bin/env bash
# boot.sh <avd> <port>: waits for the Gradle lock, hands it to qemu (held until emu kill)
set -uo pipefail
export JAVA_HOME=/opt/jdk17 ANDROID_HOME=/opt/android-sdk
avd=$1; port=$2; SER=emulator-$port; A="adb -s $SER"; D=$(dirname "$0")
adb start-server >/dev/null 2>&1
exec 9>/tmp/dictus-gradle.lock
echo "$(date +%T) waiting for lock"
until flock -w 5 9; do :; done
echo "$(date +%T) lock held"
while [ "$(pgrep -c '^qemu-system')" != 0 ]; do echo "$(date +%T) another qemu still up"; sleep 15; done
QT_QPA_PLATFORM=offscreen setsid /opt/android-sdk/emulator/emulator -avd "$avd" -port "$port" \
  -no-window -no-snapshot-save -no-boot-anim -no-audio -gpu swiftshader_indirect > "$D/emulator-$avd.log" 2>&1 < /dev/null &
exec 9>&-
t0=$(date +%s)
until [ "$($A shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; do
  sleep 5
  if [ $(( $(date +%s) - t0 )) -gt 900 ] || [ "$(pgrep -c '^qemu-system')" = 0 ]; then echo "BOOT FAILED"; tail -5 "$D/emulator-$avd.log"; $A emu kill; exit 1; fi
done
echo "$(date +%T) booted in $(( $(date +%s) - t0 )) s"
echo READY
