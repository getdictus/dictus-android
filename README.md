# Proofs for PR #532 (#525): end the recording when the audio input dies

Build `f67d8744` + docs, `assembleLibreDebug -Pdictus.emulatorAbi=true`, AVD `dictus_api35`
(Android 15, `sdk_gphone64_x86_64` userdebug, `adb root`), Tiny, clip `fr-bonjour-test.wav` on the
virtual microphone (`emulator-mic.sh`). The Pixel was not used.

## Emulator: the read error is not reachable

| Run | What was done to audioserver ~3 s into an app dictation | What the app saw |
|-----|-----|-----|
| A | `kill -9` once (init restarts it within ~70 ms) | `restoreRecord_l(17) called from obtainBuffer()`, the read resumes; Stop at 41.6 s → 40.7 s of audio, transcribed (`state=Text`) |
| B | `stop audioserver` for 12 s, then `start` | read blocked 12 s, then restored (`sequence mismatch 2 != 3`); recording went on (cancelled at 1:11) |
| C | 20 s loop killing every new audioserver as soon as it appeared | same: blocked, restored once the loop ended; Stop → 24.1 s of audio over 45 s, transcribed |

`AudioRecord read ended without a stop` and `Audio capture failed during dictation` appear 0 times
in the full logcat: no read ended, so the new path correctly stayed silent, and the normal Stop →
transcription path worked on this build. On API 35 an audio server death leads to AudioRecord's own
restore; the new path covers a read that does end on an error (restore failed, other negative code).

- `emulator/emulator-audioserver.log`: app and init/audioserver lines, 08:27:40-08:33.
- `emulator/*.png`: the recording screen still running after the server was killed.

## Unit tests

`:app:testPlaystoreDebugUnitTest --tests 'dev.pivisolutions.dictus.service.*'` passes. Mutation checks:

- `unit-tests/mut1-fix-removed.txt`: callback not invoked, not forwarded, `Failed` branch removed → the 3 new positive tests fail.
- `unit-tests/mut2-stop-gate-removed.txt`: `stopRequested` gate removed → the stop/cancel test fails.
