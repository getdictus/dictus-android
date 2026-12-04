# Keyboard measurement: dictus, emulator replay, bilingual autocorrect on

commit: `d24c715e`

## Final text

| lang | sentences | words | wrong words | word error rate | char error rate | char error rate, accents ignored | glued words |
|---|---:|---:|---:|---:|---:|---:|---:|
| mixed-heldout-2 | 18 | 132 | 7 | 5.3% | 1.7% | 1.2% | 0 |

Word errors are a word-level edit distance against the intended sentence; a glued word is a final token that is two consecutive intended words without the space. Ignoring accents leaves the errors that are not a missing accent: with no autocorrect at work, they are the keyboard's wrong keys.

## Taps

| lang | letter taps | wrong letter | of which a stray space | space taps | missed space | missed space landed on |
|---|---:|---:|---:|---:|---:|---|
| mixed-heldout-2 | 539 | 16 (3.0%) | 0 | 132 | 0 (0.0%) | - |

## Time per keystroke, tap to text (ms)

From the finger lifting to the first change of the field, as the app sees it: touch dispatch, the keyboard's own work and the input connection. A keyboard that writes on touch-down is timed from the touch-down instead. Emulator on a shared machine: compare runs of the same session with each other, never with a device.

| lang | key | taps | p50 | p95 | max |
|---|---|---:|---:|---:|---:|
| mixed-heldout-2 | letter | 537 | 1.83 | 2.34 | 86.84 |
| mixed-heldout-2 | space | 132 | 2.23 | 3.62 | 4.45 |

## Autocorrect, per word the space bar committed

| lang | words | typed right, kept | typed wrong, fixed | **broken** (typed right, changed) | missed (typed wrong, kept) | of which accent only | **miscorrected** | glued | glued, split back |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| mixed-heldout-2 | 132 | 110 | 15 | **2** | 3 | 2 | **2** | 0 | 0 |

Wrong autocorrections are the two bold columns. A stray space splits one intended word over two commits; those halves count as typed wrong.

## Every word that did not come out right

| lang | outcome | intended | typed | final |
|---|---|---|---|---|
| mixed-heldout-2 | broken | we | We | De |
| mixed-heldout-2 | broken | grab | grab | grand |
| mixed-heldout-2 | miscorrected | pitch | oitch | match |
| mixed-heldout-2 | miscorrected | lundi | lùdi | lui |
| mixed-heldout-2 | missed | validé | valide | valide |
| mixed-heldout-2 | missed | ça | C | C |
| mixed-heldout-2 | missed | adoré | adore | adore |

