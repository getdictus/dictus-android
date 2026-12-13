#!/usr/bin/env bash
# stop.sh: kill the audit emulator (it holds the Gradle lock) and check nothing keeps the lock.
adb -s emulator-5580 emu kill 2>/dev/null
for i in $(seq 1 30); do [ "$(pgrep -c '^qemu-system')" = 0 ] && break; sleep 2; done
echo "qemu=$(pgrep -c '^qemu-system')"
for p in $(fuser /tmp/dictus-gradle.lock 2>/dev/null); do echo "lock holder: $p $(ps -o comm= -p "$p")"; done
echo "stop done"
