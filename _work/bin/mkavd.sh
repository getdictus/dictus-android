#!/usr/bin/env bash
# mkavd.sh <name> <api> <device>   create AVD audit339v3_<name> from an SDK device profile, 2 GB RAM
set -euo pipefail
export JAVA_HOME=/opt/jdk17 ANDROID_HOME=/opt/android-sdk
n="audit339v3_$1"; api=$2; dev=$3
echo no | /opt/android-sdk/cmdline-tools/latest/bin/avdmanager create avd -n "$n" \
  -k "system-images;android-$api;google_apis;x86_64" -d "$dev" >/dev/null
cfg="$HOME/.android/avd/$n.avd/config.ini"
set_kv() { if grep -q "^$1 *=" "$cfg"; then sed -i "s|^$1 *=.*|$1 = $2|" "$cfg"; else echo "$1 = $2" >> "$cfg"; fi; }
set_kv hw.keyboard no
set_kv hw.ramSize 2048
set_kv hw.gpu.enabled yes
set_kv hw.gpu.mode swiftshader_indirect
set_kv disk.dataPartition.size 4G
set_kv hw.audioInput no
set_kv showDeviceFrame no
set_kv fastboot.forceColdBoot yes
grep -E '^hw.lcd|^hw.ramSize|^hw.sensor.hinge|^hw.displayRegion|^hw.device.name' "$cfg"
