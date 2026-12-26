# Dictus Pro: purchase, hub and trial

The user buys Dictus Pro, a subscription or a one-time purchase, and restores it on another install. Same ID as iOS (`pro.subscription`).

- **ID:** `pro.subscription`
- **Tier:** Pro
- **Android status:** partial — entitlement and hub (#3, #207); Google Play Billing and the paywall in the `playstore` flavor (#5), behind the debug switch `debug_play_billing_enabled`, off by default and in every release build. No product exists in the Play Console yet, so the paywall shows « Les formules ne sont pas disponibles pour le moment » and nothing can be bought. `libre` sells nothing (a redeemed code is #214). No trial, no Home sales card, no locked history hint, no keyboard pill.
- **Screens:** `app.pro.hub`, `app.paywall` — see [screens.md](screens.md)

## Sub-features

- `pro.hub`: the Dictus Pro hub for a Pro user (#207). — partial, see [screens.md](screens.md)
- `pro.paywall`: the paywall (#5), iOS `PaywallView`'s sales layout (#913): the cross floating top left (`paywall_close`), the hero without its tagline, « Toute la puissance de votre voix », three checkmark lines (« Recherche dans l’historique », « Vocabulaire personnalisé », « Messages vocaux transcrits »; no Smart Modes line, #205), « Annuel » (price/an, per-month equivalent, « -N % » badge) and « À vie » (« paiement unique », scope line with ⓘ while selected) as radio rows, « Mensuel » behind « Voir toutes les formules », then the pinned footer: « Continuer avec Dictus Pro » (`paywall_cta`), the billed price line, « Restaurer les achats · Saisir un code », « Conditions d’utilisation · Confidentialité ». Every price is Play's. — partial (playstore, debug switch)
- `pro.restore`: « Restaurer les achats » (`paywall_restore`) re-reads Play's purchases; the same read runs at every launch. — partial (playstore, debug switch)
- `pro.redeem-code`: « Saisir un code » (`paywall_redeem`) opens the Play Store's redeem page; back in Dictus, the purchases are read again. — partial (playstore, debug switch)
- `pro.trial`, `pro.trial-end`, `pro.demo`: — absent (no trial on Android)

Product identifiers are iOS's (`ProProductId`): `solutions.pivi.dictus.pro.monthly` and `.yearly` (subscriptions, base plans `P1M` and `P1Y`), `solutions.pivi.dictus.pro.lifetime2` (one-time product). They are to be created in the Play Console.

## How to get to it (user POV)

1. Dictus → Réglages → « Dictus Pro » (the top row): the paywall for a user without Pro, the hub for Pro.
2. Choose a plan, « Continuer avec Dictus Pro », pay in Google Play's sheet.

## Driving it with Argent

Preconditions: Launch with the Play build, `DICTUS_FLAVOR=playstore $H/launch.sh` (it builds `assemblePlaystoreDebug`, installs it with `-r` and records its APK, so Doctor's identity check holds; a plain `launch.sh` installs libre over it and the paywall is gone), then Doctor OK.

```bash
# The switch is read once per process: set it with the app stopped (the script stops it).
python3 -I tools/keyboard-bench/dictus_prefs.py --serial <serial> set --bool debug_play_billing_enabled true
adb -s <serial> shell am start -n dev.pivisolutions.dictus/.MainActivity
# Réglages → « Dictus Pro » (top row) → the paywall
```

Put it back off at the end (`set --bool debug_play_billing_enabled false`): off, the « Dictus Pro » row is gone again (unless « Forcer Dictus Pro » is on, which opens the hub).

## Gotchas

- **No product in the Console yet (2026-12-08):** the paywall shows its « produits indisponibles » state, the CTA disabled on « … ». That is expected until Pierre creates the three products.
- **An emulator image without the Play Store** (`google_apis`, as `dictus_api35`) cannot reach Billing at all: same « indisponibles » state, log `playBilling action=offers found=`.
- **A purchase needs** the app uploaded to a Play track, a license tester account signed in to the Play Store, and the products active. Not driven by an agent: Pierre, on the Pixel.
- Logs: `playBilling action=…` (offers, restore, purchasesUpdated, acknowledge, unfetched product).
- Do not set `pro_paid` by hand with the switch on: the launch read rewrites it from Play.
