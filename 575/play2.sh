. $(dirname $0)/lib.sh
emu5584 shell am start -n com.android.chrome/com.google.android.apps.chrome.Main >/dev/null; sleep 2; tapt 'No thanks'; sleep 3; nodes | head; tapt 'PLAYTONE'; sleep 3
emu5584 shell dumpsys audio > $S/x.txt; grep -A4 "Audio Focus stack" $S/x.txt
emu5584 shell am start -a android.intent.action.SENDTO -d sms:5551234 >/dev/null; sleep 3; tapt 'Bonjour, bonjour'; sleep 3
emu5584 exec-out screencap -p > $S/a.png
