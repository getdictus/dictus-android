. $(dirname $0)/lib.sh
emu5584 shell input swipe 540 1303 540 1303 60; sleep 3; snap app-2-during
nodes | head; tapt 'Arrêter'; sleep 0.5; snap app-3-after-stop
emu5584 logcat -d -T $(cat $S/t0) | grep -E " (AudioCaptureManager|DictationAudioFocus|AndroidAudioFocusBackend|DictationService)[ :]" | cut -c1-230 > $S/proof/logcat.txt; tail -8 $S/proof/logcat.txt
emu5584 logcat -d -T $(cat $S/t0) | grep -ciE "FATAL EXCEPTION|ANR in dev.piv"
