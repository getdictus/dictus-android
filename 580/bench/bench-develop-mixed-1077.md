# Keyboard measurement: dictus, emulator replay

commit: `e6e68acc`

## Final text

| lang | sentences | words | wrong words | word error rate | char error rate | char error rate, accents ignored | glued words |
|---|---:|---:|---:|---:|---:|---:|---:|
| mixed-1077 | 13 | 73 | 38 | 52.1% | 11.8% | 9.5% | 0 |

Word errors are a word-level edit distance against the intended sentence; a glued word is a final token that is two consecutive intended words without the space. Ignoring accents leaves the errors that are not a missing accent: with no autocorrect at work, they are the keyboard's wrong keys.

## Taps

| lang | letter taps | wrong letter | of which a stray space | space taps | missed space | missed space landed on |
|---|---:|---:|---:|---:|---:|---|
| mixed-1077 | 278 | 0 (0.0%) | 0 | 73 | 0 (0.0%) | - |

## Time per keystroke, tap to text (ms)

From the finger lifting to the first change of the field, as the app sees it: touch dispatch, the keyboard's own work and the input connection. A keyboard that writes on touch-down is timed from the touch-down instead. Emulator on a shared machine: compare runs of the same session with each other, never with a device.

| lang | key | taps | p50 | p95 | max |
|---|---|---:|---:|---:|---:|
| mixed-1077 | letter | 278 | 2.61 | 20.59 | 485.10 |
| mixed-1077 | space | 73 | 3.16 | 6.48 | 20.17 |

## Autocorrect, per word the space bar committed

| lang | words | typed right, kept | typed wrong, fixed | **broken** (typed right, changed) | missed (typed wrong, kept) | of which accent only | **miscorrected** | glued | glued, split back |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| mixed-1077 | 73 | 35 | 0 | **38** | 0 | 0 | **0** | 0 | 0 |

Wrong autocorrections are the two bold columns. A stray space splits one intended word over two commits; those halves count as typed wrong.

## Every word that did not come out right

| lang | outcome | intended | typed | final |
|---|---|---|---|---|
| mixed-1077 | broken | its | Its | Ils |
| mixed-1077 | broken | tail | tail | t'ail |
| mixed-1077 | broken | is | is | ils |
| mixed-1077 | broken | letter | Letter | Lettre |
| mixed-1077 | broken | from | from | trop |
| mixed-1077 | broken | my | my | m'y |
| mixed-1077 | broken | is | is | ils |
| mixed-1077 | broken | the | The | Thé |
| mixed-1077 | broken | was | was | pas |
| mixed-1077 | broken | good | good | gold |
| mixed-1077 | broken | and | and | ans |
| mixed-1077 | broken | the | the | thé |
| mixed-1077 | broken | view | view | vie |
| mixed-1077 | broken | was | was | pas |
| mixed-1077 | broken | the | The | Thé |
| mixed-1077 | broken | was | was | pas |
| mixed-1077 | broken | good | good | gold |
| mixed-1077 | broken | and | and | ans |
| mixed-1077 | broken | the | the | thé |
| mixed-1077 | broken | view | view | vie |
| mixed-1077 | broken | was | was | pas |
| mixed-1077 | broken | the | The | Thé |
| mixed-1077 | broken | was | was | pas |
| mixed-1077 | broken | good | good | gold |
| mixed-1077 | broken | and | and | ans |
| mixed-1077 | broken | the | the | thé |
| mixed-1077 | broken | view | view | vie |
| mixed-1077 | broken | was | was | pas |
| mixed-1077 | broken | the | The | Thé |
| mixed-1077 | broken | was | was | pas |
| mixed-1077 | broken | good | good | gold |
| mixed-1077 | broken | and | and | ans |
| mixed-1077 | broken | the | the | thé |
| mixed-1077 | broken | view | view | vie |
| mixed-1077 | broken | was | was | pas |
| mixed-1077 | broken | its | Its | Ils |
| mixed-1077 | broken | tail | tail | t'ail |
| mixed-1077 | broken | is | is | ils |

