# Dictus Android feature map

Every user-facing feature of Dictus Android, one file each, with **the same IDs as the iOS map** (`getdictus/dictus-ios`, `.claude/skills/verify-dictus-ios/features/`, develop at `685b4b2`). An ID names what the user gets, never a module, a composable or a class, so both platforms compare line by line. An ID never changes once published; a feature that goes away keeps its ID retired. A feature that exists only on Android gets a new ID in the same format, marked *Android-only*.

Each feature file has the same four sections: **Sub-features** (each with its stable ID and its Android status), **How to get to it (user POV)**, **Driving it with Argent** (the recipe, with the helpers of `../SKILL.md`), **Gotchas**. Screens are mapped in [screens.md](screens.md), captures in [`../screens/`](../screens/).

## Baseline preconditions

- Pierre's Pixel 4 (`99071FFAZ00EBN`, LineageOS, French), unlocked, on USB; the `.pixel-lock` taken by this session (`helpers/lock.sh acquire`: one token per session, see `../SKILL.md` → Launch).
- `launch.sh` printed `READY`, `doctor.sh` printed `DOCTOR OK`: debug build of the current branch installed with `adb install -r` (data kept), Dictus is the default IME, `RECORD_AUDIO` granted, onboarding completed, at least one model downloaded (Small Q5 at the time of writing).
- Pierre's data stays as it is: his notes (including the « bonjour » ones), his active model, his settings (transcription language `Automatique`). A journey types only into a scratch note it creates and deletes.
- What a journey cannot reach without wiping data (onboarding, a download in progress) is reported as not driven, with the precondition; the data is never cleared to reach it.

## Driving conventions

- Argent is the only driver (`mcp__argent__*`, device id `99071FFAZ00EBN`). Coordinates come from the tree Argent returns, never from guesses.
- Select by French label or content description (no resource-ids in this app); the handles are listed in `../SKILL.md` → Drive.
- Inside the keyboard, type by tapping the Dictus keys; `mcp__argent__keyboard` sends `adb input text` and bypasses the keyboard.
- Start every assertion from a log mark (`M=$(helpers/log.sh mark)`) and wait on the line (`helpers/log.sh wait '<regex>' 15 "$M"`).
- Leave every setting as found; a picker is captured, then closed with system back without choosing.

## Proof and skip reporting

- Capture the user action and the resulting state: a screenshot before, one after (`helpers/evidence.sh <name> "$M"`), the log line that proves the action, and the side effect (the field's value in the tree, the file on the device).
- Record the feature ID and the entry point with every artifact (name the file `<NN>-<feature-id>-<step>`).
- An unreachable path is reported with the command attempted and the unmet precondition. A skipped entry point is never reported as verified through a different path.
- Evidence lives in `/home/pierre/Dev/dictus-proofs/verify-dictus-android/<run-id>/`, never in the repository. Only screen-map captures go in `../screens/`.

## Feature entry contract

Each feature file starts with an H1 title and one paragraph describing the user-visible behaviour, then a short metadata list (ID, tier, Android status, screens), then exactly four H2 in this order:

1. `Sub-features`: short IDs with one line each, ending with the Android status (present / partial: what is missing / absent / iOS-only); Android-only ones are marked *(Android-only)*.
2. `How to get to it (user POV)`: every user entry point.
3. `Driving it with Argent`: starts with `Preconditions:`, then labelled bullets pairing each user action with an exact call or helper and its observable result, ending with a **Proof.** bullet.
4. `Gotchas`: traps that waste or invalidate a run, including what the Pixel cannot show and what would touch Pierre's data.

Implementation details stay out of the map: only user paths, stable handles, required state, commands and observable proof.

## Features

**Tier on Android.** Nothing is sold on Android yet: `libre` has no purchase flow (`NoPurchaseProUnlocker`), and `playstore`'s Google Play Billing (#5) waits behind the debug switch `debug_play_billing_enabled` for the Play Console's products. The Pro entitlement exists since #3 (`ProStatus.isPro`, the paid half or, in a Debug build only, Réglages → « Développeur » → « Forcer Dictus Pro », iOS #460) and the custom vocabulary (#203, #208) and the shared voice notes (#204) read it. The visibility switch is `PremiumFlags.HISTORY_VISIBLE = false` (`core/.../premium/PremiumFlags.kt`), which hides history entirely (no entry point, no route, nothing recorded). Everything else that exists is **Free**. When iOS sells a feature Android ships free, the table says "Free (Pro on iOS)" (no such case today); iOS Pro features absent on Android say "Pro on iOS — absent".

| ID | Feature | Tier | Android status | Drivable on the Pixel |
| --- | --- | --- | --- | --- |
| [`dictation.keyboard`](dictation.keyboard.md) | Dictation from the keyboard | Free | present | Yes — start + cancel proven on the Pixel (2026-10-20); ✓ records the room |
| [`dictation.in-app`](dictation.in-app.md) | Dictation inside the app | Free | present | Screens yes; opening the recorder records at once; its single ✕ cancels (#243) |
| [`models.transcription`](models.transcription.md) | Transcription models | Free | present | Browsing yes; no download/delete on Pierre's phone |
| [`typing.autocorrect`](typing.autocorrect.md) | Autocorrect and suggestions | Free | present | Yes, keys by coordinate in a scratch note; the undo chip step on a test device only |
| [`typing.learned-words`](typing.learned-words.md) | Learned words | Free | present | No on Pierre's Pixel (learning and reset both change his dictionary): test device only |
| [`typing.swipe`](typing.swipe.md) | Swipe typing | Free | partial (debug only, #432) | No: a debug switch, emulator or test device only |
| [`keyboard.languages`](keyboard.languages.md) | Keyboard languages and layouts | Free | partial | Yes (cycle a full turn) |
| [`keyboard.emoji`](keyboard.emoji.md) | Emoji | Free | partial | Yes |
| [`feedback.sounds-haptics`](feedback.sounds-haptics.md) | Sounds and haptics | Free | present | Settings only; no sound or vibration captured |
| [`vocabulary`](vocabulary.md) | Custom vocabulary | Pro | partial | Yes with « Forcer Dictus Pro » (Debug build), from the Dictus Pro hub; add a test term and delete it |
| [`voice-notes`](voice-notes.md) | Voice notes transcription | Pro | partial | Yes with « Forcer Dictus Pro » (Debug build); share a test clip, insert it from the keyboard reader, delete it with the reader's bin |
| [`pro.subscription`](pro.subscription.md) | Dictus Pro purchase and hub | Pro | partial | Hub yes with « Forcer Dictus Pro »; paywall in a `playstoreDebug` build with `debug_play_billing_enabled`; no purchase (no product, Pierre's test account) |
| [`onboarding`](onboarding.md) | Onboarding | Free | partial | No: needs a fresh install (data wipe forbidden) |
| [`diagnostics.logs`](diagnostics.logs.md) | Debug logs and diagnostics | Free | present | Yes (never « Effacer », never send) |
| [`appearance`](appearance.md) | Appearance: theme, interface language | Free | Android-only | Pickers only |

Not in the map as files, on purpose: the iOS features absent on Android (`smart-modes`, `history`) and those that only make sense on iOS (`dictation.return-to-app`, `polish`, `live-activity`). They keep their row in the table below. `history` is the special case: implemented and unit-tested, and since #202 behind the Pro entitlement (`HistoryAvailability`): reachable in a Debug build under « Forcer Dictus Pro ». The debug-only `TestSurfaceScreen` is not reachable from any route and is not a feature.

## All IDs

Every iOS ID (the 186 of the iOS « All IDs » table, same order: 18 features, 116 sub-features, 52 screens; `dictation.hesitations` added on iOS by #1379; `kbd.accent-popup` added on iOS by #1046; `typing.delete-swipe` added on iOS by #1047; `kbd.numbers` and `kbd.symbols` added from iOS `develop` @ `61adacf` in #264, `typing.autocorrect-on-punctuation` added on iOS by #872, `typing.spatial-autocorrect` by iOS #1013, `typing.english-capital-i`, `typing.apple-dictionary` and `typing.english-contractions` by iOS #1112, #1113 and #1114), then the Android-only IDs. **Vocabulary.** *Free/Pro* is the tier: Free, Pro on iOS (absent on Android), or Pro (behind the entitlement, which only the Debug override grants today); N/A for iOS-only IDs. **Android status**: present, partial (with what is missing), absent, or iOS-only (N/A: the iOS keyboard-to-app hand-off and Full Access, return to the host app, Apple Intelligence, Dynamic Island, App Group). Statuses come from the code of `develop` at `f2b15c5`, checked on the Pixel for every screen marked "yes" in [screens.md](screens.md) (2026-10-20). **Android-only** is yes for an ID that exists only on Android, no otherwise.

| ID | Free/Pro | Android status | Android-only |
| --- | --- | --- | --- |
| [`dictation.keyboard`](dictation.keyboard.md) | Free | present | no |
| [`dictation.in-app`](dictation.in-app.md) | Free | present | no |
| `dictation.return-to-app` | N/A | iOS-only (N/A) | no |
| [`models.transcription`](models.transcription.md) | Free | present | no |
| `polish` | N/A | iOS-only (N/A) | no |
| `smart-modes` | Pro on iOS — absent | absent | no |
| `history` | Pro | partial — list, detail, delete, search, clear, 200-entry cap, switch; saved only for Pro with the switch on (#202). No locked Home hint (no paywall) | no |
| [`vocabulary`](vocabulary.md) | Pro | partial — no suggestions | no |
| [`voice-notes`](voice-notes.md) | Pro | partial — no Smart Mode, no voice-note language setting | no |
| [`typing.autocorrect`](typing.autocorrect.md) | Free | present | no |
| [`typing.learned-words`](typing.learned-words.md) | Free | present | no |
| [`keyboard.languages`](keyboard.languages.md) | Free | partial — panel and layout pills behind `debug_keyboard_panel` (#191), number row behind its switch (#135) | no |
| [`keyboard.emoji`](keyboard.emoji.md) | Free | partial — the keyboard bar disappears while picking (#139) | no |
| [`feedback.sounds-haptics`](feedback.sounds-haptics.md) | Free | present | no |
| `live-activity` | N/A | iOS-only (N/A) | no |
| [`onboarding`](onboarding.md) | Free | partial — no Pro scenes; What's new debug only (#442) | no |
| [`pro.subscription`](pro.subscription.md) | Pro | partial — entitlement and hub (#3, #207); Play Billing and the paywall in `playstore` behind the debug switch `debug_play_billing_enabled` (#5), no product in the Play Console yet; no trial | no |
| [`diagnostics.logs`](diagnostics.logs.md) | Free | present | no |
| `dictation.start` | Free | present | no |
| `dictation.stop` | Free | present | no |
| `dictation.cancel` | Free | present | no |
| `dictation.status` | Free | present | no |
| `dictation.undo-insert` | Free | present — « Annuler » pill in the single bar, 8 s (#137, #139) | no |
| `dictation.handoff` | N/A | iOS-only (N/A) | no |
| `dictation.requires-full-access` | N/A | iOS-only (N/A) | no |
| `dictation.device-gating` | Free | absent — no device is refused outright; only the models' RAM filter exists | no |
| `dictation.start-in-app` | Free | present | no |
| `dictation.copy-last` | Free | present | no |
| `dictation.download-prompt` | Free | present — Home card « Télécharger un modèle pour commencer », no « Nouvelle dictée » (#187) | no |
| `dictation.from-widget` | Free | absent — no widget | no |
| `dictation.hesitations` | Free | present — always on (#582) | no |
| `return.swipe-back` | N/A | iOS-only (N/A) | no |
| `return.auto-return` | N/A | iOS-only (N/A) | no |
| `models.catalogue` | Free | present | no |
| `models.recommended` | Free | partial — recommendation only in onboarding, no badge in Models | no |
| `models.download` | Free | present | no |
| `models.select` | Free | present | no |
| `models.delete` | Free | present | no |
| `models.retry` | Free | partial — « Réessayer » resumes the download (#131); no explicit deletion of a partial download | no |
| `models.languages` | Free | partial — no language sheet; only Parakeet 110M carries « Anglais uniquement » | no |
| `models.preparation` | Free | present — full-screen preparation screen in Models (#181), overlay in the recorder; the keyboard records during the load (#247) | no |
| `models.device-gating` | Free | present — RAM threshold, card greyed out with the reason (#121) | no |
| `polish.toggle` | N/A | iOS-only (N/A) | no |
| `polish.clean-up` | N/A | iOS-only (N/A) | no |
| `polish.in-keyboard` | N/A | iOS-only (N/A) | no |
| `polish.debug` | Free | present — « Transcription debug », five taps on « Version »; one polish-off event per dictation, as there is no polish on Android (#295) | no |
| `smart-modes.fan` | Pro on iOS — absent | absent | no |
| `smart-modes.structured` | Pro on iOS — absent | absent | no |
| `smart-modes.list` | Pro on iOS — absent | absent | no |
| `smart-modes.message` | Pro on iOS — absent | absent | no |
| `smart-modes.summary` | Pro on iOS — absent | absent | no |
| `smart-modes.translate` | Pro on iOS — absent | absent | no |
| `smart-modes.pin` | Pro on iOS — absent | absent | no |
| `smart-modes.toggle` | Pro on iOS — absent | absent | no |
| `history.list` | Pro | present — the oldest entries are dropped beyond 200 on insertion (#202); a pull down closes the screen when the finger lifts (a cancelled touch closes nothing), past 96 dp or from 24 dp with a flick faster than 1000 dp/s, in every state (list, empty, loading, error); the screen does not follow the finger (iOS sheet does, #311) | no |
| `history.search` | Pro | present — « Rechercher dans les transcriptions », case- and accent-insensitive, « Aucun résultat » (#202) | no |
| `history.delete` | Pro | present | no |
| `history.detail` | Pro | present — copy, share; the text is selectable, and the selection toolbar offers « Ajouter au vocabulaire » after Copy when the vocabulary is available (Pro and its switch); it opens « Nouveau terme » on the detail with the selection as the variant, and merges into a term already stored (#210, iOS #723) | no |
| `history.clear` | Pro | present — Réglages → Transcription → « Effacer l’historique » with the count, as on iOS, shown while entitled or while something is saved, history or transcription debug log, Pro or not (iOS #906); « Tout supprimer » empties both; also on the History screen (Android-only), same two stores; confirmation « Tout supprimer » / « Annuler » (#202) | no |
| `history.toggle` | Pro | present — at the top of the history opened from the Pro hub; off: entries kept, dimmed and locked, nothing new saved (#202) | no |
| `history.home-entry` | Pro | present — « Balayez pour l’historique » and the swipe, for a user entitled to the history (#202); on release the swipe opens History past 60 dp, or from 20 dp with a flick, as iOS HomeView (#311); no locked hint (no paywall) | no |
| `vocabulary.add` | Pro | present | no |
| `vocabulary.edit` | Pro | present | no |
| `vocabulary.delete` | Pro | present — swipe only, no Edit mode | no |
| `vocabulary.reset` | Pro | present | no |
| `vocabulary.suggestions` | Pro on iOS — absent | absent | no |
| `vocabulary.apply` | Pro | present | no |
| `vocabulary.toggle` | Pro | present | no |
| `voice-notes.share-in` | Pro | present — the share target exists only with Pro | no |
| `voice-notes.transcribe` | Pro | present | no |
| `voice-notes.after-mode` | Pro on iOS — absent | absent | no |
| `voice-notes.language` | Pro | partial — the dictation language is used, no setting of its own | no |
| `voice-notes.reader` | Pro | partial — the reader opens by itself once per note and from ☰ while it glows; iOS's ☰ tap always opens it (empty state included), Android's ☰ tap keeps cycling the language when no note waits (#428) | no |
| `voice-notes.insert` | Pro | present — « Insérer » in the keyboard reader (#428) | no |
| `voice-notes.delete` | Pro | present — the reader's bin takes it out of the keyboard; deleting its History row takes it out too (#428) | no |
| `voice-notes.toggle` | Pro | present | no |
| `voice-notes.progress-activity` | N/A | iOS-only (N/A) | no |
| `typing.suggestions` | Free | present | no |
| `typing.autocorrect-on-space` | Free | present | no |
| `typing.autocorrect-on-punctuation` | Free | present — `, . ; : ! ?` and Return, never `'` or `-`, as iOS #872 (#268); never inside an e-mail address or a URL (#332) | no |
| `typing.undo-correction` | Free | partial — ⌫ right after the correction; no chip in the bar | no |
| `typing.auto-full-stop` | Free | present — same rule as iOS `AutoFullStop`; ⌫ right after turns it back into one space (Android only); never in password fields | no |
| `typing.accents` | Free | present — long press, one-row strip, per-language lists in Apple's order (œ, æ, #406) | no |
| `typing.dead-keys` | Free | absent | no |
| `typing.autocorrect-toggle` | Free | present | no |
| `typing.contacts-and-replacements` | Free | partial — app and brand names (#397); personal dictionary shortcuts, behind « Raccourcis du dictionnaire personnel », off by default (#424); no contact names (no `READ_CONTACTS`) | no |
| `typing.delete-swipe` | Free | present — slide left from ⌫, one word per letter-key width, back right gives them back (#408, iOS #1047) | no |
| `typing.spatial-autocorrect` | Free | present — debug builds only, off by default (#385) | no |
| `typing.elision-letter` | Free | present — always on, as on iOS (#436); iOS sub-feature of `typing.autocorrect` (#1079), not in its « All IDs » table | no |
| `typing.acronym-after-elision` | Free | present — always on, with `typing.elision-letter` (#436); iOS #1108, not in its « All IDs » table | no |
| `typing.english-capital-i` | Free | present — debug builds only, off by default (#437) | no |
| `typing.english-contractions` | Free | present — debug builds only, off by default (#437) | no |
| `typing.apple-dictionary` | Free | partial — debug builds only, off by default; the system spell checker instead of `UITextChecker` keeps the words it knows, but Gboard's never gives a capital (#456) | no |
| `typing.auto-capitalization` | Free | present — shift armed at a sentence start, following the field's cap flags (behaviour of iOS `updateCapitalization`; the ID is not in the iOS map yet) | no |
| `learned-words.learn` | Free | present | no |
| `learned-words.reset` | Free | present — Réglages → Clavier, with confirmation (#194) | no |
| `keyboard.language-switch` | Free | present — tap on ☰ (FR→EN→ES→DE); with `debug_keyboard_panel` on, the tap opens the panel (#191) | no |
| `keyboard.layout` | Free | partial — one layout per language, QWERTZ for German (#134); no picker until #191 | no |
| `keyboard.number-row` | Free | absent | no |
| `keyboard.default-page` | Free | retired (#288) — the keyboard always opens on letters; iOS removes it in getdictus/dictus-ios#888, not shipped yet | no |
| `keyboard.transcription-language` | Free | present — « Suivre la langue du clavier » (default, #186), `Automatique` or a fixed language | no |
| `keyboard.open-app` | Free | present — long press on ☰ → Settings, back arrow or back gesture → the typing app (#416) | no |
| `keyboard.toolbar-paste` | Free | present — behind « Bouton Coller dans la barre », off by default (#420); not in the iOS map yet (iOS #634) | no |
| `keyboard.return-key-type` | Free | partial — glyph and action per `imeOptions`; no off state (no `enablesReturnKeyAutomatically` on Android) | no |
| `emoji.picker` | Free | present — iOS categories, bar at the bottom (#192); no skin tones | no |
| `emoji.recents` | Free | present — « Récents » (#192) | no |
| `emoji.search` | Free | present — French keywords, then English names (#192) | no |
| `emoji.back-to-letters` | Free | present | no |
| `sounds.toggle` | Free | present | no |
| `sounds.volume` | Free | present | no |
| `sounds.per-event` | Free | present | no |
| `haptics.toggle` | Free | present | no |
| `live-activity.standby` | N/A | iOS-only (N/A) | no |
| `live-activity.states` | N/A | iOS-only (N/A) | no |
| `live-activity.stop-standby` | N/A | iOS-only (N/A) | no |
| `live-activity.controls` | N/A | iOS-only (N/A) | no |
| `live-activity.toggle` | N/A | iOS-only (N/A) | no |
| `onboarding.welcome` | Free | present | no |
| `onboarding.language` | Free | present (#198) | no |
| `onboarding.keyboard-setup` | N/A | iOS-only (N/A) — Android equivalent: onboarding.ime-setup | no |
| `onboarding.apple-intelligence` | N/A | iOS-only (N/A) | no |
| `onboarding.pro-scenes` | Free | absent | no |
| `onboarding.smart-mode-pick` | Free | absent | no |
| `onboarding.model-download` | Free | present | no |
| `onboarding.microphone` | Free | present | no |
| `onboarding.first-dictation` | Free | present | no |
| `onboarding.stop-standby` | N/A | iOS-only (N/A) | no |
| `onboarding.completion` | Free | present | no |
| `onboarding.resume` | Free | partial — survives process death, not a force stop | no |
| `onboarding.whats-new` | Free | partial (debug only, #442) — sheet after an update and Réglages › Nouveautés, behind `debug_whats_new_visible` | no |
| `pro.hub` | Pro | partial — hub for a Pro user: history, vocabulary and voice notes cards (iOS also lists Smart Modes first, absent here, #205), Debug notice, legal links; no membership card or trial block (no purchase channel, no trial) (#207). Reached from Réglages → `Dictus Pro` in a Debug build under « Forcer Dictus Pro » | no |
| `pro.paywall` | Pro | partial — `playstore` with `debug_play_billing_enabled` on (#5): iOS layout, prices from Play; shows « produits indisponibles » until the Console has the products | no |
| `pro.restore` | Pro | partial — `playstore` with `debug_play_billing_enabled` on (#5): « Restaurer les achats » and the launch read (`queryPurchasesAsync`) | no |
| `pro.trial` | Pro on iOS — absent | absent | no |
| `pro.trial-end` | Pro on iOS — absent | absent | no |
| `pro.demo` | Pro on iOS — absent | absent | no |
| `diagnostics.log-view` | Free | present | no |
| `diagnostics.log-export` | Free | present | no |
| `diagnostics.app-group-check` | N/A | iOS-only (N/A) | no |
| `diagnostics.about` | Free | present | no |
| `diagnostics.feedback` | Free | present (#373) | no |
| `app.onboarding.welcome` | Free | present | no |
| `app.onboarding.language` | Free | present (#198) | no |
| `app.onboarding.keyboard-setup` | N/A | iOS-only (N/A) — equivalent: app.onboarding.ime-setup | no |
| `app.onboarding.apple-intelligence` | N/A | iOS-only (N/A) | no |
| `app.onboarding.smart-modes-scene` | Free | absent | no |
| `app.onboarding.smart-mode-pick` | Free | absent | no |
| `app.onboarding.voice-notes-scene` | Free | absent | no |
| `app.onboarding.vocabulary-scene` | Free | absent | no |
| `app.onboarding.history-scene` | Free | absent | no |
| `app.onboarding.model-preparation` | Free | present | no |
| `app.onboarding.microphone` | Free | present | no |
| `app.onboarding.first-dictation` | Free | present | no |
| `app.onboarding.stop-standby` | N/A | iOS-only (N/A) | no |
| `app.onboarding.completion` | Free | present | no |
| `app.whats-new` | Free | absent | no |
| `app.home` | Free | present | no |
| `app.recording` | Free | present | no |
| `app.history` | Pro | present (#202) | no |
| `app.history.detail` | Pro | present | no |
| `app.models` | Free | present | no |
| `app.models.languages` | Free | absent | no |
| `app.models.loading` | Free | present — full-screen preparation screen in Models (#181) | no |
| `app.settings` | Free | present | no |
| `app.settings.keyboard` | Free | partial — a section of `app.settings`; « Correction bilingue » behind `debug_bilingual_setting_visible` (#433) | no |
| `app.settings.sounds` | Free | present | no |
| `app.settings.diagnostic` | N/A | iOS-only (N/A) | no |
| `app.settings.debug-logs` | Free | present | no |
| `app.settings.licences` | Free | present | no |
| `app.settings.polish-debug` | Free | present — « Transcription debug » (#295) | no |
| `app.pro.hub` | Pro | partial — see `pro.hub` (#207) | no |
| `app.pro.smart-modes` | Pro on iOS — absent | absent | no |
| `app.pro.history` | Pro | present — the history pushed from the hub, its switch on top (#202) | no |
| `app.pro.vocabulary` | Pro | present — from the Pro hub, as on iOS | no |
| `app.pro.vocabulary.term-editor` | Pro | present | no |
| `app.pro.voice-notes` | Pro | present — from the Pro hub, as on iOS: the switch and how to share (no language or Smart Mode picker, absent on Android); the notes list of #204 is gone (#428) | no |
| `app.paywall` | Pro on iOS — absent | absent | no |
| `app.pro.trial-announcement` | Pro on iOS — absent | absent | no |
| `app.voice-note.result` | Pro | present — opened from the History, or from the keyboard reader's « Ouvrir dans Dictus » | no |
| `kbd.keys` | Free | present | no |
| `kbd.no-full-access` | N/A | iOS-only (N/A) | no |
| `kbd.dictation-error` | Free | present — « La dictée a échoué… » in the keyboard bar; no overlay (#247) | no |
| `kbd.recording` | Free | present | no |
| `kbd.numbers` | Free | present — same keys, order (#264) and row 3 widths (#266) as iOS | no |
| `kbd.symbols` | Free | present — same keys, order (#264) and row 3 widths (#266) as iOS | no |
| `kbd.accent-popup` | Free | present — one row, per-language lists in Apple's order; the key's own letter is not repeated (#406, iOS #1046) | no |
| `kbd.panel` | Free | partial — behind `debug_keyboard_panel` (#191) | no |
| `kbd.emoji` | Free | present | no |
| `kbd.voice-note-reader` | Pro | present (#428) | no |
| `kbd.smart-mode-fan` | Pro on iOS — absent | absent | no |
| `kbd.suggestions` | Free | present | no |
| `sys.settings.full-access` | N/A | iOS-only (N/A) | no |
| `share.voice-note` | Pro | present — a dialog for a refusal; an accepted file closes the share, Dictus stays in the background (#428) | no |
| `widget.live-activity` | N/A | iOS-only (N/A) | no |
| [`appearance`](appearance.md) | Free | present — theme and interface language | yes |
| `appearance.theme` | Free | present | yes |
| `appearance.ui-language` | Free | present | yes |
| `appearance.large-screen` | Free | present — app and its sheets at most 600 dp wide, centred, on tablets and open foldables (#365) | yes |
| `dictation.notification` | Free | present — « Dictus – Enregistrement » notification + « Arrêter » (not visible on the Pixel: notifications denied) | yes |
| `dictation.switch-keyboard` | Free | present — globe « Changer de clavier » during a recording → keyboard picker (#190) | yes |
| `dictation.voice-ime` | Free | present — opt-in « Dictus Voice » auxiliary voice IME callable from FlorisBoard / HeliBoard mic key (#572) | yes |
| `keyboard.large-screen` | Free | present — keys at most 600 dp wide and 54 dp rows on tablets and open foldables (#365) | yes |
| `typing.cursor-trackpad` | Free | present — long press on space + drag, along and up/down by rows (#567; was `typing.trackpad`) | yes |
| `typing.adaptive-accent-key` | Free | present — AZERTY ' key → é à ù î ô | yes |
| `typing.suggestions-toggle` | Free | present | yes |
| `typing.private-fields` | Free | present — no suggestions or learning in sensitive fields | yes |
| `sounds.key-clicks` | Free | present — « Sons du clavier » | yes |
| `onboarding.ime-setup` | Free | present | yes |
| `onboarding.default-page` | Free | retired (#270), as on iOS; the Réglages choice is retired too (#288) | yes |
| `models.english-only-warning` | Free | present — Parakeet 110M | yes |
| `models.storage` | Free | present — « Stockage utilisé » | yes |
| `app.onboarding.ime-setup` | Free | present | yes |
| `app.onboarding.default-page` | Free | retired (#270) — as on iOS (#213) | yes |
| `app.settings.sound-picker` | Free | present | yes |
| `app.settings.picker` | Free | present — inline choice menus (#189) | yes |
| `kbd.model-loading` | Free | retired (#247) — the keyboard is never covered | yes |
| `kbd.mic-refused` | Free | present — notice and « Ouvrir Dictus » (#307) | yes |
| `kbd.voice-ime` | Free | present — voice-only IME overlay (« Dictus Voice », #572) | yes |
| `sys.ime-picker` | Free | present | yes |
| `sys.settings.ime` | Free | present | yes |
| `sys.notification.recording` | Free | present | yes |
| `sys.notification.voice-note` | Pro | present — Android's stand-in for iOS's Live Activity (`voice-notes.progress-activity`, N/A), #428 | yes |

**Count** (217 IDs: 189 iOS + 28 Android-only): present **111**, partial **18**, absent **36**, iOS-only (N/A) **27**, retired **1**, Android-only **28**.

Of the 158 iOS IDs that apply to Android: 105 present, 18 partial, 35 absent. 20 of these absent IDs are iOS Pro features (Smart Modes, history, vocabulary, voice notes, subscription, with their screens); the other 15 are free on iOS.

## Design gaps with iOS

Screen by screen, what looks different between the Android captures of `../screens/` and the iOS design (captures in `docs/agents/screens/` of the iOS repo, iPhone 17 simulator in light theme, and `verify-dictus-ios/features/`). Each gap is worded to become an issue: **screen**, **iOS**, **Android**, **proposal**. Gaps that come from a missing feature (Smart Modes, Pro…) are in the table above, not here. The theme differs by design: iOS follows the system appearance, Android defaults to the Dark theme; the comparisons are about structure, not colours.

1. **Keyboard bar — `kbd.keys`, `kbd.suggestions`** (closed by #139).
   - iOS: a single bar above the keys: ☰ on the left, suggestions in the middle, the mic (blue pill) on the right; « Annuler » also shows there.
   - Android (since #139): the same single 52 dp bar; the centre slot shows the notice, then the « Annuler » pill, then the suggestions, each in place of ☰. Remaining gap: a tap on ☰ cycles the language instead of opening the voice notes; it opens them only while a shared note is waiting and ☰ glows (#209, #191, #428).
2. **Dictation in the keyboard — `kbd.recording`**
   - iOS: ✕ and ✓ in the keyboard bar, waveform above the keys.
   - Android: a panel that replaces the whole keyboard: ✕ / ✓ glass capsules at the top (#239), waveform + timer (20 sp, medium, monospaced, like iOS since #190) + « En écoute… » in the middle, and at the bottom left a globe « Changer de clavier » stuck to the system keyboard's navigation bar (next to ⌄), which opens the Android keyboard picker (#190; a `Réglages` gear before).
   - Proposal: align the recording bar with #139.
3. **Keyboard languages — `kbd.panel`**
   - iOS: long press on ☰: a panel lists « Français » / « English » / « Español » / « Deutsch » and the layouts, closed with ✕.
   - Android: a tap on ☰ moves to the next language (FR→EN→ES→DE), a long press opens Settings (#139). Nothing hints at these gestures. With `debug_keyboard_panel` on (#191), the tap opens the panel instead: same list, same pills, ✕ and gear in the bar; the long press still opens Settings. While a shared voice note waits, ☰ glows and its tap opens the voice note reader instead (#428).
   - Proposal: a ☰ menu (or a long press on the code) that lists the languages and the layout, like iOS.
4. **Home without a model — `app.home`**
   - iOS: without a model, a « Télécharger un modèle pour commencer » card links to Models and replaces « Nouvelle dictée ».
   - Android: Home always shows « Modèle actif » and « Nouvelle dictée »; the missing model only shows up when tapping the mic (« Aucun modèle vocal »).
   - Proposal: the same prompt card on Home when no model is downloaded.
5. **Model cards — `app.models`**
   - iOS: engine badge (`WK`, `PK`), « Recommandé » badge on the model advised for the device, ⓘ « Langues prises en charge » on every card.
   - Android: engine badges `WK` / `NV`, « Recommandé » badge on onboarding's model (#188), descriptions in strings.xml FR/EN (#236), but no ⓘ; only Parakeet 110M carries « Anglais uniquement »; « Stockage utilisé » line at the bottom.
   - Proposal: a language sheet per model.
6. **Settings — `app.settings`**
   - iOS: section headers in normal case (« Transcription », « Clavier »), transcription language « Suivre la langue du clavier », ABC / 123 choice as a segment with a keyboard preview.
   - Android (since #189): large « Réglages » title, sentence-case headers in the iOS order, inline menus instead of sheets, « Suivre la langue du clavier » first in « Langue » (#186). Still different: no ABC / 123 choice (retired by #288; iOS removes it in getdictus/dictus-ios#888, not shipped yet); an extra « Apparence » section.
   - Proposal: none for the dictation language, closed by #186.
7. **Sounds — `app.settings.sounds`**
   - iOS: « Activer les sons » with an explanatory note, « Sons par événement »: « Début », « Fin », « Annuler » with the chosen sound shown on the right.
   - Android (since #185): the iOS labels « Activer les sons », « SONS PAR ÉVÉNEMENT », « Début », « Fin », « Annuler », and the note « Les sons respectent le mode silencieux du téléphone. » under the card; sections stay in capitals (« GÉNÉRAL ») and the volume shares the switch's card.
   - Proposal: done in #185.
8. **Recording notification — `sys.notification.recording`**
   - iOS: no notification (Dynamic Island, iOS-only).
   - Android (since #185): « Dictus – Enregistrement » with the « Arrêter » action in French, « Dictus – Recording » / « Stop » in English.
   - Proposal: done in #185.
9. **Onboarding — `app.onboarding.*`**
   - iOS: dashed progress bar at the top, illustrations, tagline « Parlez. Dictus écrit. », language + layout step.
   - Android: progress dots, tagline « Dictation vocale, 100 % offline » (« Dictation » is English; in French: « Dictée vocale »), no language step (the ABC / 123 step was retired by #270).
   - Proposal: fix the tagline; add the iOS language + layout step.
10. **Emoji — `kbd.emoji`**
    - iOS: categories at the bottom with 🔍 « Rechercher des Emoji » and ABC.
    - Android (since #192): the iOS picker ported to Compose: categories at the bottom, 🔍 « Rechercher des Emoji », ABC and ⌫; since #139 the picker sits under the keyboard bar, which stays visible as on iOS, and the keyboard keeps its height.
    - Proposal: search and categories done in #192; the bar stays visible since #139.
11. **System keyboard picker — `sys.ime-picker`**
    - iOS: the keyboard shows up once, « Dictus », in the globe list.
    - Android (since #195): one entry, « Dictus », no subtype; the layout is a per-language preference inside Dictus (#134).
    - Proposal: done in #195.
12. **Keyboard accessibility labels — `kbd.keys`, `kbd.recording`**
    - iOS: labels in French on a French device.
    - Android (since #185): `Langue du clavier DE`, `Réglages`, and the actions « Changer la langue du clavier » / « Ouvrir les réglages Dictus », from strings.xml FR/EN.
    - Proposal: done in #185.

## Functional anomaly seen during the captures (not design)

- **`app.recording` — `Retour` does not stop the recording** (fixed by #142, `Retour` removed by #243; Pixel 4, `develop` build `f2b15c5`, 2026-10-20 21:43). « Nouvelle dictée » starts recording at once; leaving the screen with `Retour` goes back to Home but `DictationService` stays in the foreground (`isForeground=true`), the mic indicator stays green, no `Recording cancelled` line. It took « Applis actives → Arrêter » to release the mic. Proof outside the repo: `/home/pierre/Dev/dictus-proofs/verify-dictus-android/20261020-214307-0f15824/90-bug-recording-continues-after-retour.png`. Proposal: cancel the recording (or ask for confirmation) when leaving the screen; to be opened as an issue with the `needs-physical-test` label.
