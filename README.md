# Proof for PR #538 (#485, silence auto-stop)

`485-silence-auto-stop-emulator.mp4`, 76 s, AVD `dictus_api35` (API 35, x86_64), debug build `1.5.0-388-g02b50813` (after the CodeRabbit review fixes), model Tiny, French. The audio is the espeak clip `fr-bonjour-test.wav` (3.6 s) played into the PipeWire virtual microphone (`emulator-mic.sh`); after it the microphone is silent. The host field is « First name » in Contacts › Create contact, typed by the Dictus keyboard.

1. **Setting ON**: each take opens on Réglages › Transcription, where « Arrêt après 2 s de silence » is switched on. Mic tapped, clip played: the dictation stops by itself, then « Transcription… », then the text is inserted into the field. Logs, 2026-12-14:
   - `17:45:19.983 Silence auto-stop: on`
   - `17:45:35.158 Silence after speech: auto-stop, source=KEYBOARD, silenceMs=2000`
   - `17:45:35.159 Silence after speech: stopped as by ✓, surface=keyboard`
   - `17:45:35.545 confirmAndTranscribe: model=tiny, engine=WHISPER, language=fr`
   - `17:45:49.188 Dictation inserted: length=38, committed=true`
2. **Setting OFF**: the switch is turned off (`17:46:09.230 Silence auto-stop: off`), then the same clip, and nothing stops. Still « Listening… » at 00:20, field empty, no `Silence after speech` line. Cancelled with ✕ (`17:46:38.363 Recording cancelled, samples discarded`).

The wording is Tiny reading a synthetic voice on the emulator (#156). Text quality is not what this proves. A Pixel test with a real voice is still needed.

Earlier version of this proof (build `1.5.0-369-gafa6aae7`): commit f60ffd3a on this branch.
