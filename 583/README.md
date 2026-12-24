# Proofs for #583: hesitation sounds removed from every dictation (#582)

- Head: `00720d5f94e55d8a8372559a6f740386d21d8b8d`, APK sha256 `53a0f061846cabaeaaa76fe39eb9d4c350e93100116d569d33eb36d3d9c66071`
- Before: `develop` `fdc76fb92ae6e71aff71258a358dce9a50bd102a`, APK sha256 `6c2359fae9bfd87c6a8931565319b763c64c5a0fd2fb5b52e3996886d8f4a944`

Real dictations on an API 35 emulator, with Parakeet 0.6B v3. The voice is synthetic (espeak-ng), played into the emulator's virtual microphone. Same clip, same emulator session for both builds. "Engine text" is read from the debug log, before any text pass.

| Clip | Build | Engine text | Text on screen | Capture |
| --- | --- | --- | --- | --- |
| French | develop | Uh, bonjour, je pense, uh, que nous. | Uh, bonjour, je pense, uh, que nous. | `fr-develop.png` |
| French | head | Uh, bonjour, je pense, euh, que nous parlez. | Uh, bonjour, je pense, que nous parlez. | `fr-head.png` |
| English | develop | Um, I would like uh a coffee, um, maybe tomorrow. | Um, I would like uh a coffee, um, maybe tomorrow. | `en-develop.png` |
| English | head | Um, I would like uh a coffee. Um, maybe tomorrow. | I would like a coffee. Maybe tomorrow. | `en-head.png` |
| Sounds only | head | Um uh um | none: « Aucun mot détecté » | `only-sounds-head.png` |

## How to read it

- The engine does not write the same clip the same way twice, so compare each screen with the engine text on its own line, not develop with head.
- The French pair is the weaker one. On develop the engine wrote both sounds as the English "uh"; on head it wrote one "Uh" and one "euh". The "euh" went. The "Uh" stayed: English sounds stay in a French text, as on iOS.
- The end of the French sentence ("que nous partons demain matin") is lost or misheard in the engine text of both builds. The new pass did not remove it.
- « Aucun mot détecté » was not captured on develop.

An earlier session stopped partway: the app froze while loading the model, before any dictation, on this head. Develop also froze in that session. It is not counted here.

## iOS tests

40 of 40 covered, from `HesitationSoundsTests.swift` at `dictus-ios` develop `5cfb7f02`: 38 ported under the same names in `HesitationSoundsTest.kt`. The other two are behaviour tests in `DictationTranscriberTest.kt`: `testTheTranscriptKeepsTheEngineText`, and `testTheCoordinatorRunsItOnceBetweenTheNumbersAndTheSplit`, which reads the Swift source on iOS. None missing.

## Files

`results.json` holds the raw readings, `clips/` the three synthetic clips. Not covered: a physical phone, a real voice, Whisper in the app.
