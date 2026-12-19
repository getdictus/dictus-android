# PR #573 Proofs — `DictusVoiceImeService` (#572)

- **Head SHA:** `91bebe5ce2297cb5e3c233b25e8fd5bc6875c060`
- **Device:** Android Emulator `dictus_api35` (Android 15 / API 35, x86_64) with FlorisBoard `0.5.2-stable` and Whisper `tiny` (`fr`, virtual microphone via PipeWire `emulator-mic.sh`).

## Artifacts

| File | What it shows |
| --- | --- |
| `01-picker-voice-disabled.png` | System keyboard picker with **Dictus Voice** disabled — single **Dictus** entry (#195 preserved). |
| `01-dumpsys-voice-disabled.txt` | `ime list -s` and `dumpsys input_method` while **Dictus Voice** is disabled. |
| `02-picker-voice-enabled.png` | System keyboard picker with **Dictus Voice** enabled — `showInInputMethodPicker="false"` keeps it hidden on Android 15 (unlike Google Voice Typing). |
| `02-dumpsys-voice-enabled.txt` | `ime list -s` and `dumpsys input_method` confirming `DictusVoiceImeService` is enabled with `mShowInInputMethodPicker=false`, `mSubtypeMode=voice`, `mIsAuxiliary=true`, `mOverridesImplicitlyEnabledSubtype=true`, and excluded from `mSwitchingController`. |
| `03-settings-voice-ime-hint.png` | Dictus Settings → Clavier muted footer explaining how FlorisBoard / HeliBoard users enable **Dictus Voice**. |
| `04-florisboard-before.png` | FlorisBoard active over a text field (`Create contact` → `First name`, `mCurMethodId=dev.patrickgold.florisboard/.FlorisImeService`), Google Voice Typing disabled, **Dictus Voice** enabled. |
| `05-voice-ime-recording.png` | Immediately after tapping FlorisBoard's mic key: `mCurMethodId` switched to `dev.pivisolutions.dictus/.ime.DictusVoiceImeService`, opened directly in the voice recording overlay (no letter keys) with live waveform from `fr-bonjour-test.wav`. |
| `06-voice-ime-transcribing.png` | Transcribing overlay after tapping ✓ Confirm. |
| `07-florisboard-after-confirm.png` | Transcribed text (`"Bonjour !"`) committed into `First name` and `mCurMethodId` automatically returned to `dev.patrickgold.florisboard/.FlorisImeService`. |
| `08-florisboard-handoff-dictation.mp4` | Screen recording of the full FlorisBoard mic tap → `DictusVoiceImeService` recording → ✓ Confirm → transcription commit → automatic return to FlorisBoard. |
| `09-dumpsys-handoff-and-return.txt` | `dumpsys input_method` transitions (`FlorisImeService` → `DictusVoiceImeService` → `FlorisImeService`) and Dictus `INSERT` + `switchToPreviousInputMethod=true` log lines, plus return after Cancel and after the mic-missing guard. |
| `10-voice-ime-mic-missing.png` | With `RECORD_AUDIO` revoked: `DictusVoiceImeService` shows "Microphone access required" with **Open Dictus** and **Back to keyboard** without looping; tapping **Back to keyboard** returns to FlorisBoard. |

## Scope note (Emulator vs Pixel)
- **Proven on emulator:** system picker behavior with Dictus Voice off/on, FlorisBoard mic handoff, live audio capture through virtual mic, Whisper Tiny transcription, text commit, automatic return to FlorisBoard on Confirm / Cancel / Back, and missing-permission guard.
- **Left for Pixel physical test:** real microphone hardware, real voice latency, and OEM/LineageOS keyboard picker rendering.
