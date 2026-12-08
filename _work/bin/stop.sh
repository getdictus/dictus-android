#!/usr/bin/env bash
# stop.sh: kill the emulator, release this session's emulator lock.
export ANDROID_HOME=/opt/android-sdk DICTUS_VERIFY_SESSION=audit339v2 DICTUS_LOCK_NAME=emulator
R=/home/pierre/.t3/worktrees/dictus-android/audit-339-v2-multi-device
adb -s emulator-5554 emu kill 2>/dev/null
for i in $(seq 1 30); do [ "$(pgrep -c '^qemu-system')" = 0 ] && break; sleep 2; done
echo "qemu=$(pgrep -c '^qemu-system')"
cd "$R" && .claude/skills/verify-dictus-android/helpers/lock.sh release
