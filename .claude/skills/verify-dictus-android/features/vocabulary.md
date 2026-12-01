# Custom vocabulary

The user teaches Dictus how a term is spelled and how the engine mishears it; every dictation then has the misheard forms rewritten into the user's spelling before it is inserted. Pro only, as on iOS.

- **ID:** `vocabulary`
- **Tier:** Pro (`ProStatus.isPro`; nothing is sold on Android yet, so in practice the Debug build's « Forcer Dictus Pro »)
- **Android status:** partial — suggestions without the step 2 section « Vos orthographes, écrites autrement » (next PR), no onboarding scene
- **Screens:** `app.pro.vocabulary`, `app.pro.vocabulary.term-editor`, `app.pro.vocabulary.suggestions` — see [screens.md](screens.md)

## Sub-features

- `vocabulary.add`: « Ajouter un terme » opens « Nouveau terme »: « L’orthographe correcte » and « Ce que Dictus écrit à la place » (variants separated by commas). A term saved alone lists as « En attente d’erreurs à corriger » and replaces nothing. A term already stored is refused (« Ce terme est déjà dans votre vocabulaire. »); 200 terms at most. — present
- `vocabulary.add` from History: Historique → an entry → long-press a word → « Ajouter au vocabulaire » opens « Nouveau terme » on the detail, the selection in « Ce que Dictus écrit à la place » (surrounding punctuation dropped) and the cursor in « L’orthographe correcte ». A term already stored is not refused there: « Déjà dans votre vocabulaire. Cette variante y sera ajoutée. » (orange when that term is switched off). The item is absent without Pro or with the switch off. — present (#210, iOS #723)
- `vocabulary.edit`: tap a term, « Modifier ». — present
- `vocabulary.delete`: swipe a term to the left. — present (iOS also has an « Edit » mode; Android has the swipe only)
- `vocabulary.reset`: « Réinitialiser le vocabulaire », then « Oublier N termes ». — present
- `vocabulary.suggestions`: « Analyser mes transcriptions » opens « Suggestions depuis l’historique » (#211): « Des mots que vous tapez et que Dictus écrit autrement » (a word the keyboard learned, written differently by the engine; « Ajouter » prefills the term and « Écrit : … » as variants), then « Absents du dictionnaire, vus dans plusieurs dictées » (an unknown word in two dictations or more; « Ajouter » prefills the variants only). One numbering across both. « Ignorer » hides a suggestion for good. When the term is already stored, the sheet adds the variants to it (« Déjà dans votre vocabulaire… »). — present
- `vocabulary.term-variants`: the suggestions sheet's first section on iOS (step 2, `VocabularyPairGenerator`, « Accepter » with a review sheet). — absent (next PR after #211)
- `vocabulary.apply`: every dictation (app and keyboard) has its variants replaced, after the non-speech tags are dropped and before the full stop is added. — present
- `vocabulary.toggle`: « Vocabulaire » switch at the top of the screen; off keeps the terms (dimmed, inert) and replaces nothing. Each term also has its own switch. — present

## How to get to it (user POV)

1. With Pro: Dictus → Réglages → « Dictus Pro » → « Vocabulaire », as on iOS. Réglages has no Vocabulaire row of its own.
2. « Ajouter un terme », type the spelling and how Dictus writes it, « Enregistrer ».
3. Dictate the misheard form: the inserted text carries the spelling.

## Driving it with Argent

Preconditions: Launch and Doctor OK, a Debug build. Note whether « Forcer Dictus Pro » is on: it must be the same at the end.

- **Pro.** Réglages → scroll → « Développeur » → `Forcer Dictus Pro` on. → Réglages shows the `Dictus Pro` row at the top.
- **Open.** Tap `Dictus Pro`, then the `Vocabulaire` card (`pro_hub_feature_vocabulary`). → the switch `Vocabulaire`, « Vos termes », `Ajouter un terme` (`screen.sh app.pro.vocabulary`).
- **Add.** Tap `Ajouter un terme`, type the term and a variant, tap `Enregistrer`. → the row with « Remplace : … » (`screen.sh app.pro.vocabulary.term-editor` before saving).
- **Apply.** Dictate the variant from Accueil → `Nouvelle dictée`: the result carries the term. The log line `vocabularyApplied: enabled=yes entries=N replacements=1` (counts only) proves the pass ran.
- **Suggestions.** Needs a History: seed it (see Gotchas), then `Analyser mes transcriptions` (`vocabulary_analyze`). → the rows `vocabulary_suggestion_<rank>` with `_add` / `_ignore` (`screen.sh app.pro.vocabulary.suggestions`). The log line `Vocabulary suggestions mined: records=N learned=N languages=N shown=N paired=N ms=N` (counts only) proves a run.
- **Clean up.** Delete the term by swiping it left, put « Forcer Dictus Pro » back.
- **Proof.** The tree with the row, the dictation's result text and the `vocabularyApplied` log line.

## Gotchas

- Pierre's Pixel holds no vocabulary: add only a test term and delete it before leaving.
- Without Pro the hub and its card are out of reach; with Pro and the switch off, the screen shows the terms dimmed and `vocabularyApplied: enabled=no`.
- The emulator proves `vocabulary.apply` with the French clip `fixtures/audio/fr-beau-paris.wav` (« Il fait beau aujourd'hui à Paris. »): the term `Lutèce` with the variant `Paris` turns the result into « … à Lutèce. ».
- Seeding the suggestions on the emulator without dictating: stop the app, then insert rows into `transcription_history` (`databases/transcription_history.db`, columns `text, requestedLanguage, durationMillis, modelKey, provider, createdAtEpochMillis`) with `run-as dev.pivisolutions.dictus sqlite3` if present, or push a prepared copy of the database; add learned words to `personal_dictionary` by typing them twice with the Dictus keyboard. History needs Pro too (#202). Restore both after.
- The « known word » test uses the keyboard's spellcheck tries (`*_spellcheck.dict`) of the History's languages, the active one and English, plus the learned words: a word missing from them is « unknown », even a correct French one, so a small history can show ordinary words in the second section.
