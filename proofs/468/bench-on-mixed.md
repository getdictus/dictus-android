# Keyboard measurement: dictus, emulator replay, bilingual autocorrect on

commit: `8e287ea9`

## Final text

| lang | sentences | words | wrong words | word error rate | char error rate | char error rate, accents ignored | glued words |
|---|---:|---:|---:|---:|---:|---:|---:|
| mixed | 17 | 110 | 7 | 6.4% | 2.3% | 1.7% | 0 |

Word errors are a word-level edit distance against the intended sentence; a glued word is a final token that is two consecutive intended words without the space. Ignoring accents leaves the errors that are not a missing accent: with no autocorrect at work, they are the keyboard's wrong keys.

## Taps

| lang | letter taps | wrong letter | of which a stray space | space taps | missed space | missed space landed on |
|---|---:|---:|---:|---:|---:|---|
| mixed | 426 | 12 (2.8%) | 0 | 110 | 0 (0.0%) | - |

## Time per keystroke, tap to text (ms)

From the finger lifting to the first change of the field, as the app sees it: touch dispatch, the keyboard's own work and the input connection. A keyboard that writes on touch-down is timed from the touch-down instead. Emulator on a shared machine: compare runs of the same session with each other, never with a device.

| lang | key | taps | p50 | p95 | max |
|---|---|---:|---:|---:|---:|
| mixed | letter | 423 | 1.85 | 2.50 | 10.95 |
| mixed | space | 110 | 2.45 | 3.69 | 7.02 |

## Autocorrect, per word the space bar committed

| lang | words | typed right, kept | typed wrong, fixed | **broken** (typed right, changed) | missed (typed wrong, kept) | of which accent only | **miscorrected** | glued | glued, split back |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| mixed | 110 | 95 | 8 | **1** | 3 | 1 | **3** | 0 | 0 |

Wrong autocorrections are the two bold columns. A stray space splits one intended word over two commits; those halves count as typed wrong.

## Every word that did not come out right

| lang | outcome | intended | typed | final |
|---|---|---|---|---|
| mixed | broken | checker | checker | chercher |
| mixed | miscorrected | décalé | drcale | decals |
| mixed | miscorrected | forward | forArd | forage |
| mixed | miscorrected | je | He | Hé |
| mixed | missed | soir | soie | soie |
| mixed | missed | là | la | la |
| mixed | missed | to | ti | ti |

