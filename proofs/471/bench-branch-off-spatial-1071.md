# Keyboard measurement: dictus, emulator replay, spatial autocorrect on, bilingual autocorrect off

commit: `c7ad018c`

## Final text

| lang | sentences | words | wrong words | word error rate | char error rate | char error rate, accents ignored | glued words |
|---|---:|---:|---:|---:|---:|---:|---:|
| mixed-1071 | 9 | 43 | 17 | 39.5% | 9.9% | 8.1% | 0 |

Word errors are a word-level edit distance against the intended sentence; a glued word is a final token that is two consecutive intended words without the space. Ignoring accents leaves the errors that are not a missing accent: with no autocorrect at work, they are the keyboard's wrong keys.

## Taps

| lang | letter taps | wrong letter | of which a stray space | space taps | missed space | missed space landed on |
|---|---:|---:|---:|---:|---:|---|
| mixed-1071 | 185 | 0 (0.0%) | 0 | 43 | 0 (0.0%) | - |

## Time per keystroke, tap to text (ms)

From the finger lifting to the first change of the field, as the app sees it: touch dispatch, the keyboard's own work and the input connection. A keyboard that writes on touch-down is timed from the touch-down instead. Emulator on a shared machine: compare runs of the same session with each other, never with a device.

| lang | key | taps | p50 | p95 | max |
|---|---|---:|---:|---:|---:|
| mixed-1071 | letter | 185 | 1.90 | 2.61 | 79.02 |
| mixed-1071 | space | 43 | 5.39 | 11.11 | 29.93 |

## Autocorrect, per word the space bar committed

| lang | words | typed right, kept | typed wrong, fixed | **broken** (typed right, changed) | missed (typed wrong, kept) | of which accent only | **miscorrected** | glued | glued, split back |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| mixed-1071 | 43 | 26 | 0 | **14** | 0 | 0 | **3** | 0 | 0 |

Wrong autocorrections are the two bold columns. A stray space splits one intended word over two commits; those halves count as typed wrong.

## Every word that did not come out right

| lang | outcome | intended | typed | final |
|---|---|---|---|---|
| mixed-1071 | broken | good | good | gold |
| mixed-1071 | broken | idea | idea | idée |
| mixed-1071 | broken | the | The | Thé |
| mixed-1071 | broken | was | was | pas |
| mixed-1071 | broken | the | The | Thé |
| mixed-1071 | broken | view | view | vie |
| mixed-1071 | broken | was | was | pas |
| mixed-1071 | broken | we | We | De |
| mixed-1071 | broken | can | can | c'an |
| mixed-1071 | broken | now | now | nos |
| mixed-1071 | broken | we | we | je |
| mixed-1071 | broken | stay | stay | star |
| mixed-1071 | broken | good | good | gold |
| mixed-1071 | broken | idea | idea | idée |
| mixed-1071 | miscorrected | it's | Its | Ils |
| mixed-1071 | miscorrected | it's | its | ils |
| mixed-1071 | miscorrected | it's | Its | Ils |

