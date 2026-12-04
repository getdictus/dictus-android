# Keyboard measurement: dictus, emulator replay, bilingual autocorrect off

commit: `8e287ea9`

## Final text

| lang | sentences | words | wrong words | word error rate | char error rate | char error rate, accents ignored | glued words |
|---|---:|---:|---:|---:|---:|---:|---:|
| mixed-heldout | 16 | 120 | 28 | 23.3% | 5.6% | 4.6% | 1 |

Word errors are a word-level edit distance against the intended sentence; a glued word is a final token that is two consecutive intended words without the space. Ignoring accents leaves the errors that are not a missing accent: with no autocorrect at work, they are the keyboard's wrong keys.

## Taps

| lang | letter taps | wrong letter | of which a stray space | space taps | missed space | missed space landed on |
|---|---:|---:|---:|---:|---:|---|
| mixed-heldout | 508 | 13 (2.6%) | 0 | 120 | 1 (0.8%) | `none` 1 |

## Time per keystroke, tap to text (ms)

From the finger lifting to the first change of the field, as the app sees it: touch dispatch, the keyboard's own work and the input connection. A keyboard that writes on touch-down is timed from the touch-down instead. Emulator on a shared machine: compare runs of the same session with each other, never with a device.

| lang | key | taps | p50 | p95 | max |
|---|---|---:|---:|---:|---:|
| mixed-heldout | letter | 505 | 1.88 | 2.77 | 46.66 |
| mixed-heldout | space | 119 | 2.30 | 3.57 | 5.03 |

## Autocorrect, per word the space bar committed

| lang | words | typed right, kept | typed wrong, fixed | **broken** (typed right, changed) | missed (typed wrong, kept) | of which accent only | **miscorrected** | glued | glued, split back |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| mixed-heldout | 118 | 85 | 8 | **19** | 5 | 0 | **1** | 1 | 0 |

Wrong autocorrections are the two bold columns. A stray space splits one intended word over two commits; those halves count as typed wrong.

## Every word that did not come out right

| lang | outcome | intended | typed | final |
|---|---|---|---|---|
| mixed-heldout | broken | build | build | huile |
| mixed-heldout | broken | freelance | freelance | relance |
| mixed-heldout | broken | thanks | Thanks | Tanks |
| mixed-heldout | broken | the | the | thé |
| mixed-heldout | broken | with | with | dit |
| mixed-heldout | broken | the | the | thé |
| mixed-heldout | broken | what | What | Chat |
| mixed-heldout | broken | time | time | aime |
| mixed-heldout | broken | the | the | thé |
| mixed-heldout | broken | we | We | De |
| mixed-heldout | broken | had | had | ha |
| mixed-heldout | broken | great | great | grenat |
| mixed-heldout | broken | time | time | aime |
| mixed-heldout | broken | the | the | thé |
| mixed-heldout | broken | beach | beach | beau |
| mixed-heldout | broken | she | She | S'hé |
| mixed-heldout | broken | a | a | à |
| mixed-heldout | broken | with | with | dit |
| mixed-heldout | broken | coffee | coffee | coffre |
| mixed-heldout | miscorrected | eu | ej | en |
| mixed-heldout | missed | ce | E | E |
| mixed-heldout | missed | la | l | l |
| mixed-heldout | missed | dashboard | dashbiard | dashbiard |
| mixed-heldout | missed | does | dors | dors |
| mixed-heldout | missed | même | me | me |
| mixed-heldout | glued | apporte aussi | apporteaussi | apporteaussi |

