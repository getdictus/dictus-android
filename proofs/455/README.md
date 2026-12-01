# Proofs for #455 (issue #439)

« Coller la transcription », emulator `dictus_api35`, x86_64 debug build of 8723279c, Tiny, virtual mic (`fr-bonjour-test.wav`), host Contacts « Create contact ». System language English, so the pill reads « Paste transcription ».

| Board | Moment | Log |
|---|---|---|
| `01-transcription.png` | Switch on: dictation in Company, ✓, « Transcribing… » | `Recording stopped: … transitioning to Transcribing` |
| `02-pilule-autre-champ.png` | User moved to First name: nothing typed, pill | `Dictation not typed, offered as the paste pill: reason=different-field chars=39` |
| `03-pilule-touchee.png` | Tap on the pill: text at the cursor, Undo | `Recovered transcription pasted: outcome=inserted chars=39` |
| `04-pilule-apres-home.png` | Home during the transcription, back via Recents: field unchanged, pill | `reason=off-screen chars=29` |
| `05-cas-normal.png` | Stay in the field: inserted, no pill | `Dictation inserted: … committed=true` |
| `06-interrupteur-eteint.png` | Switch off, same gesture as 02: typed into First name (develop's behaviour) | `Dictation inserted: … committed=true` |

iOS column empty: no capture of the pill was published (PR getdictus/dictus-ios#1100, issue #881, no proofs branch). `raw/` holds the full-size emulator captures.
