# Device layout audit before the Play Store release (#339)

Run on 2026-12-24 on `develop` `9824ed37`. The keyboard and the app screens, in French, on ten emulator profiles. This is the fourth pass: the first three (2026-11-12, 2026-12-08, 2026-12-13, last captures on [`proofs/339-v3`](https://github.com/getdictus/dictus-android/tree/proofs/339-v3)) found defects that are all fixed since, and this one takes every profile again on the current code.

## Result

**No release blocker.** No key is cut on any profile, in portrait or landscape. Five visible defects, all present in `9824ed37`: #578 and #579 fix four of them, and the release build needs both merged. The fifth belongs to the key grid and is left to #557 and #135. Two cosmetic ones are left as they are.

| # | Severity | Defect | Profiles | Capture | Status |
| --- | --- | --- | --- | --- | --- |
| 1 | Visible | « On prépare votre modèle » does not scroll in landscape. The progress card is cut, and after a failed download « Réessayer » is out of reach until the phone is turned back | phones and `fold-ferme`, landscape | `petit55` and `grand67`, `07-attente-modele-paysage` | Fix in #578 |
| 2 | Visible | Same screen: « Préparation pour ce téléphone » and « Le téléchargement continue si vous quittez l'app. » end in « … ». With the large font, so does the title of the failure page | `petit55`, `budget65`, `police`, `fold-ferme` | `07-attente-modele-portrait` | Fix in #578 |
| 3 | Visible | Android 15 and later, light theme: ⌄ and the keyboard button under the keys are white on near white | `grand67` | `clair-20-clavier-lettres-portrait` | Fix in #579 |
| 4 | Visible | The strip under the light keyboard is black up to Android 14, grey on Android 16 with 3 buttons | every profile but `grand67` | `clair-20-clavier-lettres-portrait` | Fix in #579 |
| 5 | Visible | In landscape the keyboard leaves 49 dp under the status bar. Google Messages' field is clipped while typing, and hidden while recording | `fold-ferme` | `20-clavier-lettres-paysage`, `25-clavier-dictee-paysage` | Key grid, see below |
| 6 | Cosmetic | « C'est prêt » in landscape: the button hides the title until the page is scrolled | phones, landscape | `06-pret-paysage` | Not fixed, see below |
| 7 | Cosmetic | « Microphone » in landscape: the button hides the explanation, and the title on `police` | phones, landscape | `04-microphone-paysage` | Not fixed, see below |

Defects 6 and 7 follow the rule of iOS onboarding: a page that is too tall scrolls under pinned buttons ([`OnboardingShell.swift` L276-300](https://github.com/getdictus/dictus-ios/blob/63e2b59a465488d4d81038853f856031ca890cb4/DictusApp/Onboarding/OnboardingShell.swift#L276-L300)). Everything can be reached by scrolling. Changing it is a design choice for both apps.

### For the key grid issues (#557, #135)

- Defect 5. A row is 40 dp high at least in landscape, so on a 336 dp high window the four rows, the bar and the navigation band leave 49 dp, less than the 56 dp a text field needs (`MIN_ROOM_ABOVE_KEYBOARD_DP`, #355). On `fold-ferme` the keyboard's log says Android did not ask for the fullscreen mode (« system default false »), so the fallback of #355 does not apply. `police` is just as tight, but Messages shows its field there, cut by a few dp at the bottom.
- The number row (#135) is on `develop` behind a debug switch, off by default, and was not captured. It is drawn in portrait only (`KeyboardSizing.drawsNumberRow`), so it does not make defect 5 worse. In portrait it adds one row pitch, 43 to 56 dp on the phone profiles; the table below gives the room there is.
- The uneven outer key gaps are #557 and are not repeated here.

### Seen, not ranked

Typing « bonj » into an empty Google Messages field in portrait sometimes gave « BOnj »: the automatic capital stayed on for the second letter. Seen on `std61`, `ratio21` and `fold-ferme`. On `std61`, a script gave a wrong capital in 2 runs out of 5 with no pause after the first letter, and in none of 15 runs with a pause of 0.3, 1 or 3 seconds. The emulator is slower than a phone, so this needs a check by fast typing on a real one.

On `std61`, the first time « Dictus Voice » opened after a boot, Google Messages left a gap of about 33 dp under its field in 3 boots out of 4. It did not come back on later openings, and nothing was hidden.

## Profiles

Sizes, AVD setup and emulator limits are in [`docs/device-profiles.md`](../device-profiles.md). One contact sheet per profile, plus every capture and the measurements (`metrics.jsonl`), on [`proofs/581`](https://github.com/getdictus/dictus-android/tree/proofs/581/581).

| Profile | Size (dp) | Density | Android | Navigation | Stands for | Contact sheet |
| --- | --- | --- | --- | --- | --- | --- |
| `petit55` | 360x640, 16:9 | hdpi | 10 | 3-button | small, old entry-level phones | [sheet](https://github.com/getdictus/dictus-android/blob/proofs/581/581/petit55.jpg) |
| `budget65` | 360x800, 20:9 | xhdpi | 12 | 3-button | entry-level phones | [sheet](https://github.com/getdictus/dictus-android/blob/proofs/581/581/budget65.jpg) |
| `std61` | 411x914, 20:9 | 420 dpi | 14 | gestures | standard phones | [sheet](https://github.com/getdictus/dictus-android/blob/proofs/581/581/std61.jpg) |
| `grand67` | 411x891, 19.5:9 | xxxhdpi | 15 | gestures | large flagships | [sheet](https://github.com/getdictus/dictus-android/blob/proofs/581/581/grand67.jpg) |
| `ratio21` | 392x916, 21:9 | 440 dpi | 16 | 3-button | the tallest phones | [sheet](https://github.com/getdictus/dictus-android/blob/proofs/581/581/ratio21.jpg) |
| `police` | 341x740, 19.5:9 | 506 dpi | 11 | gestures | font size 1.3 and larger display size | [sheet](https://github.com/getdictus/dictus-android/blob/proofs/581/581/police.jpg) |
| `fold-ferme` | 336x841 | 420 dpi | 14 | gestures | foldable, closed | [sheet](https://github.com/getdictus/dictus-android/blob/proofs/581/581/fold-ferme.jpg) |
| `fold-ouvert` | 673x841 | 420 dpi | 14 | gestures | foldable, open | [sheet](https://github.com/getdictus/dictus-android/blob/proofs/581/581/fold-ouvert.jpg) |
| `tab8` | 800x1280, 16:10 | mdpi | 13 | 3-button | 8" tablets | [sheet](https://github.com/getdictus/dictus-android/blob/proofs/581/581/tab8.jpg) |
| `tab11` | 1280x800, 16:10 | xhdpi | 14 | gestures, taskbar | 11" tablets | [sheet](https://github.com/getdictus/dictus-android/blob/proofs/581/581/tab11.jpg) |

### Which devices they stand for

Read on 2026-12-23. The target was 80 to 90 % of the Android devices in use. It is met on the Android version alone (93.0 %). No public source crosses version, screen size and density, so there is no combined figure, and the size statistics below include iPhones and iPads: they show which sizes are common, not a share of Android devices.

- **Android version.** Google Play distribution of 2026-10-01, via [composables.com](https://composables.com/android-distribution-chart): API 29 5.7 %, 30 10.5 %, 31 9.6 %, 33 11.8 %, 34 15.3 %, 35 14.7 %, 36 25.4 %. The seven versions used add up to 93.0 %. [StatCounter, November 2026](https://gs.statcounter.com/android-version-market-share/mobile-tablet/worldwide), phones and tablets, gives Android 17 10.94 %, which no profile covers.
- **Phone size.** [StatCounter, November 2026](https://gs.statcounter.com/screen-resolution-stats/mobile/worldwide), iPhones included: 414x896 12.29 %, 360x800 9.19 %, 384x832 6.61 %, 390x844 5 %, 393x873 3.91 %, 360x780 3.03 %. All are 360 to 414 dp wide and 780 to 896 dp high. The phone profiles go from 341 to 411 dp wide and 640 to 916 dp high.
- **Tablet size.** [StatCounter, November 2026](https://gs.statcounter.com/screen-resolution-stats/tablet/worldwide), iPads included: 1280x800 8.07 % and 800x1280 7.85 % are the two most common, and are the two tablet profiles. Tablets are 1.58 % of web traffic ([platform share, November 2026](https://gs.statcounter.com/platform-market-share/desktop-mobile-tablet/worldwide)).
- **Font size.** About 25 % of Android users enlarge it (Appt.org, quoted by ProAndroidDev, undated).

## Measurements

In dp, dark theme. « Above the keyboard » is the distance from the top of the screen to the keyboard's bar, status bar included.

| Profile | Keyboard width | Row pitch, portrait / landscape | Above the keyboard, portrait / landscape |
| --- | --- | --- | --- |
| `petit55` | 360.0 / 592.0 | 42.7 / 40.0 | 364 / 142 |
| `budget65` | 360.0 / 752.0 | 48.5 / 40.0 | 502 / 142 |
| `std61` | 411.4 / 914.3 | 55.6 / 40.0 | 588 / 146 |
| `grand67` | 411.4 / 891.4 | 55.4 / 40.0 | 565 / 146 |
| `ratio21` | 392.7 / 868.4 | 53.1 / 40.0 | 600 / 175 |
| `police` | 341.5 / 739.9 | 46.2 / 40.2 | 452 / 76 |
| `fold-ferme` | 336.8 / 841.1 | 45.3 / 40.0 | 555 / 71 |
| `fold-ouvert` | 599.6 / 599.6 | 54.1 / 54.1 | 521 / 352 |
| `tab8` | 600.0 / 600.0 | 54.0 / 54.0 | 960 / 478 |
| `tab11` | 600.0 / 600.0 | 54.0 / 54.0 | 960 / 478 |

Rows are never under 40 dp, and the keyboard is centred and 600 dp wide on large screens. The least room is in landscape on `fold-ferme` and `police` (defect 5).

## Method and limits

- Debug build of `9824ed37` with the emulator ABI, one emulator at a time. Each profile: seven onboarding screens, Accueil, Modèles, Réglages, the keyboard (letters, suggestions, accents, 123, emoji, recording) in portrait and landscape with the dark theme, and a shorter pass in portrait with the light theme.
- On phones the keyboard was captured over the composer of Google Messages, whose field sits at the bottom of the screen, where a keyboard would hide it.
- `fold-ferme` is a window size set on the open foldable. A real outer screen has other cutouts, and no taskbar.
- On `fold-ouvert`, `tab8` and `tab11`, Messages opened its search field, at the top of the screen, instead of the composer. That the field stays visible rests there on the « Essayez maintenant » screen of Dictus.
- On `std61` the wait for the model was captured in portrait only: the download ended before the rotation.
- Android 17 was not tested: no system image on the audit machine.
- Android 12L (API 32) was not tested.
- An emulator says nothing about touch feel, brightness or a manufacturer's own navigation bar.
