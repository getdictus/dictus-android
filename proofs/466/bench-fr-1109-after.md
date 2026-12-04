# Keyboard measurement: dictus, emulator replay, spatial autocorrect off, spatial context off

commit: `36f71bca`

## Final text

| lang | sentences | words | wrong words | word error rate | char error rate | char error rate, accents ignored | glued words |
|---|---:|---:|---:|---:|---:|---:|---:|
| fr-1109 | 6 | 14 | 4 | 28.6% | 16.4% | 13.7% | 0 |

Word errors are a word-level edit distance against the intended sentence; a glued word is a final token that is two consecutive intended words without the space. Ignoring accents leaves the errors that are not a missing accent: with no autocorrect at work, they are the keyboard's wrong keys.

## Taps

| lang | letter taps | wrong letter | of which a stray space | space taps | missed space | missed space landed on |
|---|---:|---:|---:|---:|---:|---|
| fr-1109 | 63 | 2 (3.2%) | 0 | 14 | 0 (0.0%) | - |

## Time per keystroke, tap to text (ms)

From the finger lifting to the first change of the field, as the app sees it: touch dispatch, the keyboard's own work and the input connection. A keyboard that writes on touch-down is timed from the touch-down instead. Emulator on a shared machine: compare runs of the same session with each other, never with a device.

| lang | key | taps | p50 | p95 | max |
|---|---|---:|---:|---:|---:|
| fr-1109 | letter | 61 | 2.04 | 7.15 | 26.09 |
| fr-1109 | space | 14 | 2.99 | 4.68 | 4.68 |

## Autocorrect, per word the space bar committed

| lang | words | typed right, kept | typed wrong, fixed | **broken** (typed right, changed) | missed (typed wrong, kept) | of which accent only | **miscorrected** | glued | glued, split back |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| fr-1109 | 14 | 7 | 3 | **0** | 0 | 0 | **4** | 0 | 0 |

Wrong autocorrections are the two bold columns. A stray space splits one intended word over two commits; those halves count as typed wrong.

## Every word that did not come out right

| lang | outcome | intended | typed | final |
|---|---|---|---|---|
| fr-1109 | miscorrected | bien | bié | blé |
| fr-1109 | miscorrected | bien | bir | air |
| fr-1109 | miscorrected | bien | bir | air |
| fr-1109 | miscorrected | bien | bié | blé |

