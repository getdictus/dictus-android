# PR #494: music lowered during a dictation (debug switch), emulator proof

Refs getdictus/dictus-android#25. Captured 2026-12-11 around 18:34 on the emulator, no physical device.

## Setup

- AVD `dictus_api35` (x86_64, API 35), booted with `emulator -avd dictus_api35 -no-window -no-audio -gpu swiftshader_indirect -no-snapshot-save -no-boot-anim -memory 2048`. No microphone input: every take is silence, and both dictations end on « Aucun mot détecté ». No dictation text appears anywhere in these files.
- APK: PR head `6346bca6` (`versionName 1.5.0-316-g6346bca6`), built with `./gradlew :app:assembleLibreDebug -Pdictus.emulatorAbi=true --max-workers=2`, installed with `adb -s emulator-5554 install -r`. Active model: Tiny.
- Player: Chrome, playing a generated 440 Hz test tone (`tone-440hz-300s.wav`, no voice) served from the host through `adb reverse tcp:8765 tcp:8765`, then sent to the background by opening Dictus. Chrome holds `AUDIOFOCUS_GAIN` for its playback (`piid:87`).
- Switch on: `python3 -I tools/keyboard-bench/dictus_prefs.py --serial emulator-5554 set --bool debug_dictation_audio_focus true`. Switch off: the same with `false`.
- Each step: Dictus Accueil › « Nouvelle dictée », a few seconds of recording, « Arrêter ». `snap.sh` saved `adb shell dumpsys audio` and `adb exec-out screencap -p` at each step.

## Switch on (`on-*`)

| File | Moment | Focus stack (last is top) | Chrome player |
|---|---|---|---|
| `on-1-before.png`, `on-1-before-dumpsys-audio.txt` | Accueil, before the dictation | Chrome `GAIN`, loss `none` | `started` |
| `on-2-during.png`, `on-2-during-dumpsys-audio.txt` | Recording | Chrome `GAIN`, loss `LOSS_TRANSIENT_CAN_DUCK`; **Dictus `GAIN_TRANSIENT_MAY_DUCK`** (`USAGE_ASSISTANT` / `CONTENT_TYPE_SPEECH`) on top | `started` (keeps playing, told to duck) |
| `on-3-after-stop.png`, `on-3-after-stop-dumpsys-audio.txt` | Right after « Arrêter », while « Transcription en cours… » | Chrome `GAIN`, loss `none`; **Dictus gone** | `started` |
| `on-4-after-transcription.png`, `on-4-after-transcription-dumpsys-audio.txt` | « Aucun mot détecté » | Chrome `GAIN`, loss `none` | `started` |

`on-3` is the point of Pierre's decision (b): the focus is abandoned when the capture stops, before the transcription ends.

`on-logcat.txt` (filtered lines only):

    Dictation audio focus: on
    AudioRecord started: … inputPreference=BuiltInMicPreferenceAccepted, routedType=15, audioFocus=held
    AudioRecord stopped, captured 94720 samples
    Recording stopped: samples=94720, audioMs=5920, … transitioning to Transcribing
    No words detected notice shown: surface=app

`on-dictation.mp4`: screen recording of that run (`adb shell screenrecord --time-limit 45`). Audio is not recorded by `screenrecord`, so the duck itself is not audible in it; the focus stack above is the evidence.

## Switch off (`off-*`)

| File | Moment | Focus stack | Chrome player |
|---|---|---|---|
| `off-1-before.*` | Accueil | Chrome `GAIN`, loss `none` | `started` |
| `off-2-during.*` | Recording | Chrome `GAIN`, loss `none`; **no Dictus entry** | `started` |
| `off-3-after-stop.*` | « Transcription en cours… » | Chrome `GAIN`, loss `none` | `started` |
| `off-4-after-transcription.*` | « Aucun mot détecté » | Chrome `GAIN`, loss `none` | `started` |

`off-logcat.txt`: `Dictation audio focus: off`, then `AudioRecord started: … audioFocus=off`. No focus request. `off-dictation.mp4`: screen recording of that run.

## Notes

- `ducked players piids` in `dumpsys audio` stays empty in both runs: Chrome lowers its own volume when told `LOSS_TRANSIENT_CAN_DUCK` instead of letting the system duck it. That is inferred from Chrome's behaviour; the volume itself was not measured.
- Bluetooth and wired headsets, media keys and the real volume change need the Pixel (the PR's « To test on the Pixel » list).
- After the run: switch set back to `false`, Chrome force-stopped, `adb reverse` removed, emulator killed.
