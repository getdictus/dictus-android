# Keyboard measurement: dictus, emulator replay

commit: `e6e68acc`

## Final text

| lang | sentences | words | wrong words | word error rate | char error rate | char error rate, accents ignored | glued words |
|---|---:|---:|---:|---:|---:|---:|---:|
| mixed | 20 | 128 | 25 | 19.5% | 5.3% | 4.1% | 0 |

Word errors are a word-level edit distance against the intended sentence; a glued word is a final token that is two consecutive intended words without the space. Ignoring accents leaves the errors that are not a missing accent: with no autocorrect at work, they are the keyboard's wrong keys.

## Taps

| lang | letter taps | wrong letter | of which a stray space | space taps | missed space | missed space landed on |
|---|---:|---:|---:|---:|---:|---|
| mixed | 498 | 12 (2.4%) | 0 | 128 | 0 (0.0%) | - |

## Time per keystroke, tap to text (ms)

From the finger lifting to the first change of the field, as the app sees it: touch dispatch, the keyboard's own work and the input connection. A keyboard that writes on touch-down is timed from the touch-down instead. Emulator on a shared machine: compare runs of the same session with each other, never with a device.

| lang | key | taps | p50 | p95 | max |
|---|---|---:|---:|---:|---:|
| mixed | letter | 495 | 1.89 | 64.42 | 244.45 |
| mixed | space | 128 | 2.32 | 13.52 | 62.67 |

## Autocorrect, per word the space bar committed

| lang | words | typed right, kept | typed wrong, fixed | **broken** (typed right, changed) | missed (typed wrong, kept) | of which accent only | **miscorrected** | glued | glued, split back |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| mixed | 128 | 97 | 6 | **16** | 5 | 2 | **4** | 0 | 0 |

Wrong autocorrections are the two bold columns. A stray space splits one intended word over two commits; those halves count as typed wrong.

## Every word that did not come out right

| lang | outcome | intended | typed | final |
|---|---|---|---|---|
| mixed | broken | call | call | hall |
| mixed | broken | call | call | hall |
| mixed | broken | remote | remote | remonte |
| mixed | broken | send | send | sens |
| mixed | broken | it | it | dit |
| mixed | broken | good | good | gold |
| mixed | broken | see | see | ses |
| mixed | broken | you | you | ou |
| mixed | broken | can | Can | C'an |
| mixed | broken | the | the | thé |
| mixed | broken | grab | grab | grand |
| mixed | broken | the | the | thé |
| mixed | broken | the | The | Thé |
| mixed | broken | call | call | hall |
| mixed | broken | is | is | ils |
| mixed | broken | call | call | hall |
| mixed | miscorrected | forward | forArd | forage |
| mixed | miscorrected | je | He | Hé |
| mixed | miscorrected | you | ylu | lu |
| mixed | miscorrected | to | ti | t'i |
| mixed | missed | décalé | drcale | drcale |
| mixed | missed | à | a | a |
| mixed | missed | soir | soie | soie |
| mixed | missed | friday | fridy | fridy |
| mixed | missed | là | la | la |

