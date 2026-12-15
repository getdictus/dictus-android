# Proofs for PR #539 (#428)

Emulator dictus_api35, Tiny, libre debug x86_64, head 05aed14e.

- `pr539-voice-note-keyboard-fgs.mp4`: head f8fb7432, the transcription under the foreground service (review round). `dumpsys` during the run: `isForeground=true foregroundId=428 types=0x00000001` (dataSync), then gone when the run ended.
- `pr428-voice-note-keyboard.mp4`: head 05aed14e, first round.

## Head 6e7eab71: no debug switch, queue drop on read (15/12)

`debug_voice_notes_in_history` unset (the key no longer exists), Pro forced, Tiny.

- `pr539-history-always-on.mp4`: share → "Just once" → home screen stays → silent notification, then gone → reader opens by itself (with "Open in Dictus") → Insert → History shows the shared note.
  - Log: `Voice note finished: id=76dbf23e … savedToHistory=true, offeredToKeyboard=true`, then `VoiceNoteTranscriptionService: Voice note service stopped: run ended`.
  - Foreground service sampled 14 times every 0.7 s during the run: `isForeground=true foregroundId=428` in 9 samples (the run), nothing after.
  - `run-as` after Insert: `queue.json notes=0`, `audio/` empty; `transcription_history` rows for 76dbf23e: 1, source SHARED_FILE, read.
- `pr539-history-off-queue-drop.mp4`: History switched off (`pro_history_enabled=false`) → share → reader opens (no "Open in Dictus") → Insert.
  - Log: `Voice note finished: id=0aebf6bb … savedToHistory=false, offeredToKeyboard=true`.
  - `run-as` after the transcription, before the keyboard: `queue.json notes=1 done=1 ids=['0aebf6bb']`, `audio files=0`.
  - Keyboard shows the page: `KeyboardVoiceNoteReceipts: Voice note read in the keyboard: id=0aebf6bb, leftQueue=true`.
  - `run-as` right after: `queue.json notes=0 done=0`, `audio files=0`. The note is still offered in the keyboard (Insert works).
