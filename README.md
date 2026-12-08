# Proofs for PR #496 (refs #5): Google Play Billing and the Dictus Pro paywall

Emulator `dictus_api35` (Android 15, `google_apis` x86_64, **no Play Store**), 2026-12-08, `playstoreDebug` built with `-Pdictus.emulatorAbi=true`.
Branch APK at `d328a8c1`; reference APK from `develop` at `6b4a9a5d`, same flavor and options.

## Switch on (`debug_play_billing_enabled = true`, « Forcer Dictus Pro » off)

No Play Store on the image, and no product in the Play Console: the « produits indisponibles » state is the expected one.

| File | What |
| --- | --- |
| `on-settings-access-row-fr.png`, `-en.png` | Réglages: the « Dictus Pro » row appears (no Pro, so no check mark) and opens the paywall |
| `on-paywall-fr.png`, `on-paywall-en.png` | the paywall: hero, headline, three feature lines, « Les formules ne sont pas disponibles… », CTA disabled, « … », Restore · Redeem, Terms · Privacy |
| `on-paywall-restore-unreachable-en.png` | « Restore purchases » with Play unreachable: « Purchase Error » alert, nothing written (`pro_paid` stayed unset; log `playBilling action=restore result=unreachable`) |
| `side-by-side-ios-android-fr.png`, `-en.png` | iOS develop (`docs/agents/evidence/913/after-free-light-iphone17-{fr,en}.png`, plans loaded) next to Android (no plans) |
| `ios-paywall-fr.png`, `ios-paywall-en.png` | the iOS references alone |

## Switch off: identical to develop

Each pair compared pixel by pixel below the status bar (the clock differs): **identical** for all five.

| develop | branch | State |
| --- | --- | --- |
| `develop-off-home-fr.png` | `branch-off-home-fr.png` | Home, « Forcer Dictus Pro » on |
| `develop-off-settings-fr.png` | `branch-off-settings-fr.png` | Réglages, forced on: the row with its check |
| `develop-off-row-opens-hub-fr.png` | `branch-off-row-opens-hub-fr.png` | the row opens the hub |
| `develop-off-home-free-fr.png` | `branch-off-home-free-fr.png` | Home, forced off |
| `develop-off-settings-free-fr.png` | `branch-off-settings-free-fr.png` | Réglages, forced off: no row |

Montages: `off-develop-vs-branch-settings.png`, `off-develop-vs-branch-home-hub.png`. With the switch off, `pro_paid` stayed unset and logcat had no `playBilling` line.

The AVD was put back as found: « Forcer Dictus Pro » on, app locale `fr`, switch off; the emulator ran with `-no-snapshot-save`.
