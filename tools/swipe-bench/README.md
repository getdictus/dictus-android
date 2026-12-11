# Swipe decoder bench (#432)

Measures Android's `SwipeDecoder` (swipe typing, ported from iOS, itself from Hex) on synthetic
swipes, in English, French, Spanish and German, with four kinds of finger. Measurement only: it changes nothing in
the keyboard. It is the JVM port of iOS's `tools/swipe-bench` (getdictus/dictus-ios develop
48acfa2c, #948), so the Android decoder can be compared with iOS's figures.

```bash
tools/swipe-bench/run.sh                                               # the table below, about 4 min
SWIPE_BENCH_LANGS=fr SWIPE_BENCH_STYLES=typical tools/swipe-bench/run.sh
SWIPE_BENCH_LANGS=en SWIPE_BENCH_CONTRACTIONS=keyboard SWIPE_BENCH_OUT=build/swipe-bench-keyboard tools/swipe-bench/run.sh
```

It runs on the JVM, with no device: the bench is a JUnit test (`SwipeBench`, under
`ime/src/test/.../spatial/bench/`), skipped unless `SWIPE_BENCH` is set, which `run.sh` does. The
settings are environment variables, listed in `SwipeBench.kt`'s header. It writes
`build/swipe-bench/report.md` and one TSV per language and style (word, word before, readings, ms).

## What it does

As iOS's bench: for every word of the held-out sentences (`sentences/<lang>-test.tsv`), it draws a
swipe through the word's keys as a finger would, reads it with `SwipeDecoder` (Hex's parameters,
unchanged), with the true word before as context, and scores it:

- **First word right:** the decoder's first reading is the word.
- **Top 4:** the word is among its first four readings, the one the keyboard types and the three
  the bar offers.
- **Decode:** the time of one `SwipeDecoder.decode`, the call the keyboard makes when the finger
  lifts: median and 95th percentile.

Words of one key are tapped, not swiped, and are left out; so are the words the decoder cannot read
(the model lacks them, or a letter has no key). English reads Dictus's contractions as extra words,
at a common contraction's cost: by default the list iOS's bench reads (the contractions English
autocorrect knows), with `SWIPE_BENCH_CONTRACTIONS=keyboard` the keyboard's longer swipe list.

| File | What it is |
|---|---|
| `sentences/<lang>-test.tsv`, `-dev.tsv` | iOS's 2,000 test and 500 dev sentences per language, copied unchanged, from [Tatoeba](https://tatoeba.org) (CC BY 2.0 FR; each row has its sentence id and author), written by self-declared native speakers: en, fr and de (`deu`) from the exports of 2026-11-21, es (`spa`) from the export of 2026-11-25. The bench reports on the test split; nothing is tuned on it. |
| `make_sentences.py` | iOS's script that picks them from the Tatoeba exports, deterministically, copied unchanged. Its header says how. |
| `ime/src/test/.../spatial/bench/SwipePaths.kt` | The path generator, iOS's `SwipePaths.swift` (from Hex's `swipe_paths.py`, MIT): via points around each key, rounded corners, an overshoot or a stop short, a wobble, minimum-jerk timing at 120 Hz. Hex's four presets are the four styles: `clean`, `neat`, `typical`, `sloppy`. Same random numbers in the same order (SplitMix64, seed 1). |
| `.../bench/LetterPage.kt` | iOS's letter page: QWERTY for en and es (no ñ key: ñ is held on n, and swiped through it), AZERTY for fr, QWERTZ for de (keys for ä ö ü; ß swiped through s), an iPhone 17 held upright (402 x 216 pt), laid out as `KeyPlaneGeometry` lays it out. The finger aims at the keycaps; the decoder gets the keys at their touch targets' centres (iOS's `targets`). The bench draws on iOS's page on purpose: the same swipes on the same keys, so only the decoder differs. |
| `.../bench/SwipeBench.kt` | The runs and the scoring. |

Left out of the port: iOS's `--memory` (macOS's footprint calls), `--hex-paths` (a local cross-check
on Hex's data, nothing committed), `--own-words` (iOS's learned words and contacts, which Android
does not read) and `--keys keyboard|caps`.

## Results (2026-12-05, #432's seventh part on develop b9117083, this Linux box, JVM)

| Language | Style | Words swiped | First word right | Top 4 | Decode, median / p95 | iOS (2026-11-24 to 26, M1 Pro and M1) |
|---|---|---:|---:|---:|---:|---|
| en | clean | 12,735 | 98.7% | 100.0% | 0.80 / 2.63 ms | 98.7% / 100.0%, 0.74 / 2.01 ms |
| en | neat | 12,735 | 98.4% | 99.9% | 0.80 / 2.65 ms | 98.4% / 99.9%, 0.76 / 2.05 ms |
| en | typical | 12,735 | 96.3% | 99.6% | 0.81 / 2.66 ms | 96.3% / 99.6%, 0.75 / 2.04 ms |
| en | sloppy | 12,735 | 80.9% | 91.6% | 0.80 / 2.63 ms | 80.9% / 91.6%, 0.74 / 2.00 ms |
| fr | clean | 12,543 | 97.4% | 99.9% | 1.16 / 3.86 ms | 97.4% / 99.9%, 0.75 / 2.61 ms |
| fr | neat | 12,543 | 97.1% | 99.8% | 1.10 / 3.79 ms | 97.1% / 99.8%, 0.70 / 2.57 ms |
| fr | typical | 12,543 | 95.5% | 99.3% | 1.08 / 3.73 ms | 95.5% / 99.3%, 0.68 / 2.53 ms |
| fr | sloppy | 12,543 | 82.6% | 92.2% | 1.05 / 3.63 ms | 82.6% / 92.2%, 0.65 / 2.44 ms |
| es | clean | 12,163 | 96.3% | 100.0% | 1.03 / 3.71 ms | 96.3% / 100.0%, 0.65 / 2.63 ms |
| es | neat | 12,163 | 95.9% | 100.0% | 1.01 / 3.62 ms | 95.9% / 100.0%, 0.62 / 2.58 ms |
| es | typical | 12,163 | 93.9% | 99.4% | 1.01 / 3.64 ms | 93.9% / 99.4%, 0.62 / 2.59 ms |
| es | sloppy | 12,163 | 82.0% | 92.7% | 1.00 / 3.44 ms | 82.0% / 92.7%, 0.61 / 2.42 ms |
| de | clean | 13,028 | 98.9% | 100.0% | 1.06 / 2.73 ms | 98.9% / 100.0%, 0.66 / 1.83 ms |
| de | neat | 13,028 | 98.7% | 100.0% | 0.96 / 2.61 ms | 98.7% / 100.0%, 0.60 / 1.73 ms |
| de | typical | 13,028 | 96.7% | 99.6% | 0.93 / 2.56 ms | 96.7% / 99.6%, 0.57 / 1.69 ms |
| de | sloppy | 13,028 | 82.9% | 93.2% | 0.90 / 2.50 ms | 82.9% / 93.2%, 0.55 / 1.67 ms |

Of the 14,131 English words, 752 are one key and 644 can't be read; of the 13,567 French ones, 447
and 577; of the 13,175 Spanish ones, 458 and 554; of the 13,823 German ones, 2 and 793: the same
counts as iOS's README. en and fr are unchanged from the table this tool first published (develop
12c16c7b, 2026-12-05), to the tenth.

- **The Android decoder reads as iOS's does.** Every first-word and top-4 figure, and every count
  of words swiped and left out, matches iOS's table to the tenth, in all four languages: same
  sentences, same paths, same keys, same models. The figures measure the decoder alone: German's
  capitals (`GermanCapitals`) act after it, on what goes in, as on iOS.
- **Decode times are not comparable with iOS's.** They are the JVM's on this machine (16 cores,
  the bench on one thread), the bench's first swipes included before the JIT warms up; iOS's
  are a release Swift build on an M1 Pro (en, fr) or an M1 (es, de). Neither is a phone's: the
  keyboard logs `decodeMs` on each lift, read it on a device.
- **The keyboard's longer contraction list** (`SWIPE_BENCH_CONTRACTIONS=keyboard`, run on #480's branch before this tool was rebased, the same decoder code; the list #480
  gives the keyboard), English: 12,753 words swiped (18 more contractions readable), first word
  right 99.0% / 98.7% / 96.5% / 81.0% and top 4 100.0% / 100.0% / 99.7% / 91.8% (clean, neat,
  typical, sloppy): 0.1 to 0.3 point above the autocorrect list.
