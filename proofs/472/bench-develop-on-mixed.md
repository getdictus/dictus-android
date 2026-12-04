# Keyboard measurement: dictus, emulator replay, spatial autocorrect off, bilingual autocorrect on

commit: `2faa9106`

## Final text

| lang | sentences | words | wrong words | word error rate | char error rate | char error rate, accents ignored | glued words |
|---|---:|---:|---:|---:|---:|---:|---:|
| mixed-1071 | 9 | 43 | 1 | 2.3% | 0.9% | 0.9% | 0 |
| mixed-1077 | 13 | 73 | 0 | 0.0% | 0.0% | 0.0% | 0 |
| mixed | 20 | 128 | 8 | 6.2% | 2.1% | 1.5% | 0 |
| mixed-heldout | 20 | 150 | 15 | 10.0% | 2.2% | 2.1% | 1 |
| mixed-heldout-2 | 20 | 146 | 10 | 6.8% | 2.1% | 1.5% | 0 |

Word errors are a word-level edit distance against the intended sentence; a glued word is a final token that is two consecutive intended words without the space. Ignoring accents leaves the errors that are not a missing accent: with no autocorrect at work, they are the keyboard's wrong keys.

## Taps

| lang | letter taps | wrong letter | of which a stray space | space taps | missed space | missed space landed on |
|---|---:|---:|---:|---:|---:|---|
| mixed-1071 | 185 | 0 (0.0%) | 0 | 43 | 0 (0.0%) | - |
| mixed-1077 | 278 | 0 (0.0%) | 0 | 73 | 0 (0.0%) | - |
| mixed | 498 | 12 (2.4%) | 0 | 128 | 0 (0.0%) | - |
| mixed-heldout | 628 | 15 (2.4%) | 0 | 150 | 1 (0.7%) | `none` 1 |
| mixed-heldout-2 | 598 | 22 (3.7%) | 0 | 146 | 0 (0.0%) | - |

## Time per keystroke, tap to text (ms)

From the finger lifting to the first change of the field, as the app sees it: touch dispatch, the keyboard's own work and the input connection. A keyboard that writes on touch-down is timed from the touch-down instead. Emulator on a shared machine: compare runs of the same session with each other, never with a device.

| lang | key | taps | p50 | p95 | max |
|---|---|---:|---:|---:|---:|
| mixed-1071 | letter | 185 | 1.88 | 2.99 | 44.53 |
| mixed-1071 | space | 43 | 2.64 | 3.69 | 5.83 |
| mixed-1077 | letter | 278 | 1.83 | 2.23 | 14.17 |
| mixed-1077 | space | 73 | 2.62 | 3.32 | 4.22 |
| mixed | letter | 495 | 1.83 | 2.35 | 20.26 |
| mixed | space | 128 | 2.58 | 3.75 | 7.92 |
| mixed-heldout | letter | 624 | 1.84 | 2.33 | 95.68 |
| mixed-heldout | space | 149 | 2.64 | 3.68 | 5.49 |
| mixed-heldout-2 | letter | 595 | 1.83 | 2.31 | 83.68 |
| mixed-heldout-2 | space | 146 | 2.56 | 4.07 | 12.46 |

## Autocorrect, per word the space bar committed

| lang | words | typed right, kept | typed wrong, fixed | **broken** (typed right, changed) | missed (typed wrong, kept) | of which accent only | **miscorrected** | glued | glued, split back |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| mixed-1071 | 43 | 40 | 0 | **0** | 2 | 0 | **1** | 0 | 0 |
| mixed-1077 | 73 | 73 | 0 | **0** | 0 | 0 | **0** | 0 | 0 |
| mixed | 128 | 112 | 8 | **1** | 4 | 2 | **3** | 0 | 0 |
| mixed-heldout | 148 | 125 | 12 | **4** | 6 | 1 | **1** | 1 | 0 |
| mixed-heldout-2 | 146 | 118 | 18 | **2** | 3 | 2 | **5** | 0 | 0 |

Wrong autocorrections are the two bold columns. A stray space splits one intended word over two commits; those halves count as typed wrong.

## Every word that did not come out right

| lang | outcome | intended | typed | final |
|---|---|---|---|---|
| mixed | broken | checker | checker | chercher |
| mixed | miscorrected | décalé | drcale | decals |
| mixed | miscorrected | forward | forArd | forage |
| mixed | miscorrected | je | He | Hé |
| mixed | missed | à | a | a |
| mixed | missed | soir | soie | soie |
| mixed | missed | là | la | la |
| mixed | missed | to | ti | ti |
| mixed-1071 | miscorrected | it's | its | ils |
| mixed-1071 | missed | it's | Its | Its |
| mixed-1071 | missed | it's | Its | Its |
| mixed-heldout | broken | replay | replay | repas |
| mixed-heldout | broken | l'app | l'app | lamp |
| mixed-heldout | broken | don't | don't | dont |
| mixed-heldout | broken | we | We | De |
| mixed-heldout | miscorrected | eu | ej | en |
| mixed-heldout | missed | ce | E | E |
| mixed-heldout | missed | le | vue | vue |
| mixed-heldout | missed | la | l | l |
| mixed-heldout | missed | raté | rate | rate |
| mixed-heldout | missed | wine | xine | xine |
| mixed-heldout | missed | même | me | me |
| mixed-heldout | glued | apporte aussi | apporteaussi | apporteaussi |
| mixed-heldout-2 | broken | we | We | De |
| mixed-heldout-2 | broken | grab | grab | grand |
| mixed-heldout-2 | miscorrected | fichier | fchier | chier |
| mixed-heldout-2 | miscorrected | partagé | pzrtage | partage |
| mixed-heldout-2 | miscorrected | pitch | oitch | match |
| mixed-heldout-2 | miscorrected | lundi | lùdi | lui |
| mixed-heldout-2 | miscorrected | top | yop | hop |
| mixed-heldout-2 | missed | validé | valide | valide |
| mixed-heldout-2 | missed | ça | C | C |
| mixed-heldout-2 | missed | adoré | adore | adore |

