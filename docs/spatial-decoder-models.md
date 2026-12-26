# Spatial decoder models (#385, #432)

The spatial autocorrect decoder and the swipe decoder (`ime/src/main/java/dev/pivisolutions/dictus/ime/spatial/`,
ported from Hex) read their models from `ime/src/main/assets/spatial/`. They are the iOS port's
files (getdictus/dictus-ios#1013, #1074, #1075, `DictusKeyboard/Resources/` at develop
`48acfa2c`), copied unchanged, so both platforms decode with the same numbers. This is an
engineering provenance record, not legal advice.

| File | Bytes | SHA-256 | Built from |
|---|---:|---|---|
| `en.hextm` | 3,600,000 | `14370569c747a7efb5cd2f8e75b70d2899937c12e149671fe7a0929c5e0c4028` | Hex's own file, byte-identical to `android/app/src/main/assets/typing/en.hextm` at Hex `be2f394` |
| `fr.hextm` | 3,599,993 | `62d0cb3b6a9c6e128f6ddec5f35d6c0e20491871454fa47e2c7510a0bfaa77fc` | built by the iOS team on 2026-11-21 with Hex's script extended to French |
| `es.hextm` | 3,599,993 | `02ffcac185eb832d766b300a7454ba069d0b26251469ea7cdc6eda36926ad5ad` | Hex's own file, byte-identical to `ios/HEXKeyboard/TypingModel/es.hextm` at Hex `dea95c0f` (added by Hex `c14df5a4`) |
| `de.hextm` | 3,599,995 | `564c1b05c62dc26f925b85a1682126bb57cc18128bab50a6c06c78b1d4e92545` | built by the iOS team on 2026-11-25 (`build-typing-model.py de`) |
| `de.capitals` | 738,275 | `16c5c71b3cb4c3861c682bbd32016d7fb051bedb5f537dc7f531d5be75341ede` | built by the iOS team on 2026-11-25 (`build-german-capitals.py`): 48,481 lines `word<TAB>percent`, the share of each word's uses written with a capital |

Spanish and German are read by swipe typing only (#432's seventh part): the spatial autocorrect
still reads fr and en alone (`SpatialAutocorrect.MODEL_LANGUAGES`). Swipe typing is on when
`SwipeTypingSettings.swipeTyping` says so, in debug builds only: the « Saisie par glissement »
setting (`keyboard_swipe_typing`, on when unset) while `debug_swipe_setting_visible` is on, and
`debug_swipe_typing` only while that setting is hidden. With swipe typing on, a Spanish or German
model is opened on the first touch of a letter key in that language, a plain tap included (the
stroke begins at touch-down, before the keyboard knows whether it is a swipe); opening the German
model starts reading `de.capitals` on a background thread at the same time. With swipe typing off,
neither is opened. `es.hextm` holds a–z and á é í ó ú ü ñ, each on its plain letter's key (ñ on n, which
Dictus's Spanish QWERTY lacks); `de.hextm` holds a–z and ä ö ü ß, ß on s (no layout has an ß key).

The format is Hex's HXTM v3: a sorted word list, a quantized cost per word and the word pairs
that tell the most, read from the APK through a memory mapping. The APK stores them
uncompressed (`noCompress += "hextm"` in `app/build.gradle.kts`), so the mapping is the file
itself and nothing is copied or inflated.

## Sources and licences

- **Code:** Hex (github.com/anomalyco/hex, commit `be2f394`), MIT, Copyright (c) 2026
  Christopher Langton. Credited in each ported file and in the app's Licences screen.
- **Counts:** Google Books Ngram Viewer, version 3 (2020-02-17), by Google, under
  [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/): word and word-pair counts summed
  over 1980-2019. The attribution is in the Licences screen.
- **English word list:** SCOWL and VarCon, sizes up to 70, by Kevin Atkinson. Its notice
  travels with the output, in the Licences screen.
- **French word list:** Grammalecte's « Classique » French dictionary, version 7.7, as
  LibreOffice ships it, under the [MPL 2.0](https://mozilla.org/MPL/2.0/). Read
  conservatively, `fr.hextm` is a file derived from it, so `fr.hextm` itself is offered under
  the MPL 2.0, as on iOS; the rest of Dictus stays MIT (MPL §3.3). The Licences screen gives
  the notice, the licence and where the source forms are: the dictionary at
  <https://github.com/LibreOffice/dictionaries/tree/master/fr_FR>, and the script that builds
  `fr.hextm` from it, `tools/typing-model/build-typing-model.py` in getdictus/dictus-ios
  (with its `README.md`: inputs, checksums, how to rebuild).
- **Spanish word list:** the RLA-ES Hunspell dictionaries (es_ES and es_MX), coordinated by
  Santiago Bosio, offered under GPL 3+, LGPL 3+ or the
  [MPL 1.1](https://www.mozilla.org/MPL/1.1/) at the user's choice; Hex, and Dictus after it,
  take the MPL 1.1. `es.hextm` is Hex's file and is under the MPL 1.1, the rest of Dictus stays
  MIT (a Larger Work, MPL 1.1 §3.7). The dictionaries' source form:
  <https://github.com/LibreOffice/dictionaries/tree/762abe74008b94b2ff06db6f4024b59a8254c467/es>.
- **German word list:** "German wordlist" by Markus Enzenberger and contributors
  (<https://github.com/enz/german-wordlist>, commit `1071d87d`), dedicated to the public domain
  under [CC0 1.0](https://creativecommons.org/publicdomain/zero/1.0/). `de.hextm` keeps only its
  words and `de.capitals` reads how it writes them; their counts are Google Books' (above).
  The scripts that build both are `tools/typing-model/` in getdictus/dictus-ios (its README,
  section "German": inputs, checksums, what the build printed).

Not used: Gboard (closed), HeliBoard and OpenBoard (GPL-3.0), FUTO Keyboard (non-free licence).
