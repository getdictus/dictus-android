# Appearance (Spécifique Android)

The app and the keyboard follow a dark, light or automatic theme, and the interface language can be French, English or the system's.

- **ID:** `appearance`
- **Tier:** Gratuit
- **Statut Android:** présent — Spécifique Android (no equivalent in the iOS map)
- **Screens:** `app.settings`, `app.settings.picker` — see [screens.md](screens.md)

## Sub-features

- `appearance.theme` *(Spécifique Android)*: « Thème »: Sombre (default), Clair, Automatique; applies to the app and the keyboard. The status bar icons follow it, dark on Clair, light on Sombre, at once and without a relaunch (#526).
- `appearance.ui-language` *(Spécifique Android)*: « Langue de l'interface »: Automatique, Français, English (per-app locale).
- `appearance.large-screen` *(Spécifique Android)*: on a tablet or an open foldable (smallest width 600 dp or more, `LargeScreen` in `core`), every app screen, onboarding included, and its bottom sheets (`boundedSheetMaxWidth`) are at most 600 dp wide and centred, the sides in the theme's background (#365). No tablet layout. A phone keeps the whole width in both orientations. Dialogs are Material's, already narrower. iOS has no equivalent: its app is iPhone-only and iPadOS shows it in an iPhone-sized window.

## How to get to it (user POV)

1. Dictus → Réglages → Apparence (between Clavier and À propos; no iOS equivalent).
2. « Thème » or « Langue de l'interface », pick a value in the menu anchored to the row.

## Driving it with Argent

Preconditions: Launch and Doctor OK. Note the current values.

- **Open a picker.** Tap `Thème`. → a menu `Sombre` / `Clair` / `Automatique`, the current value with ✓ (`evidence.sh theme-picker`); system back.
- **System bars.** Pick `Clair`. → the clock and battery turn dark on the light background, the app's PID unchanged (`adb shell pidof dev.pivisolutions.dictus`); `dumpsys window windows` shows `apr=LIGHT_STATUS_BARS LIGHT_NAVIGATION_BARS` on `MainActivity`, nothing on `Sombre`. On Android 15+ no grey band behind the 3 buttons.
- **Proof.** The menu in the tree; values unchanged at the end.
- **Large screen (emulator only).** On a tablet or open foldable AVD (`docs/device-profiles.md`: `tab8`, `tab11`, `fold-ouvert`), Accueil, Réglages and the onboarding are a 600 dp column in the middle, in portrait and landscape; on `dictus_api35` the screens are pixel for pixel develop's.

## Gotchas

- Changing the interface language recreates the activity and changes every label this map relies on: do not, or put it back at once.
- The 3-button bar on the Android 15 emulator is drawn by the launcher, which colours the buttons from Android's day / night mode, not from the app: dark buttons on Sombre in day mode, light ones on Clair in night mode. YouTube Music does the same; it is not a Dictus defect (#526).
