# Proofs for #580 (closes #433): bilingual French + English autocorrect on by default

- **Head tested:** `e6e68acc1d9218a33e68140cc84332a64cecc123`. **Before:** develop `9824ed37a0c7883365212a0a238fa8bc8f57d40b`.
- **PR head:** `7bdeeaf7efa397aa3a16232479e0b66222fbd4f0`. After the tested commit, `a88447d0` only changes logging, and `7bdeeaf7` only changes what happens while suggestions and autocorrect are both off (see [Review fix](#review-fix-both-settings-off)). Nothing visible changes, so the captures and the bench were not redone.
- **Where:** emulator `dictus_api35` (Android 15), 2026-12-24, French keyboard, debug builds with `-Pdictus.emulatorAbi=true`. Each installed APK was checked by sha256 against its build (`installed.txt`).

## Typing

| File | What it shows |
|---|---|
| `before-after-raining.mp4` | `its raining franchement its a good idea`, typed key by key. Before: `Ils raining franchement ils a gold idée`. After: `It's raining franchement it's a good idea` |
| `before-after-mixed.mp4` | `on se fait un call demain the view was magnifique`. Before: `hall`, `thé vie pas`. After: as typed |
| `typing-side-by-side-ios.png` | First sentence next to the iOS simulator capture of dictus-ios #1086. That capture predates iOS #1116, which then fixed its first word (`Ils` → `It's`) |
| `typing-mixed-before-after.png` | Last frame of the second sentence. The field scrolled, so the first letters are out of view |

There is no iOS capture of the second sentence. Its iOS reference is the code: `DictusCore/Sources/DictusCore/LanguageDetection/BilingualCheck.swift`.

## Settings

`settings-side-by-side-ios.png`: iOS Réglages › Clavier (capture of dictus-ios #1129), Android before, Android after on a French keyboard (on) and on a Spanish one (greyed). No setting was touched before the French capture: this is the default.

## Keyboard start

`start-develop.txt`, `start-branch.txt`: log of one start. The branch opens the dictionaries once, with `partner=en`. Memory is one reading each.

## Bench

`tools/keyboard-bench/run.sh`, whole runs. `bench-develop-*` is develop, `bench-branch-*` this PR with the setting untouched, `bench-off-fr` this PR with the setting off.

| Run | Wrong words, develop | Wrong words, this PR |
|---|---|---|
| fr | 9 | 9 |
| en | 10 | 10 |
| mixed-1071 | 17 | 0 |
| mixed-1077 | 38 | 0 |
| mixed | 25 | 7 |

`commits.tsv` and `texts.tsv` are identical byte for byte between develop, this PR and this PR with the setting off (fr), and between develop and this PR (en).

In the `mixed-1071` report, `Its` is listed as missed: the table looks at each space, and `Its` becomes `It's` one word later. The final text has no wrong word.

## Not proven here

Real fingers on a real phone.

## Review fix: both settings off

`review-both-off.txt`: the same tests on `a88447d0` (4 fail) and on the fix (all pass). They run the real keyboard service, typed key by key into a text field, with small test dictionaries. No emulator was used: the fix has no visible effect.
