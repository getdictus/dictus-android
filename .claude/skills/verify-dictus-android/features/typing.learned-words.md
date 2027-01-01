# Learned words

Words the user types or picks repeatedly, and words whose correction was undone, are learned and no longer corrected.

- **ID:** `typing.learned-words`
- **Tier:** Gratuit
- **Statut Android:** présent
- **Screens:** `kbd.keys`, `app.settings`, `app.settings.keyboard.learned-words` — see [screens.md](screens.md)

## Sub-features

- `learned-words.learn`: A word typed (or picked in the bar) twice is learned; undoing an autocorrection with the ↶ chip learns the original at once (#276). — présent
- `learned-words.list` (#564): Réglages → Clavier → « Voir les mots appris » lists every learned word, in lowercase, the only form Android stores. On top, « À vérifier »: the words one change from one of the 5,000 most common words of the keyboard language (two from 8 letters), each with that word under it (« Proche de « marche » ») and a note. Then « Autres mots », alphabetical; no section title when nothing is doubtful. Never doubtful: a word one of the four keyboard dictionaries knows, French slang the keyboard keeps, a word under 5 letters (`LearnedWordReview`). Shown only, never deleted on its own. A spinner until the list is ready; no learned word: « Aucun mot appris ». Not as on iOS: no rule for a capital past the first letter (« xcode » shows « Proche de « code » »), and the Spanish and German dictionaries are shorter, so more correct but rarer words of these languages are shown as doubtful. — présent
- `learned-words.forget-one` (#564): swipe a row to the left, or « Modifier » then the red button of the row, or TalkBack's « Supprimer » action, to delete that word alone. A loaded keyboard corrects it again at once and its count starts over; the other words and their counts stay. — présent
- `learned-words.reset`: « Réinitialiser les mots appris » (red row) at the bottom of Réglages → Clavier asks « Réinitialiser les mots appris ? » with « Oublier N mots appris » / « Annuler » (texts of iOS `SettingsView.swift`). Confirming empties the personal dictionary, and an already loaded keyboard stops suggesting the learned words at once (#194). — présent

## How to get to it (user POV)

1. Type a word Dictus does not know twice, or undo its correction with the ↶ chip.
2. The next time, the word is left as typed and offered in the suggestion bar.
3. To delete one word: Dictus → Réglages → « Voir les mots appris », swipe the word left. The keyboard corrects it again at once.
4. To start over: Dictus → Réglages → « Réinitialiser les mots appris » → « Oublier N mots appris ».

## Driving it with Argent

**Not executable on Pierre's Pixel** (`99071FFAZ00EBN`) by an agent: learning writes a word into his personal dictionary, and the reset forgets every word he learned himself. A word an agent teaches could now be deleted alone, but the list shows his own words: no capture of it leaves the phone. Report it as not driven, with that precondition. It runs on a disposable test device (the headless AVD `dictus_api35`, or a phone whose data may be wiped), with `DICTUS_SERIAL` pointing at it.

Preconditions: a test device, never Pierre's Pixel; Launch and Doctor OK on it; a scratch note focused; a nonsense word never typed before on that device.

- **Learn (test device only).** Type the word through the keys, tap space, twice. → left as typed (`evidence.sh learned`); typing its first letters offers it in the suggestion bar.
- **List (test device only).** Réglages, scroll to the bottom of Clavier, tap « Voir les mots appris ». → « À vérifier » then « Autres mots »; log `Learned words listed: words=N doubtful=N lists=N ms, sort=N ms` (counts only).
- **Delete one (test device only).** Swipe a row left (`input swipe 900 <y> 150 <y> 300`), or « Modifier » → `Supprimer « <word> »`. → the row leaves, the others stay. Back in the note, the word typed then space is corrected again, without restarting the keyboard.
- **Reset (test device only).** Switch to Dictus (keyboard left loaded), Réglages, scroll to the bottom of Clavier, tap « Réinitialiser les mots appris ». → the dialog. « Annuler » closes it and changes nothing; « Oublier N mots appris » closes it and empties the dictionary.
- **After reset.** Back in the note, type the same first letters. → the word is no longer suggested, without restarting the keyboard.
- **Proof.** The field value and the suggestion bar in the tree at each step; screenshots of the row and the dialog.

## Gotchas

- **Never on Pierre's Pixel:** both learning and the reset change his personal dictionary for good.
- Other journeys can teach a word by accident (the ↶ chip after an autocorrection learns the original): `typing.autocorrect`'s chip step has the same caveat.
- Learning is off in password/e-mail/URL/search fields and in apps that request no personalised learning.
- To fill the list without typing, write the string set `personal_dictionary` in `files/datastore/dictus_prefs.preferences_pb` with the app stopped; copy the file first and put it back after.
- The count in « Oublier N mots appris » is the number of words on disk; a word learned a fraction of a second earlier may not be counted yet.
