# Proofs for PR #530 (#526): system bars follow the Dictus theme

Before = `develop` 7712afae, after = PR branch (code of 8245f067; the APK reads `…-g1ce33832-dirty` because it was built before that commit). Debug libre build, `-Pdictus.emulatorAbi=true`, French locale, onboarding marked as done, no model.

| Folder | Device | Navigation |
|---|---|---|
| `b1/` | AVD `medium_phone` 1080×2400 @420, **API 35**, created with `mkavd.sh` from `proofs/339-v3` and deleted afterwards | 3 buttons |
| `a14/` | AVD `medium_phone` 1080×2400 @420, **API 34**, created and deleted the same way | 3 buttons |
| `p4/` | shared AVD `dictus_api35` (Pixel 4, API 35), light theme only, `theme` pref put back to `dark` afterwards | gestures |

## Boards

- `b1/planche-avant.png` / `b1/planche-apres.png`: Accueil and Réglages, Clair and Sombre, portrait and landscape.
- `b1/planche-vivo.png`: theme changed in Réglages without a relaunch (same PID 3835): Sombre, Clair, Automatique (Android in day mode), Sombre, Automatique (Android in night mode).
- `a14/planche-avant.png` / `a14/planche-apres.png`: same grid on Android 14.
- `p4/planche-avant.png` / `p4/planche-apres.png`: Clair on `dictus_api35`.

## Measures (pixels of the portrait Accueil)

| | Status bar | Behind the 3 buttons | Buttons |
|---|---|---|---|
| API 35, Clair, before | `#F2F2F7`, **white** icons | **grey band `#565657`** | `#45464F` |
| API 35, Clair, after | `#F2F2F7`, icons `#616163` | `#F2F2F7` (app) | `#45464F` |
| API 35, Sombre, before | `#0A1628`, white icons | band `#282A2E` | `#45464F` |
| API 35, Sombre, after | `#0A1628`, white icons | `#0A1628` (app) | `#45464F` |
| API 35, Automatique, Android at night, after | `#0A1628`, white icons | `#0A1628` | `#C5C6D0` |
| API 34, Clair, before / after | black, white icons / `#F2F2F7`, icons `#616163` | black / `#F2F2F7` | white / `#666666` |
| API 34, Sombre, before / after | black / `#0A1628`, white icons | black / `#0A1628` | white / white |

On Android 14 the 3 buttons follow the app's appearance (SystemUI's navigation bar): readable in both themes.

`layout-diff.txt`: before vs after, outside the status bar and the navigation bar, 0 pixels changed (threshold 16) on all 20 pairs. Nothing in the layout moves, the tab bar stays above the buttons (#343).

## Where the dark buttons on the grey band came from

- The band is the scrim that Android 15 draws in the app's `DecorView` (`android:id/navigationBarBackground`) from the opaque navigation bar colour of `Theme.AppCompat.NoActionBar`. `isAppearanceLightNavigationBars` alone does not remove it: with that flag set (`apr=LIGHT_STATUS_BARS LIGHT_NAVIGATION_BARS`), the band stayed `#565657`. It goes away once the navigation bar is transparent and `isNavigationBarContrastEnforced = false`.
- The buttons are drawn by the launcher's taskbar (`dumpsys activity service com.google.android.apps.nexuslauncher`: `TaskbarNavButtonController`, `mOnTaskbarBackgroundNavButtonColorOverride=1.0`). Their colour follows Android's day / night mode: `#45464F` in day mode, `#C5C6D0` with `cmd uimode night yes`, whatever the app's appearance. YouTube Music, a dark app, has the same `#45464F` buttons on black. An app cannot change it.

`bin/cap.py` drives the captures (`drive.py` and `sheet.py` come from `proofs/339-v3/_work/bin/`), `bin/boot2.sh` is `boot.sh` adapted to boot `dictus_api35` without changing its navigation mode or its settings. `*/metrics.txt` lists the bar frames for each capture.
