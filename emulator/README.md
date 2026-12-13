# Emulator outputs for #25 (no dictation)

2026-12-13, 15:28-15:29. AVD `dictus_api35` on port 5596, booted with
`emulator -avd dictus_api35 -port 5596 -no-window -no-audio -gpu swiftshader_indirect -no-snapshot-save -no-boot-anim -memory 2048`,
under `flock /tmp/dictus-gradle.lock` and the emulator lock (`helpers/lock.sh`), killed at the end (`adb emu kill`).
APK: Android develop `7712afae`, `./gradlew assembleLibreDebug -Pdictus.emulatorAbi=true --max-workers=2`.
`debug_dictation_audio_focus` untouched (unset, so off). No dictation was started, no microphone audio was captured.
Player: Chrome playing a generated 440 Hz sine WAV (no voice) served from the host through `adb reverse tcp:8765 tcp:8765`.

The whole run is `emu-run.sh`; its log is `run.log`.

| Files | Moment | Command(s) |
|---|---|---|
| `device-and-apk.txt` | after install | `getprop`, `dumpsys package dev.pivisolutions.dictus` |
| `0-dumpsys-media.audio_policy.txt` | before anything | `adb -s emulator-5596 shell dumpsys media.audio_policy` (available input and output devices) |
| `0-baseline-*` | before anything | `dumpsys audio`, `dumpsys media_session`, `screencap` |
| `1-chrome-playing-*` | Chrome playing the tone | same |
| `2-dictus-foreground-idle-*` | Dictus launched (Accueil), idle, Chrome behind | same |
| `3-after-media-pause-*` | after `input keyevent KEYCODE_MEDIA_PAUSE`, Dictus in front | same |
| `4-after-media-play-*` | after `input keyevent KEYCODE_MEDIA_PLAY`, Dictus in front | same |
| `5-call-ringing-*` | `adb emu gsm call 0600000000` (simulated, fake number), ringing | same, plus `dumpsys telephony.registry \| grep mCallState` |
| `6-call-ended-*` | `adb emu gsm cancel 0600000000` | same |

Screens are in `screens/`. Reading of the outputs: `../report.md`, section 6.
