# Swipe typing

Slide from a letter through the letters of a word and lift: the word goes in, as on iOS 2.1 (getdictus/dictus-ios#948). Android ports it in parts (#432, plan in `docs/swipe-typing-plan.md`); the first part is behind a debug switch.

- **ID:** `typing.swipe`
- **Tier:** Gratuit
- **Statut Android:** partiel (debug only)
- **Screens:** `kbd.keys` (no screen of its own) — see [screens.md](screens.md)

## Sub-features

- `typing.swipe-gesture`: Debug builds only, off by default (#432 part 1). With the DataStore switch `debug_swipe_typing` on, a touch on a letter key that goes further than 1.2 key units from where it went down (key widths across, rows down, so the next key and the key below stay slides) is a swipe: the key types nothing and opens no accents, and on lift the path is read by iOS's decoder (Hex's, on `fr.hextm`, `en.hextm`, `es.hextm` or `de.hextm`) and its best reading goes in. A stroke that comes back to its key within 1.6 key units types that key, as a tap. A tap, a slide to the next key and a hold for accents behave as before. No swipe starts on any other key, off the letter page, or in a field without suggestions (password, e-mail, URL). Off, the keyboard is develop's: a drag on a letter types the letter it went down on. No row in Réglages. — partiel (debug only)
- `typing.swipe-readings`: the best reading goes in after a space unless the text before ends in one or in opening punctuation, with a capital when shift is on or when that space starts a sentence (`Bonjour.` then a swipe gives ` Merci`), in capitals with caps lock; shift drops after it, as after a letter. One key haptic on lift (« Haptique » setting), none for a slid tap or a swipe that read nothing. Space, punctuation and Return right after the swiped word never autocorrect it; a letter, digit or opening mark tapped right after it goes in after a space (`merci` then `t` gives `merci t`), punctuation goes against it (`merci,`). Only the very next key acts on the word; a cursor move or any other edit makes it a plain word. While the finger moves, the bar shows what the path reads as so far, alone and bold in the centre (decoded off the main thread, at most every 70 ms; a tap on it does nothing). After the lift the next three readings wait in the bar, the likeliest bold in the centre (no capsule with the capsule look); a tap on one puts it in the word's place, and the word replaced is offered back. A swipe that typed nothing gives the bar back. With « Suggestions » off the bar stays empty. English reads Dictus's own contraction list beside the model, apostrophe included (`dont` gives `don't`, `wont` offers `won't`; the list adds `won't`, `let's`, `I'll`… to the contractions autocorrect restores). — partiel (debug only)
- `typing.swipe-trail`: Debug builds only, off by default (#432 part 2). With `debug_swipe_trail` on as well as `debug_swipe_typing`, a 6 dp line follows the finger once the touch is a swipe: the last 0.45 s of the path, never less than its last stretch (a finger held still keeps one segment), white at 50 % on the dark keyboard and the accent at 42 % on the light one. It fades over 0.2 s on lift and goes at once if the touch is cancelled. `debug_swipe_trail` alone does nothing. Off, the keys area draws nothing more than develop's. — partiel (debug only)
- `typing.swipe-take-back`: Debug builds only (#432 part 3, `debug_swipe_typing`). Delete right after a swiped word takes back the whole word and the space the swipe added, in one tap; a second Delete deletes one character. A delete slide started by that tap counts the word as its first word: sliding all the way back types it back. With text selected, Delete deletes the selection. — partiel (debug only)
- `typing.swipe-own-words`: Debug builds only (#432 part 6, `debug_swipe_typing`). A swipe also reads the app names `CuratedNames` spells (« WhatsApp », « Dictus »), the well-known brands of its language where the model lacks the word (`SwipeBrands`, iOS's Wikidata list: « Apple », « Google », « Samsung » in French; English's « apple » stays the fruit) and the one-word phrases of the phone's personal-dictionary shortcuts (text replacements, read only while their own switch is on), each written in its casing. Not on Android: learned words (Android keeps no usage count or casing, so iOS's adoption rule cannot apply) and contact names (no `READ_CONTACTS`). — partiel (debug only)
- `typing.swipe-spanish`: Debug builds only (#432 part 7, `debug_swipe_typing`). On the Spanish QWERTY, which has no ñ key, a swipe through n reads a word with ñ (`m-a-n-a-n-a` gives « mañana », `a-n-o` « año ») and an accented vowel is read on its plain key (« también »). Hex's `es.hextm`, unmodified, opened on the first Spanish swipe; the brands of iOS's Spanish list. — partiel (debug only)
- `typing.swipe-german`: Debug builds only (#432 part 7, `debug_swipe_typing`). On QWERTZ an umlaut is swiped through its own key, ß through s (`s-t-r-a-s-e` gives « Straße »); a noun goes in with its capital, always from 95 % of capitalised uses and from 50 % after an article or a determiner (« das Leben » but « zu leben »), from `de.capitals` (`GermanCapitals`), read on the first German swipe. Dictus's `de.hextm`, opened on the first German swipe; the brands of iOS's German list. — partiel (debug only)
- `typing.swipe-toggle`: « Saisie par glissement » in Réglages → Clavier (on by default on iOS since 2.1). — absent (#432 part 8)

## How to get to it (user POV)

1. Debug build only: no user path yet. Turn the switch on (below), show the keyboard in a text field with suggestions, on any of the four keyboards (FR, EN, ES, DE).
2. Slide from the first letter of a word through its letters and lift.

## Driving it with Argent

Preconditions: emulator `dictus_api35` (or a test device, never Pierre's Pixel for a switch change), debug build with `-Pdictus.emulatorAbi=true` installed, Dictus the default IME, a text field with suggestions (the keyboard bench's `FieldActivity` or Dictus's feedback message field, see [typing.autocorrect](typing.autocorrect.md) Gotchas).

- **Switch on:** `python3 -I tools/keyboard-bench/dictus_prefs.py --serial <serial> set --bool debug_swipe_typing true` (it stops the app: launch it again and select the IME again). The log prints `Swipe typing: on`; `false` turns it off (`Swipe typing: off`).
- **Key centres:** `tools/keyboard-bench/run.sh --serial <serial> --keyboard dictus --mode keys --langs fr` writes `keys.tsv`, or read them from a screencap.
- **Swipe:** Argent's `gesture-custom` with a `Down`, one `Move` per letter centre and an `Up`; or `adb shell "input motionevent DOWN x0 y0; input motionevent MOVE x1 y1; …; input motionevent UP xn yn"` in one shell call (each `input` call takes ~150 ms, so the first move lands before the 400 ms accent hold). A straight `adb shell input swipe x0 y0 x1 y1 600` reads a word along one row (AZERTY `pour`: p to r).
- **Read:** every swipe logs `Swipe ended: points=… decodeMs=… readings=… outcome=Word|Tap|None` (counts only, never the word); the field shows the word (screencap: uiautomator does not return a Compose field's text).
- **Trail:** `set --bool debug_swipe_trail true` too, then put `screencap -p /sdcard/x.png` in the same shell call before the `UP`; to see the tail shorten and the fade, `screenrecord` while the finger holds still (only changed frames are recorded, so frame times show when it redraws).
- **Bar:** a `screencap` in the same shell call as the swipe, before its `UP`, shows the preview; after the lift, a tap on a side slot (`input swipe x y x y 60` on the bar) replaces the word.
- **Take back:** swipe a word, then one Delete tap (`input swipe x y x y 60` on ⌫, see [typing.autocorrect](typing.autocorrect.md)): the log prints `Backspace: swiped word taken back, length=…` (the length only) and the field loses the word and its space.
- **Spanish, German:** `dictus_prefs.py set keyboard_language es` (or `de`; the app stops, select the IME again); the first swipe in each logs `Swipe decoder model loaded: es` (or `de`), and the first German swipe `German capitals: loaded in … ms`. With the switch off neither line ever prints.
- **Proof.** The field's text after the swipe, the `Swipe ended … outcome=Word` line, and the same drag with the switch off typing only the first letter.

## Gotchas

- The decode on lift runs on the main thread, as iOS: the x86_64 emulator's debug build is the slowest case; read `decodeMs` on a device for the real figure.
- A word whose second letter is next to its first (`ne`, `re`) needs the path to go past 1.2 key units before the 400 ms hold, or the accent strip opens and the stroke picks an accent instead.
- Two fingers: a second finger landing does not end the swipe yet (iOS types the swiped word first).
