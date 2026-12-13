# #25: audio during a dictation with a headset, iOS develop vs Android develop

Documentation only: no app code was changed for this report. A gap marked "confirmed" is proven by the code cited next to it. Each one becomes a separate issue only if Titus or Pierre decides so.

## Versions read

| Side | Repo and ref | Commit |
|---|---|---|
| iOS | `getdictus/dictus-ios` `develop`, read with `gh api` (contents and tarball API, no clone) | `9aaac5d3` (2026-12-12) |
| Android | `getdictus/dictus-android` `origin/develop` | `7712afae` (2026-12-13) |

Paths below are relative to each repository root. Android paths drop the `app/src/main/java/dev/pivisolutions/dictus/` prefix, so `service/AudioCaptureManager.kt` means `app/src/main/java/dev/pivisolutions/dictus/service/AudioCaptureManager.kt`.

Background read: issue #25 and its comment, PR #52 (built-in mic forced), PR #494 (music lowered behind `debug_dictation_audio_focus`) and its emulator proof `proofs/494`, dictus-ios PR #1134 (media services reset, merged 2026-12-07), dictus-ios #85, #96, #809.

## 1. iOS develop: what the code does

| Point | Code | What it means |
|---|---|---|
| Category, mode, options | `DictusApp/Audio/UnifiedAudioEngine.swift:703`: `setCategory(.playAndRecord, options: [.allowBluetoothA2DP, .defaultToSpeaker, .duckOthers])`, then `setActive(true)` at `:706` | No `mode:` argument, so the mode is `.default`. No `setMode` anywhere in the app (grep over all non-test Swift files). |
| No HFP | Same line: `.allowBluetoothA2DP`, never `.allowBluetooth` / `.allowBluetoothHFP` (no hit in the repo). Rationale `:669-674` (#85: HFP hijacked AirPods play/pause) | A Bluetooth headset stays on A2DP (music quality). Its microphone is not offered to the app. |
| Input | No `setPreferredInput` anywhere (grep). `:672-673`: "built-in mic is used for recording" | With Bluetooth: built-in mic, because A2DP has no input. With a wired headset: whatever iOS picks by default; nothing in the code forces the built-in mic. Which mic iOS picks for a wired headset is not in the code and was not measured. |
| Output, no accessory (#96) | `.defaultToSpeaker`, rationale `:680-682` | Start and stop sounds go to the loudspeaker, not the earpiece. #96 closed 2026-04-09. |
| Ducking | `.duckOthers`, `:676-678` | Other apps are lowered for as long as the session is active, not only while recording (see next row). |
| When the session is active | Activated at app launch: `DictusApp/DictationCoordinator.swift:450` (`configureAudioSession()` in `init`), again at each dictation start. A stop does not deactivate it: `collectSamples()` (`UnifiedAudioEngine.swift:981-1006`) only mutes the input and arms the idle timer (`:1001-1004`) | Music is ducked from the moment the app process starts, and stays ducked for the warm window after each dictation. Default window: 10 min (`DictusCore/Sources/DictusCore/WarmEngineTimeout.swift:23`), "Unlimited" possible (`:39`). This is dictus-ios #809, still open. |
| Music given back | `setActive(false, options: .notifyOthersOnDeactivation)` only in `deactivateSession()` (`UnifiedAudioEngine.swift:1023`, the island's stop button), `releaseWarmState()` (`:1135-1138`, idle timeout or the "Immediately" setting through `DictusApp/DictationCoordinator+WarmEngineTimeout.swift:33-38`) and `abandonResume()` (`:1979`) | Other apps get the volume back (or are told they may resume) only when the warm engine is released, not at the end of a dictation. |
| Media keys | No `MPRemoteCommandCenter`, `MPNowPlayingInfoCenter` or `beginReceivingRemoteControlEvents` in the repo (grep) | Dictus never becomes the Now Playing app; headset buttons stay with the player. #85 is the history. |
| Start and stop sounds | `DictusApp/Services/SoundFeedbackService.swift:69-102` (`AVAudioPlayer` on the shared session), off by default (`:30-36`). Start sound played before the session is configured (`DictationCoordinator.swift:727-730`), stop sound after the samples are collected (`:1000-1001`, #1085) | Neither sound is in the recording. `.playAndRecord` ignores the silent switch (`SoundFeedbackService.swift:32-35`). |
| Call already in progress | Dictation start refused when CallKit lists a call: `UnifiedAudioEngine.swift:1878-1886` (`refuseIfACallHoldsTheMicrophone`), called at `:945` (`startRecording`, warm engine) and `:1190` (`startEngine`). Keyboard refusal with a message: `DictusKeyboard/KeyboardCallGuard.swift:74-90` ("The microphone is busy on a call…") | No dictation can start during a call. |
| Call arrives during a dictation | `AVAudioSession.interruptionNotification` observed at `UnifiedAudioEngine.swift:397-403`; `.began` tears the engine down (`tearDownForInterruption`, `:1936-1958`) and posts `dictusAudioSessionInterrupted`. The coordinator (`DictationCoordinator.swift:497-512`, `:2055-2112`) applies `InterruptedDictationPolicy` (`DictusCore/Sources/DictusCore/InterruptedDictationPolicy.swift:50-65`) | Recording: stopped as if the user tapped stop, and what was captured is transcribed (`:58`); under the minimum, the "no words" notice (`:59`). Transcribing: left to finish (`:60-61`). The stop sound is not played (`DictationCoordinator.swift:2081`). The recording is never resumed after the call (`:33-35`). |
| Media services reset (#1134) | `mediaServicesWereResetNotification` observed at `UnifiedAudioEngine.swift:421-427`; `handleMediaServicesReset()` (`:608-627`) replaces the engine and posts the interruption with cause `mediaServicesReset`. Policy `InterruptedDictationPolicy.swift:37-44, 58-59`; coordinator `DictationCoordinator.swift:2101-2104` | Recording with enough audio: the words are kept and transcribed. Too short: the dictation fails with "unexplained failure", said to the user. |
| Route changes | `handleRouteChange` (`UnifiedAudioEngine.swift:543-575`) logs only | Plugging or unplugging a headset mid-dictation is left to `AVAudioEngine`. |

## 2. Android develop: what the code does

| Point | Code | What it means |
|---|---|---|
| Audio session | Android has no app-wide session. `AudioRecord(MediaRecorder.AudioSource.MIC, 16 kHz, mono, PCM_FLOAT)`: `service/AudioCaptureManager.kt:155-161` | Nothing comparable to a category or a mode. |
| No SCO, no communication mode | No `startBluetoothSco`, `setCommunicationDevice`, `setMode`, `MODE_IN_COMMUNICATION` or `setSpeakerphoneOn` in `app/`, `ime/`, `core/`, `asr/` (grep, tests excluded). Stated intent: `service/AudioInputRouting.kt:28-32` | A Bluetooth headset stays on A2DP. |
| Input | `preferBuiltInMicrophone()` picks `TYPE_BUILTIN_MIC` and calls `AudioRecord.setPreferredDevice` (`service/AudioInputRouting.kt:34-44`, `:59-66`), on every capture before `startRecording()` (`service/AudioCaptureManager.kt:167-171`). Falls back to Android's routing if there is no built-in mic or the preference is rejected (`AudioInputRouting.kt:37, 42`). Logged as `inputPreference=…, routedType=…` (`AudioCaptureManager.kt:172-176`) | Built-in mic with Bluetooth, with a wired headset and with nothing connected (#52, product decision (a) of #494). |
| Audio focus, switch off (default, and always in release) | `DictationAudioFocus.isEnabled` is `debuggable && prefs[DEBUG_DICTATION_AUDIO_FOCUS] == true` (`service/DictationAudioFocus.kt:54-55`; key `core/src/main/java/dev/pivisolutions/dictus/core/preferences/PreferenceKeys.kt:303`). Off: the capture gets `audioFocus = null` (`service/DictationService.kt:219-224`), so `acquire()`/`release()` never run (`AudioCaptureManager.kt:170, 262, 291`) | No focus request at all: music keeps its full volume during the dictation. No focus listener either, so nothing hears a call or another app. |
| Audio focus, switch on | `AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK`, `USAGE_ASSISTANT` / `CONTENT_TYPE_SPEECH` (`service/DictationAudioFocus.kt:61-70`), requested right before `startRecording()` (`AudioCaptureManager.kt:170-171`), abandoned in `finishStop()` (`:262`, reached by `stop()` and `stopAfterPostRoll()`) and in `cancel()` (`:291`) | Music lowered (or paused by players that prefer to pause, e.g. spoken audio) for the length of the capture only, given back at the stop before the transcription (decision (b) of #494). Proven on the emulator in `proofs/494`. |
| Focus lost during a dictation | Listener logs only: `DictationAudioFocus.kt:68-69` ("logged only, the capture goes on") | A call or another app taking the focus does not stop or mark the dictation. |
| Media keys | No `MediaSession`, `MediaButtonReceiver`, `MEDIA_BUTTON` or `KEYCODE_MEDIA*` handling in `app/`, `ime/`, `core/` (grep) | Headset buttons go wherever Android sends them (the last active media session, i.e. the player). |
| Start and stop sounds | `audio/DictationSoundPlayer.kt:26-34` (`SoundPool`, `USAGE_ASSISTANCE_SONIFICATION`), off by default (`service/DictationService.kt:285-289`). Start sound played right after `recorder.start()` (`DictationService.kt:358-361`), i.e. after `startRecording()`. Stop sound after the post-roll capture in `confirmAndTranscribe` (`:487-507`) | The start sound plays while the microphone is already open. Android routes sonification to the headset when one is connected, else the loudspeaker. |
| Call already in progress | `startRecording()` checks only `RECORD_AUDIO` and the dictation state (`service/DictationService.kt:397-427`). No `TelephonyManager`, `TelephonyCallback`, `PhoneStateListener` or `READ_PHONE_STATE` (grep, `app/src/main/AndroidManifest.xml:5-12`) | A dictation starts during a call. What `AudioRecord` captures then is decided by Android's concurrent-capture rules, not by Dictus. |
| Call arrives during a dictation | Nothing observes it: switch off, no listener; switch on, the listener only logs (`DictationAudioFocus.kt:68-69`) | The capture runs on, the UI stays on recording. What the take holds for the length of the call is decided by Android; the code does not say. |
| Audio server dies (analogue of iOS media services reset) | The read loop ends silently when `read()` returns `<= 0` (`service/AudioCaptureManager.kt:128-129`). `DictationRecorder.start` keeps `Recording` and its timer running (`service/DictationRecorder.kt:60-75`) | The words captured before are kept and transcribed at the next ✓, but the user is not told, and the timer keeps counting. Not verified at runtime. |
| Route changes | No `AudioDeviceCallback`, `ACTION_HEADSET_PLUG` or `ACTION_AUDIO_BECOMING_NOISY` (grep) | A headset plugged in mid-dictation changes nothing for the input, which is pinned to the built-in mic. |

## 3. Scenarios

"Android" below means develop as shipped: the switch is off in every release build and by default in debug. The switch-on behaviour is given in brackets where it differs.

### 3.1 Bluetooth earphones, music playing

| | iOS develop | Android develop | Gap |
|---|---|---|---|
| Microphone | Built-in (A2DP has no input; `UnifiedAudioEngine.swift:703, 672-673`) | Built-in, `TYPE_BUILTIN_MIC` (`AudioInputRouting.kt:34-44`) | No |
| Earphones' profile | A2DP, no HFP | A2DP, no SCO | No |
| Music during the dictation | Keeps playing, lowered (`.duckOthers`) | Keeps playing at full volume [switch on: lowered, or paused by a spoken-audio app] | **Yes** (G1) |
| Music outside the dictation | Already lowered while the app is open and for up to 10 min after a dictation (#809) | Full volume [switch on: full volume too] | Yes, intended (G2) |
| Music back at full volume | When the warm engine is released (idle timeout, island stop, "Immediately") | Never lowered [switch on: at the stop, before the transcription] | Yes, intended (G2) |
| Media keys | Stay with the player (no remote command handling) | Stay with the player (no MediaSession) | No in code. Real earphones needed to confirm (P3) |

### 3.2 Bluetooth earphones, nothing playing

| | iOS develop | Android develop | Gap |
|---|---|---|---|
| Microphone | Built-in | Built-in | No |
| Earphones' profile | A2DP | A2DP | No |
| Start and stop sounds (if turned on) | In the earphones (A2DP output) | In the earphones (Android's sonification routing) | No in code. Real earphones needed (P1) |
| Media keys | Pressing play starts the last player; Dictus does not take it | Same | No in code |

### 3.3 Wired headset

| | iOS develop | Android develop | Gap |
|---|---|---|---|
| Microphone | Not forced (no `setPreferredInput`): iOS's default for a wired headset with a mic. Not measured | Built-in, forced (decision (a) of #494) | Probably yes, intended (G7). Only an iPhone with a wired headset can tell which mic iOS uses |
| Music | As 3.1 on iOS | As 3.1 on Android | Same as G1 / G2 |
| Sounds | Headset | Headset | No |
| Headset button | Player | Player | No in code (P3) |

### 3.4 Nothing connected

| | iOS develop | Android develop | Gap |
|---|---|---|---|
| Microphone | Built-in | Built-in | No |
| Music on the loudspeaker | Lowered, warm window as in 3.1 | Full volume [switch on: lowered during the capture] | Same as G1 / G2 |
| Sounds | Loudspeaker, not earpiece (`.defaultToSpeaker`, #96) | Loudspeaker (sonification never goes to the earpiece) | No |
| Sounds in silent mode | Played (`.playAndRecord` ignores the switch) | Muted with the ringer | Yes, known (G6b), noted in #494 |
| Start sound in the take | No: played before the session starts (`DictationCoordinator.swift:727-730`) | Played after `startRecording()` (`DictationService.kt:358-361`), so the built-in mic can pick it up | **Yes** (G6a), sounds off by default on both |

### 3.5 Phone call during a dictation

| | iOS develop | Android develop | Gap |
|---|---|---|---|
| Starting a dictation during a call | Refused, with "The microphone is busy on a call…" (`KeyboardCallGuard.swift:74-90`, `UnifiedAudioEngine.swift:945, 1190`) | Starts; no call check (`DictationService.kt:397-427`) | **Yes** (G3) |
| Call rings while recording | Recording ends at the interruption; captured audio transcribed, or "no words" if too short; no stop sound; not resumed (`InterruptedDictationPolicy.swift:56-61`, `DictationCoordinator.swift:2055-2083`) | Recording goes on; nothing observes the call [switch on: the focus loss is only logged] | **Yes** (G4) |
| Call rings while transcribing | Transcription finishes | Transcription finishes (it does not use the microphone) | No |
| Microphone during the call | Taken by the call; Dictus's engine is stopped | Android decides what Dictus's `AudioRecord` receives. Not verified (P5) | Unknown |
| Music | Paused by iOS for the call, as for any app | Paused by Android for the call, as for any app | No |

## 4. Confirmed gaps

Each item is proven by the code cited. "Intended" means a product decision already recorded in #494, kept here so the list is complete; it needs no issue unless the decision changes.

- **G1. Music is not lowered during a dictation on Android.** iOS ducks (`UnifiedAudioEngine.swift:703`). Android requests no audio focus unless `debug_dictation_audio_focus` is on in a debuggable build (`DictationAudioFocus.kt:54-55`, `DictationService.kt:223`); every release build keeps music at full volume. The fix exists behind the switch (#494) and is waiting for Pierre's Pixel test with earphones.
- **G2. Duck duration (intended).** iOS keeps other apps lowered whenever its session is active: from app launch (`DictationCoordinator.swift:450`) and for the warm window after each dictation (`UnifiedAudioEngine.swift:981-1006`, `WarmEngineTimeout.swift:23`), dictus-ios #809. Android with the switch on lowers only during the capture and gives the volume back at the stop (`AudioCaptureManager.kt:170, 262, 291`). Decision (b) of #494: not ported on purpose.
- **G3. A dictation can start during a call on Android.** iOS refuses it with a message (`UnifiedAudioEngine.swift:1878-1886`, `KeyboardCallGuard.swift:74-90`). Android has no telephony check and no phone-state permission (`DictationService.kt:397-427`, `AndroidManifest.xml:5-12`). What the user then sees (a silent take ending on « Aucun mot détecté », or something else) depends on what Android feeds the recorder during a call: needs a real call (P5).
- **G4. A call during a recording does not end the dictation on Android.** iOS stops on the interruption and transcribes what it has (`InterruptedDictationPolicy.swift:50-65`, `DictationCoordinator.swift:2055-2083`). Android observes nothing with the switch off and only logs the focus loss with it on (`DictationAudioFocus.kt:68-69`); the capture and its timer go on (`DictationRecorder.kt:60-75`).
- **G5. Audio server death is silent on Android.** iOS #1134 keeps the words or says the dictation failed (`InterruptedDictationPolicy.swift:37-44`, `DictationCoordinator.swift:2101-2104`). Android's read loop ends without a notice (`AudioCaptureManager.kt:128-129`); the screen keeps showing a running recording, and the words read before still reach the transcription at ✓. Low priority: the audio server rarely dies, and the outcome of a ✓ is close to iOS's.
- **G6a. The start sound plays with the microphone already open on Android** (`DictationService.kt:358-361`, after `recorder.start()`), while iOS plays it before starting the session (`DictationCoordinator.swift:727-730`) and keeps the stop sound out of the take (#1085). With the loudspeaker, the beep can land at the start of the take. Sounds are off by default on both platforms. Whether it is audible in the take and harms the transcription needs the phone (P6).
- **G6b. Silent mode mutes the sounds on Android, not on iOS** (`SoundFeedbackService.swift:32-35` vs `USAGE_ASSISTANCE_SONIFICATION`, `DictationSoundPlayer.kt:30`). Already noted in #494 and under the sounds switch.
- **G7. Wired headset microphone (intended, iOS side inferred).** Android forces the built-in mic in every case (`AudioInputRouting.kt:34-44`). iOS does not force any input, so with a wired headset it uses iOS's default route. Decision (a) of #494 keeps the built-in mic on Android. The iOS side is an inference from the absence of `setPreferredInput`, not a measurement.

No gap: Bluetooth profile (A2DP on both, no HFP/SCO), microphone with Bluetooth (built-in on both), media keys (neither app takes them), output route of the sounds with and without an accessory (#96 has no Android counterpart to fix), a call during a transcription.

## 5. What only a real phone with real earphones can tell

Not guessed here; each needs the Pixel 4 (and, for P8, an iPhone):

- **P1.** Bluetooth earphones connected: the earphones stay in music mode (no switch to call quality) during and after a dictation, and the log says `inputPreference=BuiltInMicPreferenceAccepted, routedType=15`. The emulator has no Bluetooth device to route to.
- **P2.** The actual volume change of the music with the switch on: lowered, by how much, back at the stop. On the emulator Chrome ducks itself and `screenrecord` carries no audio, so `proofs/494` proves the focus stack, not the volume.
- **P3.** The earphones' and the wired headset's button during a dictation pauses the music and does nothing to Dictus.
- **P4.** A spoken-audio app (podcast) with the switch on: pauses during the capture and resumes at the stop.
- **P5.** A real call: (a) during a recording, what the take holds and what the screen shows when the user stops; (b) a dictation started during a call. The emulator can simulate a ringing call (section 6), but what Android feeds a third-party recorder during a real call on the Pixel's audio HAL is only visible there.
- **P6.** Sounds turned on, loudspeaker: whether the start beep is audible at the start of the take (G6a).
- **P7.** Transcription quality with and without earphones connected (the issue's "consistent quality" criterion): same mic, so it should match.
- **P8.** iPhone with a wired headset: which microphone iOS uses (G7).

## 6. Emulator checks (dictus_api35)

See `emulator/README.md` for the commands and the raw outputs. No dictation was run and no audio from the user was captured.

Run on 2026-12-13 at 15:28. AVD `dictus_api35` (Android 15, API 35, x86_64), Android develop `7712afae` built with `./gradlew assembleLibreDebug -Pdictus.emulatorAbi=true` and installed as `versionName=1.5.0-346-g7712afae` (`emulator/device-and-apk.txt`). The debug switch was not touched, so it stayed off (unset). The player was Chrome, playing a generated 440 Hz sine served from the host. Script: `emulator/emu-run.sh`.

| Step | Focus stack (`dumpsys audio`) | Media sessions (`dumpsys media_session`) | Shows |
|---|---|---|---|
| `0` baseline | (empty) | Media button session `null`; Telecom's `HeadsetMediaButton` inactive | Inputs on this AVD: `AUDIO_DEVICE_IN_BUILTIN_MIC`, `TELEPHONY_RX`, `REMOTE_SUBMIX`, `FM_TUNER`; outputs: `SPEAKER`, `TELEPHONY_TX` (`0-dumpsys-media.audio_policy.txt`). No Bluetooth or wired device exists, so no headset scenario can be reproduced here |
| `1` Chrome playing | Chrome `GAIN`, loss `none` | Chrome session `PLAYING`, media button session = Chrome | The player setup works |
| `2` Dictus in front, idle | Chrome `GAIN`, loss `none`; **no Dictus entry** | **No Dictus session**; media button session still Chrome | Opening Dictus does not lower music on Android. iOS ducks from app launch (G2) |
| `3` `KEYCODE_MEDIA_PAUSE`, Dictus in front | unchanged | Chrome `PAUSED(2)` | The media key went to the player, not to Dictus |
| `4` `KEYCODE_MEDIA_PLAY`, Dictus in front | unchanged | Chrome `PLAYING(3)` | Same, back to playing |
| `5` simulated incoming call (`adb emu gsm call`), ringing | Chrome loss `LOSS_TRANSIENT`; Telecom `GAIN_TRANSIENT` (`USAGE_NOTIFICATION_RINGTONE`) on top | Telecom's `HeadsetMediaButton` (the global priority session) turns `active=true` | `mCallState=1` (ringing). The headset button belongs to Telecom while a call rings, for every app |
| `6` call cancelled | Chrome `GAIN`, loss `none` | `HeadsetMediaButton` back to `active=false`; media button session Chrome | `mCallState=0` |

What this proves and does not prove:

- Proven: with Dictus open and idle, Dictus holds no audio focus and owns no media session, and media keys reach the player. The emulator can ring a simulated call, so a later fix for G3 and G4 can be tested here with a dictation fed by the virtual microphone.
- Not run, on purpose: no dictation. The focus stack during a capture, switch on and off, is already proven in `proofs/494` on the same code, which is now in develop.
- Not reproducible on this AVD: any Bluetooth or wired route (no such device), the volume actually heard (headless, `-no-audio`), what a recorder receives during a real call.
- Detail: after the pause key, Chrome's `AAudio` stream stays `started` in `dumpsys audio` while its session reads `PAUSED`; Chrome keeps its output stream open. The session state is the evidence for the key, not the stream state.

## Files on this branch

- `report.md`: this report.
- `emulator/`: raw `dumpsys` outputs and the commands that produced them.
- `ios/`: the iOS develop excerpts quoted above, with line numbers, as fetched by `gh api`.
- `android/`: the Android develop excerpts quoted above, with line numbers.
