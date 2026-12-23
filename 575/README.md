# PR #575: other apps' audio lowered during every dictation

Head: `b6815ec2` (`versionName 1.5.0-491-gb6815ec2`). Captured on 2026-12-24 around 00:16.

## Setup

- AVD `dictus_api35` (x86_64, API 35), headless, no audio. The microphone gives silence, so no dictation text appears here.
- Debug APK built with `-Pdictus.emulatorAbi=true`, Tiny active, no preference set for this feature.
- Player: Chrome playing a generated 440 Hz tone from a local page.
- The keyboard takes run over Google Messages, so Dictus is not the app in front. Android 15 restricts audio focus for apps in the background, and #494 had only proved a dictation inside Dictus.
- `*-audio.txt` is `dumpsys audio`. The `.sh` files are the scripts that produced everything.

## Comparison with iOS

There is no iOS capture: audio routing does not show on a screen. The iOS side is the code of `getdictus/dictus-ios` develop at `63e2b59a`.

| Behaviour | iOS code | Emulator |
|---|---|---|
| Other apps get quieter while recording | `.duckOthers`, [options](https://github.com/getdictus/dictus-ios/blob/63e2b59a465488d4d81038853f856031ca890cb4/DictusApp/Audio/UnifiedAudioEngine+Microphone.swift#L85-L95) | `keyboard-2-during`, `app-2-during`: Dictus holds `GAIN_TRANSIENT_MAY_DUCK`, Chrome is told `LOSS_TRANSIENT_CAN_DUCK` |
| They come back | [Session release](https://github.com/getdictus/dictus-ios/blob/63e2b59a465488d4d81038853f856031ca890cb4/DictusApp/Audio/UnifiedAudioEngine.swift#L1056-L1070) | `cancel-2-after`, `app-3-after-stop`: Dictus is gone from the stack, Chrome `loss: none`. In `app-3-after-stop` the transcription is still running |
| No Bluetooth hands-free | [`.allowBluetoothA2DP` only, by default](https://github.com/getdictus/dictus-ios/blob/63e2b59a465488d4d81038853f856031ca890cb4/DictusApp/Audio/UnifiedAudioEngine+Microphone.swift#L85-L95) | `keyboard-2-during-audio.txt`: `mScoAudioState: SCO_STATE_INACTIVE`, `mBtScoOnByApp=false`, `Actual mode = MODE_NORMAL`, no preferred communication device |
| Phone's microphone | [No port asked for in Automatic](https://github.com/getdictus/dictus-ios/blob/63e2b59a465488d4d81038853f856031ca890cb4/DictusCore/Sources/DictusCore/AudioInputPreference.swift#L14-L49) | `keyboard-2-during-audio-policy.txt`: `Preferred Device Port ID: 8`, which is `AUDIO_DEVICE_IN_BUILTIN_MIC`. `logcat.txt`: `routedType=15` |

## Focus stack at each step

| Step | Chrome | Dictus |
|---|---|---|
| `keyboard-1-before` | `loss: none` | absent |
| `keyboard-2-during` | `LOSS_TRANSIENT_CAN_DUCK` | `GAIN_TRANSIENT_MAY_DUCK` |
| `keyboard-3-after-media-keys` | `loss: none` | absent, see below |
| `keyboard-4-after-confirm` (✓) | `loss: none` | absent |
| `cancel-1-during` | `LOSS_TRANSIENT_CAN_DUCK` | `GAIN_TRANSIENT_MAY_DUCK` |
| `cancel-2-after` (✕) | `loss: none` | absent |
| `app-1-before` | `loss: none` | absent |
| `app-2-during` | `LOSS_TRANSIENT_CAN_DUCK` | `GAIN_TRANSIENT_MAY_DUCK` |
| `app-3-after-stop` | `loss: none` | absent |

Media keys were sent during the keyboard dictation. Pause moved Chrome from `PLAYING` to `PAUSED`, play moved it back, and the recording went on (`samples=247552`). Pressing play makes the player take the focus back, so it plays at full volume for the rest of that dictation.

## Not proven here

The emulator has no headset, and it ran without sound. Bluetooth, a wired headset, the volume you hear and the sound quality need Pierre's phone.
