. $(dirname $0)/lib.sh
pl(){ emu5584 shell dumpsys media_session | grep -E "package=|state=PlaybackState" | sed 's/ position.*updated.*speed.*//' | cut -c1-90 | paste -sd' '; }
emu5584 shell dumpsys media.audio_policy > $S/proof/keyboard-2-during-audio-policy.txt
echo "media sessions: $(pl)"
emu5584 shell input keyevent KEYCODE_MEDIA_PAUSE; sleep 1; echo "after pause key: $(pl)"
emu5584 shell input keyevent KEYCODE_MEDIA_PLAY; sleep 1; echo "after play key: $(pl)"
snap keyboard-3-after-media-keys
emu5584 shell input swipe 967 1488 967 1488 60; sleep 1.2; snap keyboard-4-after-confirm
sleep 14
emu5584 shell input swipe 967 1488 967 1488 60; sleep 3; snap cancel-1-during
emu5584 shell input swipe 98 1488 98 1488 60; sleep 1; snap cancel-2-after
emu5584 logcat -d -T $(cat $S/t0) | grep -E " (AudioCaptureManager|DictationAudioFocus|AndroidAudioFocusBackend|DictationService)[ :]" | cut -c1-230
grep -iE "sco|mode *[:=]|MODE_|Communication (device|route)" $S/proof/keyboard-2-during-audio.txt | sort -u | head -30
grep -n -iE "AUDIO_DEVICE_IN|Selected device|preferred" $S/proof/keyboard-2-during-audio-policy.txt | head -20
