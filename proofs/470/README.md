# Proofs for #469: English n-grams load again

Emulator `dictus_api35` (x86_64, API 35, 2 GB), debug builds with `-Pdictus.emulatorAbi=true`, every debug switch off.
"develop" is `origin/develop` a8050683. "fix" is this branch (MAX_SECTION_ENTRIES 500000). The two runs were made in the same session, one emulator boot each, in the same order: bench fr,en, then the scenario.

## NativeNgramInstrumentedTest

| File | Build | Result |
|---|---|---|
| `instrumented-develop-old-expectations.txt` | develop, test as on develop | red: German `expected:<anderen> but was:<welt>`. The expectations had been stale since #118 and the test stopped before reaching English. |
| `instrumented-develop.txt` | develop loader + updated expectations | red: `en_spellcheck.dict must activate its matching n-gram` |
| `instrumented-fix.txt` | fix + updated expectations | green: `OK (5 tests)` |

## English next-word prediction (`side-by-side-en-you-space.png`)

English keyboard, bench `FieldActivity`, fresh IME process, `you` then Space.
- develop: empty suggestion bar; log `language=en layout=qwerty ngram=false`.
- fix: `are · can · know`; log `language=en layout=qwerty ngram=true`.
See `scenario-*.txt`.

## Memory of the IME process (`dev.pivisolutions.dictus`), same scenario

`dumpsys meminfo` read 5 s after the capture, one sample each:

| | develop | fix | delta |
|---|---:|---:|---:|
| TOTAL PSS | 246,278 KB | 259,302 KB | +13,024 KB |
| TOTAL RSS | 355,564 KB | 367,988 KB | +12,424 KB |
| Native Heap | 129,544 KB | 135,456 KB | +5,912 KB |

The native heap grows by about 6 MB, as predicted for the English trigram index (252,388 entries × 24 B). The rest of the PSS growth is the mapped 6.2 MiB `en_ngrams.dict` and the pages the lookups touch.

## Bench (`tools/keyboard-bench/run.sh --keyboard dictus --langs fr,en`)

| lang | build | typed wrong, fixed | broken | missed | miscorrected | wrong words |
|---|---|---:|---:|---:|---:|---:|
| fr | develop | 23 | 0 | 5 | 3 | 8 |
| fr | fix, 1st run | 21 | 0 | 7 | 3 | 10 |
| fr | fix, rerun | 23 | 0 | 5 | 3 | 8 |
| en | develop | 11 | 0 | 3 | 3 | 13 |
| en | fix | 11 | 0 | 3 | 3 | 13 |

- en: `commits.tsv` and `texts.tsv` are byte-identical between develop and the fix.
- fr: the fix's first run missed `a`→`à` and `arrve`→`arrivé`. The rerun on the same fix build (`bench-fix-fr-rerun.md`) gives a `texts.tsv` byte-identical to develop's. The French assets and the French loader path are unchanged, so the first run is a replay timing flake.
- The `commit:` line of `bench-develop-fr-en.md` reads `3722bce5` because `run.sh` labels the bench with the checkout's HEAD. The APK it replayed was develop's.
