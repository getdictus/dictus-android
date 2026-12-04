# Keyboard measurement: dictus, emulator replay, bilingual autocorrect off, en keyboard

commit: `0c7db46a`

## Final text

| lang | sentences | words | wrong words | word error rate | char error rate | char error rate, accents ignored | glued words |
|---|---:|---:|---:|---:|---:|---:|---:|
| mixed-1077 | 13 | 73 | 6 | 8.2% | 3.3% | 3.3% | 0 |

Word errors are a word-level edit distance against the intended sentence; a glued word is a final token that is two consecutive intended words without the space. Ignoring accents leaves the errors that are not a missing accent: with no autocorrect at work, they are the keyboard's wrong keys.

## Taps

| lang | letter taps | wrong letter | of which a stray space | space taps | missed space | missed space landed on |
|---|---:|---:|---:|---:|---:|---|
| mixed-1077 | 278 | 0 (0.0%) | 0 | 73 | 0 (0.0%) | - |

## Time per keystroke, tap to text (ms)

From the finger lifting to the first change of the field, as the app sees it: touch dispatch, the keyboard's own work and the input connection. A keyboard that writes on touch-down is timed from the touch-down instead. Emulator on a shared machine: compare runs of the same session with each other, never with a device.

| lang | key | taps | p50 | p95 | max |
|---|---|---:|---:|---:|---:|
| mixed-1077 | letter | 278 | 2.12 | 10.51 | 82.14 |
| mixed-1077 | space | 73 | 2.47 | 3.92 | 5.87 |

## Autocorrect, per word the space bar committed

| lang | words | typed right, kept | typed wrong, fixed | **broken** (typed right, changed) | missed (typed wrong, kept) | of which accent only | **miscorrected** | glued | glued, split back |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| mixed-1077 | 73 | 67 | 0 | **6** | 0 | 0 | **0** | 0 | 0 |

Wrong autocorrections are the two bold columns. A stray space splits one intended word over two commits; those halves count as typed wrong.

## Every word that did not come out right

| lang | outcome | intended | typed | final |
|---|---|---|---|---|
| mixed-1077 | broken | pense | pense | sense |
| mixed-1077 | broken | pense | pense | sense |
| mixed-1077 | broken | autrement | Autrement | Agreement |
| mixed-1077 | broken | reste | reste | reset |
| mixed-1077 | broken | doucement | Doucement | Document |
| mixed-1077 | broken | samedi | Samedi | Same |

