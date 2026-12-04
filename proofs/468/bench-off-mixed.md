# Keyboard measurement: dictus, emulator replay, bilingual autocorrect off

commit: `8e287ea9`

## Final text

| lang | sentences | words | wrong words | word error rate | char error rate | char error rate, accents ignored | glued words |
|---|---:|---:|---:|---:|---:|---:|---:|
| mixed | 17 | 110 | 28 | 25.5% | 8.5% | 7.3% | 0 |

Word errors are a word-level edit distance against the intended sentence; a glued word is a final token that is two consecutive intended words without the space. Ignoring accents leaves the errors that are not a missing accent: with no autocorrect at work, they are the keyboard's wrong keys.

## Taps

| lang | letter taps | wrong letter | of which a stray space | space taps | missed space | missed space landed on |
|---|---:|---:|---:|---:|---:|---|
| mixed | 426 | 12 (2.8%) | 0 | 110 | 0 (0.0%) | - |

## Time per keystroke, tap to text (ms)

From the finger lifting to the first change of the field, as the app sees it: touch dispatch, the keyboard's own work and the input connection. A keyboard that writes on touch-down is timed from the touch-down instead. Emulator on a shared machine: compare runs of the same session with each other, never with a device.

| lang | key | taps | p50 | p95 | max |
|---|---|---:|---:|---:|---:|
| mixed | letter | 423 | 1.91 | 4.17 | 16.24 |
| mixed | space | 110 | 2.31 | 3.58 | 4.58 |

## Autocorrect, per word the space bar committed

| lang | words | typed right, kept | typed wrong, fixed | **broken** (typed right, changed) | missed (typed wrong, kept) | of which accent only | **miscorrected** | glued | glued, split back |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| mixed | 110 | 76 | 6 | **20** | 3 | 1 | **5** | 0 | 0 |

Wrong autocorrections are the two bold columns. A stray space splits one intended word over two commits; those halves count as typed wrong.

## Every word that did not come out right

| lang | outcome | intended | typed | final |
|---|---|---|---|---|
| mixed | broken | call | call | hall |
| mixed | broken | remote | remote | remonte |
| mixed | broken | checker | checker | chercher |
| mixed | broken | send | send | sens |
| mixed | broken | it | it | dit |
| mixed | broken | good | good | gold |
| mixed | broken | see | see | ses |
| mixed | broken | you | you | ou |
| mixed | broken | can | Can | C'an |
| mixed | broken | check | check | chef |
| mixed | broken | the | the | thé |
| mixed | broken | numbers | numbers | nombres |
| mixed | broken | grab | grab | grand |
| mixed | broken | the | the | thé |
| mixed | broken | the | The | Thé |
| mixed | broken | call | call | hall |
| mixed | broken | is | is | ils |
| mixed | broken | moved | moved | monde |
| mixed | broken | monday | monday | monde |
| mixed | broken | call | call | hall |
| mixed | miscorrected | forward | forArd | forage |
| mixed | miscorrected | je | He | Hé |
| mixed | miscorrected | you | ylu | lu |
| mixed | miscorrected | friday | fridy | fric |
| mixed | miscorrected | to | ti | t'i |
| mixed | missed | décalé | drcale | drcale |
| mixed | missed | soir | soie | soie |
| mixed | missed | là | la | la |

