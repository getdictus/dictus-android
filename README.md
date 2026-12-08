# Preuves de #499 (issue #498) : clavier clair aux couleurs d'iOS

## Version actuelle : head `11656957` (2026-12-08), copie d'iOS 26 et plus

Pierre a décidé de copier iOS à l'identique. Avec l'interrupteur allumé, en thème clair, toutes les touches sont blanches `#FFFFFF`, y compris les spéciales (Maj, Supprimer, 123, Retour, emoji, apostrophe), sur le fond système mesuré sur la capture d'Iris, `#E2E3E8`. C'est la palette `.light` de `Theme.swift`.

- `planche-ios26-portrait.png` : à gauche, la capture d'Iris (iPhone 17, iOS 27.2, AZERTY, page lettres, dictus-ios develop `f2716582`) ; à droite, l'émulateur `dictus_api35` en portrait (1080x2280), thème clair, interrupteur allumé.
- `android-ios26-paysage.png` : l'émulateur en paysage (2280x1080), même réglage.
- Captures brutes : `ios26-on-light-portrait.png`, `ios26-on-light-landscape.png`.

Mesures au pixel, sur les deux captures Android comme sur la capture iOS : fond `#E2E3E8` ; touche A, apostrophe, Supprimer, 123, emoji (Android) et espace `#FFFFFF`. Le contraste touche/fond vaut 1,28:1 pour chacune, identique sur iOS et sur Android.

Ce commit ne change que les valeurs de l'interrupteur allumé. Le banc et les captures « interrupteur éteint » plus bas restent valables : le chemin éteint et le thème sombre n'ont pas changé depuis `c20c5609`, et les tests unitaires de l'interrupteur éteint sont inchangés.

## Version précédente : head `c20c5609`, palette d'avant iOS 26 (remplacée)

Fond `#D1D4D9`, touches spéciales `#ABB1BA`. Cette planche (`planche-ios-vs-android-allume.png`) et les captures `branch-on-light*.png` ne reflètent plus la PR.

Branche `feat/498-light-keyboard-contrast`, head `c20c5609`. Émulateur `dictus_api35` (x86_64, 1080x2280), APK `assembleLibreDebug -Pdictus.emulatorAbi=true`. Develop : `194c929`, même variante.

### Planches de c20c5609

- `planche-ios-vs-android-allume.png` : à gauche, le clavier AZERTY clair d'iOS (capture d'Iris, iPhone 17, iOS 27.2, dictus-ios develop `f2716582`) ; à droite, Android en thème clair avec `debug_light_keyboard_ios_colors` allumé. Couleurs relevées au pixel sur la capture Android : fond `#D1D4D9`, lettre `#FFFFFF`, apostrophe, Supprimer et 123 `#ABB1BA`.
- `planche-eteint-vs-develop.png` : develop et la branche avec l'interrupteur éteint, en thème clair. La zone du clavier (y ≥ 1400) est identique au pixel près. Le PNG entier diffère seulement dans le rectangle (11, 18)–(962, 518) : l'heure de la barre d'état et le curseur du champ.
- `planche-sombre.png` : thème sombre, interrupteur éteint et allumé. Les deux PNG sont identiques octet pour octet.

### Banc de frappe, interrupteur éteint, comparé à develop

`tools/keyboard-bench/run.sh --keyboard dictus --langs fr`, puis `en`, avec le même harnais, sur develop puis sur la branche (`debug_light_keyboard_ios_colors` = false, thème clair). Le résultat est dans `cmp.txt` : `commits.tsv`, `texts.tsv` et `keys.tsv` sont identiques, ainsi que `taps.tsv` hors des colonnes de temps mesurées à chaque passage (`down_us`, `up_us`, `late`), en fr (821 appuis) comme en en (786).

Les rapports `bench-*.md` portent tous la ligne `commit: c20c5609`, parce que `run.sh` lit le commit du dépôt d'où il est lancé et non celui de l'APK. Les rapports `bench-develop-*` ont bien été produits avec l'APK de develop `194c929`.

### Captures brutes

`develop-light.png`, `branch-off-light.png`, `branch-on-light.png` (QWERTY, après le banc en), `branch-on-light-fr.png`, `branch-off-light-fr.png` (AZERTY), `branch-on-dark.png`, `branch-off-dark.png`, et `ios-keyboard-azerty-light.png` (la capture d'Iris, branche `proofs/andy-498-light-keyboard` de dictus-ios).
