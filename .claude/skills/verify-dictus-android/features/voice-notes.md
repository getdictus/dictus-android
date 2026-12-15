# Voice notes transcription

A voice message or an audio file shared to Dictus from another app is transcribed on the phone, in the background; the transcript reaches the Dictus keyboard, whose reader inserts it. Pro only, as on iOS.

- **ID:** `voice-notes`
- **Tier:** Pro (`ProStatus.isPro`; nothing is sold on Android yet, so in practice the Debug build's « Forcer Dictus Pro »)
- **Android status:** partial — no Smart Mode after the transcription, no voice-note language setting (the dictation language is used)
- **Screens:** `share.voice-note`, `sys.notification.voice-note`, `kbd.voice-note-reader`, `app.pro.voice-notes`, `app.voice-note.result` — see [screens.md](screens.md)

## Sub-features

- `voice-notes.share-in`: Partager → « Transcrire avec Dictus » from any app sharing `audio/*` or `application/ogg` (WhatsApp, Telegram, Signal, Fichiers), one file or up to ten. Dictus is in the share sheet only while the user has Pro (iOS lists it always and refuses inside). — present
- `voice-notes.transcribe`: the file is decoded to 16 kHz mono (Ogg / Opus, WebM, MPEG-4 / AAC, MP3, WAV, FLAC, AMR), cut into 45 s pieces, transcribed with the active model, oldest note first; refused over 10 minutes or as a video. — present
- `voice-notes.after-mode`: — absent (no Smart Mode on Android)
- `voice-notes.language`: — partial: the dictation language of Réglages → Langue is used (iOS has its own setting, automatic by default)
- `voice-notes.reader` (#428): the reader takes the whole keyboard (✕, « 1:42 », language badge, page dots, bin; the text, swipe between notes, newest first; « Ouvrir dans Dictus », « Insérer »). It opens by itself at the next keyboard appearance, once per note, never during a dictation or over the emoji picker or the panel. A note that lands while the keyboard is on screen makes ☰ glow (blue ring and lines) with one light haptic, never the reader. While ☰ glows its tap opens the reader. A note stays 15 minutes after its last use (page shown, inserted), or 15 minutes after its transcript if never used. — partial: iOS's ☰ tap always opens the reader (empty state « Aucune note vocale récente » included) and the panel moved to a long press; on Android the ☰ tap keeps cycling the language when no note waits. « Ouvrir dans Dictus » shows only for a note the History took (no screen in the app holds the others since « Messages vocaux » went).
- `voice-notes.insert`: « Insérer » types the whole transcript at the cursor and closes the reader; nothing is ever inserted on its own; the note stays insertable for its 15 minutes. — present
- `voice-notes.delete`: the reader's bin takes the note out of the keyboard only (it stays in the History), no confirmation; the reader moves to the next page, or to its empty state. Deleting the note's History row also takes it out of the keyboard. — present
- Voice notes in the History (#429, iOS `TranscriptionRecord.source == .sharedFile`, no iOS map ID of its own): in every build, no switch. With the History available (Pro and its switch on), a transcribed note is saved in the History (`Voice note finished: … savedToHistory=true`) and leaves the queue: its row carries a waveform (`history_voice_note_<id>`, content description « Message vocal »), search finds it, a tap opens « Message vocal » with its transcript card (`voice_note_result`). Opening it there, or showing or inserting it in the keyboard reader, reads it. History off or no Pro: nothing is written to the History (`savedToHistory=false`); the note stays in the queue (`files/voice_notes/queue.json`) until the keyboard reader shows or inserts it, which drops it from the queue with its audio, as iOS (#428). — present
- `voice-notes.toggle`: « Messages vocaux » switch, Réglages → `Dictus Pro` → `Messages vocaux`. — present
- `voice-notes.progress-activity`: iOS-only (N/A). Android shows a silent ongoing notification instead while a note is transcribed (`sys.notification.voice-note`, *Android-only*), removed when the run ends. It is the notification of the foreground service (`VoiceNoteTranscriptionService`, dataSync) that keeps the process alive during the run, where iOS takes a background task.

## How to get to it (user POV)

1. With Pro, in WhatsApp (or Files), share a voice message → « Transcrire avec Dictus ». The share closes; Dictus does not come to the front. A notification « Transcription d’un message vocal… » shows while it is transcribed.
2. Back in the conversation, tap the text field: the Dictus keyboard opens on the reader, with the transcript. « Insérer » types it; ✕ closes the reader and ☰ keeps glowing while the note is offered.
3. The switch: Réglages → « Dictus Pro » → « Messages vocaux », as on iOS. Réglages has no Messages vocaux row of its own.

## Driving it with Argent

Preconditions: Launch and Doctor OK, a Debug build, a model on disk. Note whether « Forcer Dictus Pro » is on: it must be the same at the end.

- **Pro.** Réglages → « Développeur » → `Forcer Dictus Pro` on. → Réglages → `Dictus Pro` lists the `Messages vocaux` card (`pro_hub_feature_voice_notes`).
- **Share.** Push a clip and share it with an explicit intent (no messaging app needed):
  `adb push fr-beau-paris.ogg /sdcard/Download/` then `adb shell am start -a android.intent.action.SEND -t audio/ogg --eu android.intent.extra.STREAM file:///sdcard/Download/fr-beau-paris.ogg --grant-read-uri-permission` and pick « Transcrire avec Dictus » in the chooser. A `file://` URI needs the storage permission Dictus does not have: share from Files (`content://`) when that fails.
- **Result.** The chooser closes, Dictus stays behind. Wait for `Voice note finished: … chars=N, savedToHistory=…, offeredToKeyboard=true` (counts only), then focus a text field with the Dictus keyboard: the reader (`voice_note_reader`) opens; `Keyboard voice notes: readerOpened source=appearance` in the log. The reader lives in the IME window: uiautomator does not see it, use screenshots.
- **Clean up.** The reader's bin on each test note, put « Forcer Dictus Pro » back.
- **Proof.** The reader in a screenshot, the inserted text in the field, the log lines.

## Gotchas

- Without Pro, Dictus is absent from the share sheet: an empty chooser is the expected result, not a failure.
- The transcription runs in the foreground service `VoiceNoteTranscriptionService` (dataSync, the progress notification), started by the share. Without it (a start Android refused, or a run resumed after the process died) it runs in the app's process alone: the Dictus keyboard being the active keyboard keeps the process up. Killing the app stops it either way, and the note starts again the next time the process starts (the keyboard opening is enough). Out of its dataSync time (Android 15+) the service stops and the queue keeps what is left.
- A keyboard dictation started during a note waits for the current 45 s piece to finish.
