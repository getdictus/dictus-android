#!/usr/bin/env bash
# #492 study: one emulator session, run under `flock -w 5 /tmp/dictus-gradle.lock`.
# Boots dictus_api35 headless, pushes the harness, models and windows, runs the bench, kills the emulator.
set -u
W=/tmp/dictus-492-nano
OUT=$W/logs
PORT=5594
SERIAL=emulator-$PORT
DEV=/data/local/tmp/dictus492
export ANDROID_HOME=/opt/android-sdk
ADB="$ANDROID_HOME/platform-tools/adb -s $SERIAL"
mkdir -p "$OUT"

cleanup() {
  $ADB shell rm -r "$DEV" >/dev/null 2>&1
  $ADB emu kill >/dev/null 2>&1
  for _ in $(seq 1 30); do
    $ANDROID_HOME/platform-tools/adb devices | grep -q "^$SERIAL" || break
    sleep 2
  done
  echo "emulator stopped: $(date -Is)" | tee -a "$OUT/session.log"
}
trap cleanup EXIT

echo "start: $(date -Is)" | tee "$OUT/session.log"
$ANDROID_HOME/emulator/emulator -avd dictus_api35 -port $PORT -no-window -no-audio \
  -gpu swiftshader_indirect -no-snapshot-save > "$OUT/emulator-stdout.log" 2>&1 &
$ADB wait-for-device
for _ in $(seq 1 180); do
  [ "$($ADB shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break
  sleep 2
done
echo "booted: $(date -Is)" | tee -a "$OUT/session.log"
sleep 20   # let boot-time work settle before timing

{
  echo "## device"
  $ADB shell getprop ro.build.fingerprint
  $ADB shell getprop ro.product.cpu.abilist
  $ADB shell nproc
  $ADB shell "grep -E 'MemTotal|MemAvailable' /proc/meminfo"
  $ADB shell "grep -m1 'model name' /proc/cpuinfo"
  $ADB shell df -h /data
} 2>&1 | tee "$OUT/device.txt"

$ADB shell mkdir -p $DEV/bin $DEV/nano $DEV/parakeet $DEV/segs
$ADB push $W/bin2/. $DEV/bin/ > /dev/null
$ADB push $W/segs/. $DEV/segs/ > /dev/null
$ADB push $W/clips.tsv $DEV/ > /dev/null
$ADB push $W/models/nano/encoder.onnx $W/models/nano/encoder.onnx.data $W/models/nano/decoder.onnx \
  $W/models/nano/decoder.onnx.data $W/models/nano/tokens.txt $DEV/nano/ > /dev/null
$ADB push $W/models/parakeet/. $DEV/parakeet/ > /dev/null
$ADB shell chmod 755 $DEV/bin/nano_bench
$ADB shell du -sk $DEV/nano $DEV/parakeet | tee -a "$OUT/device.txt"
echo "pushed: $(date -Is)" | tee -a "$OUT/session.log"

run() {  # name kind mode passes
  echo "run $1: $(date -Is)" | tee -a "$OUT/session.log"
  $ADB shell "cd $DEV && LD_LIBRARY_PATH=$DEV/bin ./bin/nano_bench $2 $DEV/$2 2 clips.tsv segs $4 $3" \
    > "$OUT/$1.tsv" 2> "$OUT/$1.stderr"
  echo "exit $1: $? $(date -Is)" | tee -a "$OUT/session.log"
}

# Each model in its own process; windows of <= 15 s like the app, then one pass on whole clips.
run parakeet-seg parakeet seg 2
run nano-seg nano seg 2
run nano-whole nano whole 1
run parakeet-whole parakeet whole 1
