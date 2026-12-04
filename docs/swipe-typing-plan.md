# Swipe typing: port plan (#432)

Swipe typing as iOS 2.1 has it (getdictus/dictus-ios#948; PRs #1050, #1052, #1074, #1075,
#1094): slide from letter to letter and lift, and the word goes in. Android has none today; the
only slide on the keyboard is the one on Delete (`DeleteWordSwipe`).

iOS references are to `develop` at `48acfa2c` (2026-12-04), read-only. Android references are to
`develop` at `2ab9f84c`.

## How iOS does it

**Default.** On by default since 2.1, on the Keyboard settings page, not Expériences:
`KeyboardFeatureSettings.Defaults.swipeTyping = true` and `swipeTrail = true`
(`DictusCore/Sources/DictusCore/KeyboardFeatureSettings.swift:58-60`), read by
`isSwipeTypingEffective` (`:248`) and shown in `DictusApp/Views/KeyboardSettingsView.swift:80-84`.
The doc comment on `SharedKeys.keyboardSwipeTyping` (`SharedKeys.swift:86-89`) still says
"default false"; that comment is stale. `KeyboardExperimentsView.swift:14-17` confirms the switch
left Expériences in 2.1.

**Input.** `SwipeTypingController` (`DictusKeyboard/TouchHandling/SwipeTypingController.swift`)
is fed by the keyboard view's touches. Only a touch on a letter key can become a swipe (`began`,
`:188-194`). The touch must also land on the letter page, in a field that shows the suggestion bar
(`allowsSwipes`, bridge `:52`), in a language with a model. The touch becomes a swipe once any
sample is more than 1.2 key units from where it went down (`SwipeTypingText.isSwipe`, `swipeReach`,
`SwipeTypingText.swift:84-89`). From then on the key types nothing. The controller keeps every
coalesced point with its timestamp (`moved`, `:206-239`). A second finger landing finishes the
swipe first (`touchWillBegin`, `:180-185`).

**Decoding** (`DictusCore/Sources/DictusCore/SpatialDecoder/SwipeDecoder.swift`, Hex's decoder,
SHARK2-style). It runs once, on lift, on the main thread (`finish`, controller `:268-292`):

1. The path goes into key pitches, without repeated points, and is resampled to 32 points
   (`Gesture`, `:507-539`).
2. Candidates come from the HXTM model's sorted word list. For each key within 1.6 pitches of the
   touch-down point (at most 4 keys), the list is narrowed by first letter (`model.narrow`).
   A word is kept when its last key is one of the ≤ 8 keys near the lift point (radius 2.1),
   every key of it lies within 1.5 pitches of the path, and its ideal path is 0.4 to 1.8 times as
   long as the gesture (`read`, `:331-396`). An accented letter is read on its base letter's key
   and the apostrophe is skipped (`KeyGrid`, `:477-503`).
3. Score = start and end costs (a mixture of two Gaussians) + 30 × location + 60 × shape
   + LM cost. The quick pass uses point-to-point distance on every candidate (prefiltered to
   1,500). The best 80 are rescored with banded DTW plus `evidenceCost`. That cost needs a key of
   the word near each turn and pause, and charges a key the word goes straight through when the
   finger did not pause there (`:398-447`, `:552-658`).
4. LM: `-ln P(word | previous)` from the model's bigrams, backing off to the unigram + 0.92
   (`lmCost`, `:452-466`). The previous word comes from `SwipeTypingText.previousWord`
   (`:158-168`). The decoder keeps no state between swipes.

Readings are deduplicated (`unique`, `:221`). A stroke that stays within 1.6 pitches and lifts on
its own key is typed as a tap (`slidTap`, controller `:298-305`).

**Language.** One model per keyboard language: `en.hextm`, `fr.hextm` (the same files Android
already ships for spatial autocorrect), `es.hextm` (Hex's own) and `de.hextm` (Dictus's own, nouns
capitalised by `GermanCapitals`). `SwipeTypingText.languages`/`availability`
(`SwipeTypingText.swift:63-71`) turn swipe off in any other language. English also reads Dictus's
contraction list as extra words, at a fixed cost (`SwipeExtraWords`, `SwipedWord.swift:62-86`;
`ExtraWords`, decoder `:244-291`).

**Learned words, contacts, brands** (#1094). `SwipeOwnWords.words` (`SwipeOwnWords.swift:64`)
gathers four kinds of words: learned words once adopted (used at least twice, ADR 0004), contact
names and one-word text replacements, `CuratedNames`, and the language's brand list
(`SwipeBrands.names`, `SwipeBrands.swift:21`, data in `SwipeBrandList.swift`). They are added
only where the model lacks them, at `ownWordCost` = 11 (`add`, `:83`). Each is written in the
user's casing (`written`, `:114`). The list is rebuilt when it changes (`syncOwnWords`,
controller `:156-163`).

**Text and bar** (`DictusKeyboard/DictusKeyboardBridge+SwipeTyping.swift`).

- On lift, the best reading is inserted (`swipeTypingDidEnd`, `:78-115`), with a space before it
  unless the text already ends in one or in opening punctuation (`needsSpace`,
  `SwipeTypingText.swift:131-143`).
- The word starts with a capital when shift is on or when its own space starts a sentence
  (`startsWithCapital`, `:179`), and is all capitals with caps lock (`cased`, `:204`). Shift is
  one-shot. One key haptic on lift.
- The next three readings go in the bar, the likeliest in the centre (`barOrder`, `:214`).
  A tap on one replaces the word (`SwipedWord.replacing`, `SwipedWord.swift:51`).
- Delete takes back the word and its space (`deletionCount`, `:36`). Space and punctuation never
  autocorrect a swiped word. A letter typed right after one goes in after a space
  (`startsNextWord`, `:150`).
- While the finger moves, the bar previews the best reading, decoded off the main thread at most
  every 70 ms (`schedulePreview`, controller `:311-329`).

**Trail** (`DictusKeyboard/Views/SwipeTrailView.swift`). A 6 pt line showing the last 0.45 s of the
path (`:42-43`), in the accent colour at 42 % in light mode and white at 50 % in dark. It fades on
lift (`fade`, `:111`). It has its own switch.

**Tests and bench.** `DictusCore/Tests/DictusCoreTests/Swipe{Decoder,TypingText,OwnWords,Brands}Tests.swift`.
The decoder tests draw straight paths through the key centres of a modelled letter page
(`SwipeKeys`, `SwipePath`, `SwipeDecoderTests.swift:285-384`). `tools/swipe-bench` replays Tatoeba
sentences with four finger styles. On en and fr, typical fingers get 96.3 % / 95.5 % first word
and 99.6 % / 99.3 % top 4. The verification map is
`.claude/skills/verify-dictus-ios/features/typing.swipe.md`, and the captures are in
`docs/agents/evidence/948/` (01 to 07).

## What Android already has

| Need | Android today |
|---|---|
| HXTM model, en and fr | `ime/src/main/assets/spatial/{en,fr}.hextm`, the iOS files unchanged (`docs/spatial-decoder-models.md`). Reader: `TypingModel` (`ime/.../spatial/TypingModel.kt`), memory-mapped, with `child()` (narrowing by letter), `byte()`/`length()` (a word's codes), `bases` (base letter of an accented code), `apostrophe`, `frequencyCost`, `pairCost`, `index`. That covers everything `SwipeDecoder` reads. |
| Opening a model per language | `SpatialAutocorrect.decoder` (`SpatialAutocorrect.kt:89-97`) with `TypingModel.asset`; `MODEL_LANGUAGES = fr, en` (`:100`). |
| Key geometry | `KeyTouches.grid()` (`KeyTouches.kt:59-71`): letter centres in window px and the pitch (e→r across, e→d down), the same pitch iOS uses. Letter keys register a `KeyPlacement` (`KeyButton.kt:165-173`). |
| Letter touch | The letter key's own pointer handler (`KeyButton.kt:412-504`) already follows its finger off the key until lift, and types the key at touch-down. That is where a swipe can start. |
| Previous word | `SpatialAutocorrect.previousWord` (`:110-111`), Hex's rule, same as iOS `previousWord`. |
| Debug switches | `PreferenceKeys.DEBUG_*` (`core/.../PreferenceKeys.kt`), read in debuggable builds only, collected in `DictusImeService` (for example `debug_bilingual_autocorrect`, `:539-550`) and set with `tools/keyboard-bench/dictus_prefs.py`. |
| Regression bench | `tools/keyboard-bench` (taps, fr and en): with the switch off, its output must not change. |
| Learned words, replacements | `PersonalDictionary`, `TextReplacements`, `UserDictionaryShortcuts`, `CuratedNames`. There is no contact lexicon on Android. |
| n-grams of the trie | Not used by the swipe: iOS weighs readings with the HXTM bigrams only, and so will Android. |

Not on Android yet: `es.hextm`, `de.hextm`, `GermanCapitals`, a swipe bench.

## Split

Each PR sits behind its own debug switch, off by default and read only in debuggable builds.
With every switch off, the keyboard is the one on `develop`. Each PR proves the switch-off case
with a keyboard-bench fr and en run that is byte-identical to a `develop` build replayed in the
same session.

| PR | Content | Switch | Proof |
|---|---|---|---|
| 1 | Base. Port `SwipeDecoder` (without `ExtraWords` and `NeverSuggest`) and the gesture rules of `SwipeTypingText` (`isSwipe`, `staysNearStart`, `word(startsAndEndsWith:)`, `needsSpace`, `previousWord`, `startsWithCapital`, `cased`, `unique`). A letter touch past 1.2 key units becomes a swipe; on lift, the best reading goes in with its space and capital; a slid tap types its key. fr and en. | `debug_swipe_typing` | Unit tests on the ported iOS decoder and text cases. The emulator types a word from an adb-injected swipe, next to iOS 948/02. Bench with the switch off. |
| 2 | Trail: a Compose overlay with the last 0.45 s of the path, iOS colours, fading on lift. | `debug_swipe_trail` (acts only with PR 1's switch) | Emulator capture mid-swipe, next to iOS 948/01. |
| 3 | Swiped word record (`SwipedWord`): Delete takes it back, Space and punctuation leave it uncorrected, a letter after it adds a space. Haptic on lift. | PR 1's | Unit tests (`SwipedWord`, `startsNextWord`). Emulator: Delete after a swipe (iOS 948/05). |
| 4 | Bar: the live preview (background decode, 70 ms) and three readings after lift (`barOrder`); a tap replaces the word. | PR 1's | Emulator captures next to iOS 948/02, 03, 04. |
| 5 | English contractions (`ExtraWords`, `SwipeExtraWords`) and a JVM port of `tools/swipe-bench` (en, fr, four styles), so the Android decoder can be compared with the iOS figures. | PR 1's | Bench table next to iOS's README. |
| 6 | Own words: adopted learned words, replacements, `CuratedNames`, brands (`SwipeOwnWords`, `SwipeBrands`). | PR 1's | Ported `SwipeOwnWordsTests` and `SwipeBrandsTests`. Emulator swipe of a learned word. |
| 7 | es and de: `es.hextm`, `de.hextm` (provenance and licence in `docs/spatial-decoder-models.md`, Licences screen), `GermanCapitals`. | PR 1's | Ported es/de decoder tests. |
| 8 | Settings: « Saisie par glissement » and « Afficher la trace » in Réglages → Clavier, and the verify skill's `typing.swipe` map with the iOS IDs. The default (iOS: on) is Pierre's decision. | the setting | Emulator and Pixel 4 with Pierre (`needs-physical-test`, keyboard feel). |

PRs 2 to 7 depend only on PR 1 and can land in any order. PR 8 comes last.
