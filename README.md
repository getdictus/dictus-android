# Proof for PR #528: calls during a dictation (#523)

Emulator `dictus_api35` (Android 15, API 35, system locale `en-US`), debug APK `1.5.0-347-gaf1cc7bf` (x86_64, `-Pdictus.emulatorAbi=true`), model Tiny, transcription language French, sounds on. Virtual microphone fed with the synthetic clip `fr-bonjour-test.wav` (3.6 s, « Bonjour, ceci est un test de dictée. ») through `emulator-mic.sh` (PipeWire). Calls simulated with `adb -s emulator-5554 emu gsm call 0611223344` and `gsm cancel`.

The switch is the DataStore boolean `debug_dictation_call_guard`, set with `tools/keyboard-bench/dictus_prefs.py`. After the run, it and `sound_enabled` were set back to false on the shared AVD.

Each step has `*-telephony.registry.txt` (`mCallState`: 1 ringing, 0 idle), `*-dumpsys-audio.txt` (`Actual mode`, the value `AudioManager.getMode()` returns) and Dictus's logcat (`*-dictus-logcat.txt`, from its pid only, logcat never cleared). Tiny on the emulator gives a damaged text (#156): these runs prove the chain, not the transcription quality.

## Switch on

| Files | What happens | Key lines |
|---|---|---|
| `a1-*`, `a2-*`, `a3-*`, `a-guard-on-dictus-logcat.txt` | Call ringing (`mCallState=1`, `Actual mode = MODE_RINGTONE`). « Nouvelle dictée » in the app: nothing records, the iOS sentence shows under the title (`a1-app-start-refused-guard-on.png`). Keyboard mic in the feedback form: nothing records, the sentence shows in the bar, in English because the keyboard follows the system locale (`a2-keyboard-mic-refused-guard-on.png`). After `gsm cancel`: `mCallState=0`, `MODE_NORMAL` (`a3-*`). | `App start refused: a call holds the microphone, notice shown`; `Mic tap refused: a call holds the microphone, notice shown` |
| `b-guard-on-*` | App dictation, the clip plays, then the call rings 4.8 s in. The dictation stops on its own, as with « Arrêter », without the stop sound, and shows « Résultat » (`b-guard-on-3-after-transcription.png`). After `gsm cancel` nothing records again (`b-guard-on-4-call-ended.png`, no second `Recording requested`). | `Call during dictation: audioMode=1, state=Recording, samples=75075, decision=TRANSCRIBE_CAPTURED`; `stopped as by Stop, surface=app`; `Stop sound skipped: a call stopped the dictation` |
| `f-guard-on-keyboard-*` | Keyboard dictation in Dictus's feedback form, the clip plays, the call rings 4.9 s in. The keyboard stops as with ✓ and inserts the text. The last screenshot shows Dictus's recording screen: the app brings it to the front while a keyboard dictation runs inside Dictus itself (#237), so the field is behind it; the insertion is in the log. | `decision=TRANSCRIBE_CAPTURED`; `stopped as by ✓, surface=keyboard`; `Stop sound skipped`; `Dictation inserted: … committed=true` |
| `c-guard-on-too-short-*` | Call seen 0.45 s into an app dictation, 0.34 s of audio. The stop is ✓'s, which keeps 300 ms after it (#516): 0.72 s are transcribed, silence, « Aucun mot détecté ». `c0-*`: an earlier try where the call was seen with 0.51 s of audio (`samples=8190`, `TRANSCRIBE_CAPTURED`, same end). | `samples=5460, decision=DISCARD_TOO_SHORT`; `No words detected notice shown: surface=app` |
| `d-guard-on-transcribing-*` | Stop tapped after the clip, the call rings during « Transcription… ». The transcription runs to its end (Tiny's output was a non-speech tag, so « Aucun mot détecté »). | `Call during dictation: … state=Transcribing, samples=0, decision=LET_TRANSCRIPTION_FINISH`; `Transcription pipeline done` |

## Switch off

| Files | What happens | Key lines |
|---|---|---|
| `e-guard-off-start-during-call-*` | Call ringing, « Nouvelle dictée »: the dictation starts during the call, as on `develop` (`e-guard-off-start-during-call.png`, timer at 0:02 under the incoming-call banner). | `Dictation call guard: off`; `Recording requested: source=app` |
| `b-guard-off-*`, `e-b-guard-off-dictus-logcat.txt` | Same run as `b-guard-on`: the call rings 4.8 s in and nothing happens; still recording at 0:18 after `gsm cancel` (`b-guard-off-4-call-ended.png`), stopped by a tap at 19 s. | no `Call during` line; `Stop tapped: surface=app, t+=19002ms` |

## Scripts

`scripts/dump.sh` (telephony and audio state), `scripts/scen-b.sh` (the (b) run). Paths are the session's own.

## Not proven here

A real carrier call and a VoIP call on the Pixel; the keyboard sentence in French on a French system; the missing stop sound by ear (the emulator runs muted; the log line is the evidence).

## Rerun after the review fixes (`emulator/r2/`)

APK `1.5.0-352-g1718eca7-dirty`, i.e. the tree of `a85bd024` (CodeRabbit's three fixes: the watcher reads the switch on every turn, the fallback stop belongs to its take, a late surface stop joins the fallback's, and the switch is read synchronously on a start that comes before its first load). Same AVD, clip and call.

| Files | Switch | What happens | Key lines |
|---|---|---|---|
| `a-*` | on | App process stopped by the preference write; the call rings; Dictus is launched and « Nouvelle dictée » is tapped right away: refused, iOS sentence on screen | `App start refused: a call holds the microphone, notice shown` |
| `b-guard-on-*` | on | Same as the first run: stopped as by Stop 4.7 s in, no stop sound, « Résultat »; the service's fallback did not fire | `decision=TRANSCRIBE_CAPTURED`, `stopped as by Stop, surface=app`, `Stop sound skipped`; no `no surface stopped it` |
| `b-guard-off-*` | off | Unchanged: still recording at 0:18 after the call, stopped only by a tap | `Dictation call guard: off`; no `Call during` line; `Stop tapped: surface=app, t+=18787ms` |
