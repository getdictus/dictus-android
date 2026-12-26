# Keyboard bench (#382)

Measures the Dictus keyboard on fast typing, and Gboard on the same taps. Measurement
only: it drives the keyboard as it ships and changes nothing in it.

It is the Android port of the iOS bench (getdictus/dictus-ios#954, `tools/keyboard-bench/`):
same corpus, same taps, same counts. The protocol (what to run, how to read the
numbers, what each run can and cannot show) is
[`docs/keyboard-measurement.md`](../../docs/keyboard-measurement.md).

## Pieces

| File | What it is |
|---|---|
| `corpus/fr.txt`, `corpus/en.txt` | 20 everyday sentences per language, the text the typist means. Copied from iOS unchanged. |
| `corpus/fr-1109.txt`, `runs/fr-1109.tsv` | #438, copied unchanged from iOS (getdictus/dictus-ios#1126): Pierre's `J'aime bié` and `plutôt bir` (meant `bien`, written `vie`), on the key centres and with the b on its left edge, next to v; then `c'est plutôt bio` and `j'aime la vie`, which must stay. Typed on the French keyboard, its `'` and `accent` on Dictus's apostrophe key. Not in the default runs: `run.sh --spatial on --spatial-context on --langs fr-1109`. |
| `corpus/mixed-1077.txt`, `runs/mixed-1077.tsv` | 13 sentences mixing French and English, each one's first word valid in its language (`its`, `letter`, `monday`, `autrement`, `doucement`, `samedi`), typed on the key centres. Copied from iOS (#1116) unchanged; replayed on the French keyboard, or the English one with `--keyboard-language en`. Used for bilingual autocorrect (#433, `--bilingual on`). |
| `corpus/mixed*.txt`, `runs/mixed.tsv`, `runs/mixed-heldout.tsv`, `runs/mixed-heldout-2.tsv` | iOS's bilingual runs (#1010, #1020): 20 messages each mixing French and English, the taps drawn like `fr` and `en`. Copied from iOS unchanged; replayed on the French keyboard as iOS's `--pair fr,en`. A few sentences hold an apostrophe, always after a consonant (`c'est`, `j'ai`, `l'app`, `don't`), which the harness types on Dictus's AZERTY apostrophe key (#438): the runs replay whole. Without those sentences: `--sentences` `mixed` 1,2,4-8,10-19, `mixed-heldout` 0,2,4-7,9-13,15-19, `mixed-heldout-2` 0-3,5-16,18,19 (#433 parts 2 and 3). |
| `corpus/mixed-1071.txt`, `runs/mixed-1071.tsv` | iOS #1086's run: 9 sentences, an English context then a French word and the reverse, `its` for `it's`, typed on the key centres. Copied from iOS unchanged; replayed on the French keyboard. Used for bilingual autocorrect (#433 part 4). |
| `make_runs.py` | Turns the corpus into touch runs, with the iOS seed and touch model. Rerunning it rewrites the same files byte for byte. |
| `runs/fr.tsv`, `runs/en.tsv` | One row per tap: the key aimed at, where the finger lands relative to its centre (in key units), and when. Byte-identical to the iOS runs. |
| `harness/` | A Gradle build of its own: an app with one text field, and the instrumentation test `KeyboardReplay` that replays a run on whichever keyboard the emulator has selected. |
| `run.sh` | One command: installs the harness, selects the keyboard and checks it stayed selected, replays each language, pulls the files, prints the report. |
| `dictus_prefs.py` | Sets the Dictus keyboard language in the debug build's DataStore, keeping every other setting. |
| `baseline_cache.py` | Keeps the rows of a develop baseline outside git and finds them again (`run.sh --baseline`, below). |
| `score.py` | The report, for every source: a replay, or text typed by hand on a device. Same counts as the iOS scorer. |

## Run

```bash
./gradlew -p tools/keyboard-bench/harness assembleDebug assembleDebugAndroidTest
./gradlew :app:assembleLibreDebug -Pdictus.emulatorAbi=true # Dictus with its x86_64 libraries
# boot the emulator (docs/keyboard-measurement.md), install Dictus, then:
tools/keyboard-bench/run.sh --serial emulator-5554 --keyboard dictus > dictus.md
tools/keyboard-bench/run.sh --serial emulator-5554 --keyboard gboard --langs en > gboard-en.md
```

About 5 minutes per language and keyboard. `--mode probe` sweeps taps across the key
boundaries instead. Writes `taps.tsv`, `commits.tsv`, `texts.tsv`
and `keys.tsv` to `build/keyboard-bench/<keyboard>-<lang>/`.

### The develop baseline

A before/after replays develop, then the branch. The develop side can be reused:

```bash
tools/keyboard-bench/run.sh --serial emulator-5554 --keyboard dictus --baseline > develop.md  # develop's APK installed
tools/keyboard-bench/run.sh --serial emulator-5554 --keyboard dictus > branch.md              # the branch's: always replayed
```

- `--baseline` keeps each language's rows in `~/.cache/dictus-keyboard-bench` (or
  `$DICTUS_BENCH_CACHE`), and reuses them when nothing that can change a score has changed:
  the develop commit and the installed APK's content, the run and its options, the corpus, the
  bench and the harness APKs, the Android build, screen, language and system settings, and every
  Dictus setting, **learned words included**. When a kept result does not apply, stderr names
  what changed.
- The report says **reused, not replayed** with the date. Its times are left out if the emulator
  has restarted since: they compare within one session only.
- `--baseline --fresh` replays anyway and replaces the kept rows. Use it for a time comparison.
- Without `--baseline`, nothing is reused or kept. `--baseline` refuses an APK that is not a clean
  build of a develop commit, and Gboard.
- A failed, cut or interrupted replay is never kept, nor one during which the APK, a setting or
  the device changed.
- A replay teaches Dictus the words it types twice. The next baseline then starts from another
  state and is replayed once more, until the replay teaches nothing new.
- Not seen by the key: the system's personal dictionary (text shortcuts) and the clipboard.
  Use `--fresh` after changing either.
- The directory only holds copies and nothing empties it: delete it whenever you like.

`python3 -m unittest tools/tests/test_keyboard_bench_baseline.py` checks all this on a fake device.

Everyday French words (#435, iOS #1078: slang the French list lacks is kept, `kiffe` stays
`kiffe`, and an unknown word of 5 letters or more is not replaced by a trie correction costing
1.2 or more) are always on for the French keyboard. The `fr-slang` run (`corpus/fr-slang.txt`, 14 sentences around the issue's words plus `livre`
as a control, typed on the key centres with `make_runs.py --langs fr-slang --sigma-x 0
--sigma-y 0`, byte-identical to the iOS run) is not in the default runs:
`run.sh --langs fr-slang`. A run named `<lang>-<name>` is typed on the
`<lang>` keyboard. The slang list's source, HermitDave FrequencyWords, is CC BY-SA 4.0
(`trie/src/main/assets/NGRAM_NOTICE.txt`).

## What the replay does

For each sentence, `KeyboardReplay`:

1. empties the field and restarts the input session, as a new message does, and waits
   for the keyboard's letter page;
2. reads where the keys are from the keyboard window's accessibility tree: the centre of
   each letter and of the space bar. One key unit across is the distance between two
   neighbouring letter centres, one unit down the distance between two letter rows, so
   the run's offsets land the same way on any keyboard. It reads until two reads agree,
   since the keyboard slides in after a restart. Gboard's nodes are touch areas, and the
   last key of a row runs to the screen edge, so a row's end keys are aimed one pitch
   from their neighbour rather than at their node's centre;
3. for each tap, injects a touch-down and, 40 ms later, a touch-up at the aimed centre
   plus the run's offset, through `UiAutomation`. The keyboard's own hit test decides
   which key it is, and its own space bar runs its own autocorrect;
4. reads what changed in the field, and when: the change is the key that resolved, a
   space that may have corrected the word before it, or nothing;
5. keeps the run's rhythm (170 ms between taps on average), but never taps before the
   keyboard has settled from the previous one.

The iOS bench compiles the keyboard's code into a replay process. On Android the real
keyboard runs instead: Compose's hit test (touch targets included) cannot be restated
outside the keyboard window, and the space bar's autocorrect waits on suggestion
lookups that run in the keyboard service. The cost is that the time column is a tap
to its text in the field, not the engine work alone.
