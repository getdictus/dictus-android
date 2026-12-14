# Proof for PR #538 (#485, silence auto-stop)

`485-silence-auto-stop-emulator.mp4`, 2 min, AVD `dictus_api35` (API 35, x86_64), debug build `1.5.0-369-gafa6aae7`, model Tiny, French. The audio is the espeak clip `fr-bonjour-test.wav` (3.6 s) played into the PipeWire virtual microphone (`emulator-mic.sh`); after it the microphone is silent. The host field is « First name » in Contacts › Create contact, typed by the Dictus keyboard.

1. **Setting ON** (Réglages › Transcription › « Arrêt après 2 s de silence »). Mic tapped, clip played: the dictation stops by itself, then « Transcription… », then the text is inserted into the field. Logs, 2026-12-14:
   - `12:18:06.595 Recording requested: source=keyboard`
   - `12:18:12.108 Silence after speech: auto-stop, source=KEYBOARD, silenceMs=2000` (0.3 s lead-in + 3.6 s clip + 2 s of silence)
   - `12:18:12.109 Silence after speech: stopped as by ✓, surface=keyboard`
   - `12:18:26.339 Dictation inserted: length=36, committed=true`
2. **Setting OFF**: the same clip, then nothing stops. Still « Listening… » 16 s later, field empty, no `Silence after speech` line. Cancelled with ✕ (`Recording cancelled, samples discarded`).

The wording (« Bonjour, Merci à ta test, Ludicati. ») is Tiny reading a synthetic voice on the emulator (#156). Text quality is not what this proves. A Pixel test with a real voice is still needed.
