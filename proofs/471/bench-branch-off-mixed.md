# Keyboard measurement: dictus, emulator replay, spatial autocorrect off, bilingual autocorrect off

commit: `c7ad018c`

## Final text

| lang | sentences | words | wrong words | word error rate | char error rate | char error rate, accents ignored | glued words |
|---|---:|---:|---:|---:|---:|---:|---:|
| mixed-1071 | 9 | 43 | 17 | 39.5% | 9.9% | 8.1% | 0 |
| mixed-1077 | 13 | 73 | 39 | 53.4% | 12.4% | 10.1% | 0 |
| mixed | 20 | 128 | 30 | 23.4% | 7.6% | 6.4% | 0 |
| mixed-heldout | 20 | 150 | 38 | 25.3% | 6.1% | 5.0% | 1 |
| mixed-heldout-2 | 20 | 146 | 36 | 24.7% | 7.2% | 5.9% | 0 |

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
| mixed-1071 | letter | 185 | 1.84 | 2.77 | 59.73 |
| mixed-1071 | space | 43 | 2.32 | 3.69 | 5.53 |
| mixed-1077 | letter | 278 | 1.85 | 3.72 | 65.05 |
| mixed-1077 | space | 73 | 2.85 | 3.64 | 5.17 |
| mixed | letter | 495 | 1.80 | 2.80 | 33.75 |
| mixed | space | 128 | 2.23 | 3.53 | 4.82 |
| mixed-heldout | letter | 624 | 1.80 | 2.35 | 58.55 |
| mixed-heldout | space | 149 | 2.22 | 3.52 | 5.14 |
| mixed-heldout-2 | letter | 595 | 1.81 | 2.87 | 86.66 |
| mixed-heldout-2 | space | 146 | 2.27 | 3.67 | 7.44 |

## Autocorrect, per word the space bar committed

| lang | words | typed right, kept | typed wrong, fixed | **broken** (typed right, changed) | missed (typed wrong, kept) | of which accent only | **miscorrected** | glued | glued, split back |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| mixed-1071 | 43 | 26 | 0 | **14** | 0 | 0 | **3** | 0 | 0 |
| mixed-1077 | 73 | 34 | 0 | **39** | 0 | 0 | **0** | 0 | 0 |
| mixed | 128 | 92 | 6 | **21** | 4 | 2 | **5** | 0 | 0 |
| mixed-heldout | 148 | 104 | 10 | **25** | 8 | 1 | **1** | 1 | 0 |
| mixed-heldout-2 | 146 | 95 | 15 | **25** | 4 | 2 | **7** | 0 | 0 |

Wrong autocorrections are the two bold columns. A stray space splits one intended word over two commits; those halves count as typed wrong.

## Every word that did not come out right

| lang | outcome | intended | typed | final |
|---|---|---|---|---|
| mixed | broken | call | call | hall |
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
| mixed | missed | à | a | a |
| mixed | missed | soir | soie | soie |
| mixed | missed | là | la | la |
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
| mixed-1077 | broken | its | Its | Ils |
| mixed-1077 | broken | tail | tail | t'ail |
| mixed-1077 | broken | is | is | ils |
| mixed-1077 | broken | letter | Letter | Lettre |
| mixed-1077 | broken | from | from | trop |
| mixed-1077 | broken | my | my | m'y |
| mixed-1077 | broken | monday | Monday | Monde |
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
| mixed-heldout | broken | build | build | huile |
| mixed-heldout | broken | replay | replay | repas |
| mixed-heldout | broken | freelance | freelance | relance |
| mixed-heldout | broken | safe | safe | sage |
| mixed-heldout | broken | thanks | Thanks | Tanks |
| mixed-heldout | broken | the | the | thé |
| mixed-heldout | broken | with | with | dit |
| mixed-heldout | broken | the | the | thé |
| mixed-heldout | broken | what | What | Chat |
| mixed-heldout | broken | time | time | aime |
| mixed-heldout | broken | the | the | thé |
| mixed-heldout | broken | perfect | Perfect | Perdent |
| mixed-heldout | broken | don't | don't | dont |
| mixed-heldout | broken | forget | forget | forger |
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
| mixed-heldout | missed | le | vue | vue |
| mixed-heldout | missed | la | l | l |
| mixed-heldout | missed | raté | rate | rate |
| mixed-heldout | missed | dashboard | dashbiard | dashbiard |
| mixed-heldout | missed | does | dors | dors |
| mixed-heldout | missed | wine | xine | xine |
| mixed-heldout | missed | même | me | me |
| mixed-heldout | glued | apporte aussi | apporteaussi | apporteaussi |
| mixed-heldout-2 | broken | check | check | chef |
| mixed-heldout-2 | broken | can | Can | C'an |
| mixed-heldout-2 | broken | you | you | ou |
| mixed-heldout-2 | broken | send | send | sens |
| mixed-heldout-2 | broken | the | the | thé |
| mixed-heldout-2 | broken | the | The | Thé |
| mixed-heldout-2 | broken | moved | moved | monde |
| mixed-heldout-2 | broken | was | was | pas |
| mixed-heldout-2 | broken | stuck | stuck | stick |
| mixed-heldout-2 | broken | traffic | traffic | trafic |
| mixed-heldout-2 | broken | this | this | tais |
| mixed-heldout-2 | broken | no | No | N'o |
| mixed-heldout-2 | broken | worries | worries | sorties |
| mixed-heldout-2 | broken | see | see | ses |
| mixed-heldout-2 | broken | you | you | ou |
| mixed-heldout-2 | broken | the | the | thé |
| mixed-heldout-2 | broken | we | We | De |
| mixed-heldout-2 | broken | grab | grab | grand |
| mixed-heldout-2 | broken | when | when | bien |
| mixed-heldout-2 | broken | you | you | ou |
| mixed-heldout-2 | broken | ready | ready | rendu |
| mixed-heldout-2 | broken | the | The | Thé |
| mixed-heldout-2 | broken | good | good | gold |
| mixed-heldout-2 | broken | you | you | ou |
| mixed-heldout-2 | broken | the | the | thé |
| mixed-heldout-2 | miscorrected | fichier | fchier | chier |
| mixed-heldout-2 | miscorrected | partagé | pzrtage | partage |
| mixed-heldout-2 | miscorrected | pitch | oitch | match |
| mixed-heldout-2 | miscorrected | lundi | lùdi | lui |
| mixed-heldout-2 | miscorrected | know | lnow | nos |
| mixed-heldout-2 | miscorrected | feature | feagure | draguer |
| mixed-heldout-2 | miscorrected | top | yop | hop |
| mixed-heldout-2 | missed | validé | valide | valide |
| mixed-heldout-2 | missed | ça | C | C |
| mixed-heldout-2 | missed | adoré | adore | adore |
| mixed-heldout-2 | missed | afternoon | adternoon | adternoon |

