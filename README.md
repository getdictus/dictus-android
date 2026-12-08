# Preuves de #499 (issue #498) : clavier clair aux couleurs d'iOS

## Version actuelle : head `eb7ee87e` (2026-12-08), libellés, appui, ombre et verrouillage comme iOS

Interrupteur allumé, thème clair : libellés et glyphes des touches en `#000000` ; toute touche appuyée en `#E7E8EC`, libellé noir gardé ; pas d'ombre ; verrouillage des majuscules dessiné comme Maj active, sans trait. L'APK vient du commit exact `eb7ee87e` (l'app affiche `1.5.0-292-geb7ee87e`, sans `-dirty`).

Fichiers :

- `planche-ios-identique-portrait.png` : capture d'Iris (iPhone 17, iOS 27.2, dictus-ios `f2716582`) ; Android avec Maj active ; Android avec verrouillage. Champ multiligne « Que s'est-il passé ? » du formulaire « Envoyer un retour » de Dictus, sans action.
- `planche-ios-identique-paysage.png` : Maj active, verrouillage, puis appui sur X, en paysage.
- `capture-action-recherche-v2.png` : champ de recherche des Réglages (action SEARCH), au repos puis pendant l'appui sur Retour.
- `capture-appui-portrait.png` : pendant l'appui sur X, puis sur Supprimer.
- Captures brutes : `v4-*.png`.

Verrouillage vérifié : le journal de l'IME affiche `Shift toggled: true, CapsLock: true` après le double appui. Une lettre tapée ensuite sort en majuscule (« X »), et la flèche reste pleine.

Mesures au pixel :

| Capture | Fond | Touche | Libellé ou glyphe |
|---|---|---|---|
| iOS, portrait | `#E2E3E8` | A, Maj, Retour `#FFFFFF`, 1,28:1 | A, Maj, ↵ `#000000`, 21:1 |
| Android, portrait, Maj active | `#E2E3E8` | A, Maj, Retour, Supprimer, 123 `#FFFFFF`, 1,28:1 | tous `#000000`, 21:1 |
| Android, portrait et paysage, verrouillage | `#E2E3E8` | Maj `#FFFFFF`, 1,28:1 | flèche `#000000`, 21:1 ; sous la flèche `#FFFFFF`, aucun trait |
| Android, appui sur X ou Supprimer (portrait et paysage) | `#E2E3E8` | `#E7E8EC`, 1,05:1 | `#000000`, 17,2:1 |
| Android, recherche, au repos | `#E2E3E8` | Retour `#007AFF`, 3,13:1 | loupe `#FFFFFF`, 4,0:1 |
| Android, recherche, Retour appuyé | `#E2E3E8` | `#E7E8EC`, 1,05:1 | loupe `#FFFFFF`, 1,2:1 (comme iOS : seul le fond change) |

Ombre : sous une touche, on passe directement du blanc `#FFFFFF` au fond `#E2E3E8`, sans pixel intermédiaire.

TalkBack : la touche Maj ne donne que son libellé (`⇧`), quel que soit l'état. Le trait du verrouillage n'était qu'un dessin (`drawBehind`), sans sémantique, et l'enlever ne retire rien à ce qu'annonce TalkBack.

## Version `70a3ae93` : Maj active et Retour comme iOS (libellés, appui, ombre et verrouillage remplacés par `eb7ee87e`)

Pierre veut que le clavier copie iOS à l'identique. Avec l'interrupteur allumé, en thème clair :

- **Maj active et verrouillage des majuscules** : touche blanche `#FFFFFF` et flèche pleine noire `#000000`, comme iOS (`shift.fill` teinté `shiftTint` sur `shiftActive`).
- **Retour** : bleu `#007AFF` avec glyphe blanc seulement pour un champ qui agit (SEND, GO, SEARCH, DONE). Sinon, touche blanche et glyphe sombre : pas d'action, NONE, UNSPECIFIED, NEXT, PREVIOUS, champ multiligne.

Fichiers :

- `planche-shift-retour-portrait.png` : à gauche la capture d'Iris (iPhone 17, iOS 27.2, dictus-ios `f2716582`), à droite l'émulateur `dictus_api35` en portrait, dans le champ multiligne « Que s'est-il passé ? » du formulaire « Envoyer un retour » de Dictus. Ce champ n'a pas d'action et la Maj y est active (majuscule automatique).
- `planche-shift-retour-paysage.png` : le même champ en paysage, Maj active puis verrouillage des majuscules.
- `capture-action-recherche.png` : le champ de recherche des Réglages Android (action SEARCH), Retour bleu.
- Captures brutes : `shift-retour-normal-portrait.png`, `shift-retour-normal-paysage.png`, `shift-retour-verrouillage-paysage.png`, `action-recherche-portrait.png`.

Mesures au pixel :

| Capture | Fond | Touches (A, Maj, Retour, Supprimer, 123) | Flèche de Maj | Glyphe de Retour |
|---|---|---|---|---|
| iOS, portrait | `#E2E3E8` | `#FFFFFF`, 1,28:1 | `#000000` sur blanc, 21:1 | `#000000` sur blanc, 21:1 |
| Android, portrait, champ sans action | `#E2E3E8` | `#FFFFFF`, 1,28:1 | `#000000` sur blanc, 21:1 | `#1C1C1E` sur blanc, 17:1 |
| Android, paysage, champ sans action | `#E2E3E8` | `#FFFFFF`, 1,28:1 | `#000000` sur blanc, 21:1 | `#1C1C1E` sur blanc, 17:1 |
| Android, paysage, verrouillage | `#E2E3E8` | Maj `#FFFFFF`, 1,28:1 | `#000000`, trait `#1C1C1E` dessous | |
| Android, portrait, recherche | `#E2E3E8` | A et Maj au repos `#FFFFFF`, 1,28:1 ; Retour `#007AFF`, 3,13:1 | contour, Maj au repos | loupe `#FFFFFF` sur bleu, 4,0:1 |

Sur Android, le verrouillage des majuscules garde le trait déjà présent sous la flèche. iOS sur iPhone dessine la même touche pour Maj et pour le verrouillage.

L'APK a été construit sur l'arbre de travail juste avant le commit `70a3ae93`, et le commit n'a rien changé ensuite : l'app affiche donc `1.5.0-290-g11656957-dirty`.

## Version `11656957` : fond et touches d'iOS 26 et plus (Maj et Retour remplacés par `70a3ae93`)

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
