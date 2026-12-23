. $(dirname $0)/lib.sh
T0=$(emu5584 shell date +%s | tr -d '\r').000; echo $T0 > $S/t0
snap keyboard-1-before
emu5584 shell input swipe 967 1488 967 1488 60; sleep 4
snap keyboard-2-during
emu5584 logcat -d -T $T0 | grep -E "AudioRecord|udio focus|Bluetooth|SCO" | grep -i "dictus\|AudioCapture\|AudioFocus" | head
