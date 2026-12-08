# #339 v2 — Audit multi-appareils, thème clair et sombre

Build : `develop` à `194c929` (#493), `./gradlew :app:assembleLibreDebug -Pdictus.emulatorAbi=true`, versionName `1.5.0-288-g194c9290`, interface en français. Fait le 08/12/2026 entre 11:33 et 12:40, un émulateur à la fois (AVD de 2 Go), démarré seulement avec 4 Go de RAM disponibles et aucun autre émulateur en marche.

Base de comparaison : l'audit #339 du 12/11 sur `ebf5300` (`proofs/339/report.md`). Ses suites #343, #344, #355 et #127 sont fermées ; #365 (tablette) et #370 (ergonomie) sont ouvertes. Ce rapport ne reprend pas leurs constats, sauf pour dire ce qui a changé.

Même méthode qu'en #339 : composeur de Google Messages avec 5554, « Bonj » tapé sur les touches de Dictus (glissement de 60 ms au centre de chaque touche), mesures en dp sur les captures et la fenêtre IME (`dumpsys window`), une planche par profil. Nouveau : chaque profil est passé deux fois, d'abord en thème clair (`theme = light`, Android en mode jour), puis en sombre (`theme = dark`, Android en mode nuit). Le thème par défaut de Dictus est le sombre, celui du #339. Le clair n'avait jamais été audité. Les deux interrupteurs debug `debug_swipe_setting_visible` et `debug_bilingual_setting_visible` étaient allumés pour voir les écrans ajoutés depuis le 12/11.

Aucun contenu de dictée : aucune dictée n'a été faite, aucun modèle téléchargé.

## Profils

| Profil (dossier) | AVD | Écran (px) | Densité | Taille dp | Android | Navigation | Planches |
|---|---|---|---|---|---|---|---|
| `petit` | `audit339v2_petit` (Nexus 5) | 540×960 | 240 | 360×640 | 10 (API 29) | 3 boutons | `petit/planche-clair.png`, `petit/planche-sombre.png` |
| `std` | `audit339v2_std` (medium_phone) | 1080×2400 | 420 | 411×914 | 14 (API 34) | gestes | `std/planche-clair.png`, `std/planche-sombre.png` |
| `tab8` | `audit339v2_tab8` (10.1in WXGA) | 800×1280 | 160 | 800×1280 | 13 (API 33) | 3 boutons | `tab8/planche-clair.png`, `tab8/planche-sombre.png` |
| `tab11` | `audit339v2_tab11` (pixel_tablet) | 2560×1600 | 320 | 1280×800 (paysage natif) | 14 (API 34) | gestes, barre des tâches | `tab11/planche-clair.png`, `tab11/planche-sombre.png` |
| `police` | `audit339v2_police` (pixel_4) | 1080×2340 | 440 → 506 (affichage agrandi) | 342×740 | 11 (API 30) | gestes | `police/planche-clair.png`, `police/planche-sombre.png` |

Chaque dossier contient les captures `<thème>-kbd-<orientation>-<n>-….png` (lettres, « Bonj » et barre de suggestions, popup d'accents sur `e`, page `123`, retour aux lettres, emoji) et `<thème>-app-<n>-….png` (onboarding, Accueil, Modèles, Réglages en 7 écrans de défilement, plus le paysage), ainsi que `metrics.txt` (cadre de la fenêtre IME, densité et rotation de chaque capture).

## Clavier : mesures

Mesuré sur `*-kbd-*-1-lettres.png` : hauteur de la fenêtre IME (barre de navigation comprise jusqu'à Android 14), pas vertical entre deux rangées de touches (la zone de toucher en hauteur), largeur d'une colonne de lettres (la zone de toucher en largeur). Les valeurs sont identiques en clair et en sombre (à 1 dp près, l'ombre des touches).

| Profil | Orientation | Écran (dp) | Fenêtre IME | Pas des rangées | Colonne de lettre | Champ visible au-dessus |
|---|---|---|---|---|---|---|
| `petit` | portrait | 360×640 | 275 dp (43 %) | 42,7 dp | 36,0 dp | oui |
| `petit` | paysage | 640×360 | 216 dp (60 %) | 40,0 dp | 59,2 dp | oui |
| `std` | portrait | 411×914 | 326 dp (36 %) | 55,6 dp | 41,1 dp | oui |
| `std` | paysage | 914×411 | 264 dp (64 %) | 40,0 dp | 91,4 dp | oui |
| `police` | portrait | 342×740 | 288 dp (39 %) | 46,2 dp | 34,2 dp | oui |
| `police` | paysage | 740×342 | touches et barre 197 dp | 40,2 dp | 74,0 dp | oui (composeur juste sous la barre d'état) |
| `tab8` | portrait | 800×1280 | 360 dp (28 %) | 64,0 dp | 80,0 dp | oui |
| `tab8` | paysage | 1280×800 | 360 dp (45 %) | 64,0 dp | 128,0 dp | oui |
| `tab11` | portrait | 800×1280 | 360 dp (28 %) | 64,0 dp | 80,0 dp | oui |
| `tab11` | paysage | 1280×800 | 360 dp (45 %) | 64,0 dp | 128,0 dp | oui |

Sur `police` en paysage, la fenêtre IME couvre presque tout l'écran (311 dp sur 342) mais elle est transparente au-dessus de la barre : le composeur reste visible (`police/clair-kbd-paysage-2-bonj.png`).

Touches de moins de 40 dp : le pas vertical ne descend jamais sous 40 dp (le plancher de #127). En portrait sur téléphone, la colonne d'une lettre fait 34,2 dp (`police`) et 36,0 dp (`petit`), parce que les 10 lettres d'une rangée AZERTY se partagent 342 ou 360 dp. C'est la largeur de toucher déjà traitée dans #370 (ergonomie), pas un défaut nouveau.

## Constats par profil

### `petit` (360×640 dp, Android 10)

- Clavier : lettres, `123`, emoji et barre de suggestions corrects dans les deux thèmes (`petit/clair-kbd-portrait-2-bonj.png`, `petit/sombre-kbd-portrait-2-bonj.png`). Le popup d'accents du `e` (é è ê ë ę ė ē) tient dans la largeur et recouvre la barre, pas les touches (`petit/clair-kbd-portrait-3-accents-e.png`).
- Paysage : le composeur et « Bonj » restent visibles au-dessus d'un clavier de 216 dp (`petit/clair-kbd-paysage-2-bonj.png`). Le #339 le voyait caché (B3), la revérification du 12/11 le voyait réglé : c'est toujours le cas.
- Suggestions après une rotation : « Bonj / Bonjour / Bonjours » reste affiché après le passage en paysage (`petit/sombre-kbd-paysage-2-bonj.png`). V2 du #339 est réglé (PR #354).
- Onboarding : « Essayez maintenant » garde son champ, sa bannière et « Passer » clavier ouvert, en portrait (`petit/clair-app-04-firstDictation.png`) comme en paysage (`petit/clair-app-04b-firstDictation-paysage.png`) : #344 et #355 tiennent. Clavier ouvert en portrait, la page défile vers le champ et le titre ne montre que « maintenant » ; un glissement vers le bas ramène « Essayez maintenant » en entier (`petit/sombre-app-04c-firstDictation-glisse-bas.png`).
- Étape langue : le texte du modèle s'arrête sous « Continuer » et l'aperçu du clavier n'apparaît qu'en faisant défiler (`petit/clair-app-02-language.png`, `petit/sombre-app-02c-language-defile.png`) ; en paysage aussi (`petit/sombre-app-02d-language-paysage-defile.png`). C'est le comportement voulu par la PR #362 (#358), pas un défaut.
- Accueil en paysage : la page défile et montre la carte en entier (`petit/clair-app-08d-accueil-paysage-glisse-milieu.png`). V1 du #339 est réglé (PR #353).
- Réglages : carte « Saisie par glissement » et « Afficher la trace », section « Corrections » avec « Correction bilingue » lisibles dans les deux thèmes (`petit/clair-app-10c-reglages-defile2.png`, `petit/sombre-app-10c-reglages-defile2.png`).
- Thème clair : les touches (`#E8E8ED`) se détachent à peine du fond du clavier (`#F2F2F7`), contraste 1,09:1 (**N2**, `petit/clair-kbd-portrait-1-lettres.png`).

### `std` (411×914 dp, Android 14)

- Clavier : correct dans les deux thèmes, en portrait et en paysage (`std/clair-kbd-portrait-2-bonj.png`, `std/sombre-kbd-paysage-3-accents-e.png`). En paysage le composeur reste visible (B3 du #339 réglé, comme le 12/11).
- Le halo du micro ne touche plus le bord droit en paysage (`std/clair-kbd-paysage-2-bonj.png`) : C1 du #339 est réglé (PR #362, halo à 8 dp du bord).
- App : onboarding, Accueil, Modèles et Réglages corrects dans les deux thèmes ; accueil de l'onboarding en paysage correct, illustration réduite (`std/clair-app-01b-welcome-paysage.png`).
- Thème clair : même contraste faible des touches (**N2**, `std/clair-kbd-portrait-1-lettres.png`).

### `police` (342×740 dp, Android 11, police 1,3× et affichage agrandi)

- Clavier : les suggestions tiennent sans « … » (« Bonj / Bonjour / Bonjours », `police/clair-kbd-portrait-2-bonj.png`) : C2 du #339 est réglé (PR #356). Popup d'accents entier, halo du micro dans l'écran (`police/clair-kbd-portrait-3-accents-e.png`).
- Paysage : composeur visible, juste sous la barre d'état (`police/clair-kbd-paysage-2-bonj.png`).
- Réglages : les libellés passent à la ligne sur des mots entiers, « Version » et sa valeur sont lisibles (`police/clair-app-10-reglages.png`, `police/sombre-app-10d-reglages-defile3.png`) : V3 du #339 est réglé (PR #356 et #361). Carte swipe et « Correction bilingue » lisibles (`police/sombre-app-10c-reglages-defile2.png`).
- Onboarding : en paysage, l'accueil (« Parlez. Dictus écrit. ») dessine la vidéo par-dessus le titre ; le sous-titre est coupé à mi-hauteur et la page ne défile pas, dans les deux thèmes, même 8 s après l'ouverture et après un glissement (**N1**, `police/clair-app-01b-welcome-paysage.png`, `police/clair-app-01c-welcome-paysage-8s.png`, `police/clair-app-01d-welcome-paysage-glisse.png`, `police/sombre-app-01b-welcome-paysage.png`). En portrait l'écran est correct (`police/sombre-app-01-welcome.png`).
- « Essayez maintenant » : champ, bannière et « Passer » visibles clavier ouvert (`police/clair-app-04-firstDictation.png`) : #344 tient avec la police agrandie.
- Thème clair : **N2** (`police/clair-kbd-portrait-1-lettres.png`).

### `tab8` (800×1280 dp, Android 13)

- Clavier et app étirés sur toute la largeur, comme au #339 : rien de changé pour #365 (`tab8/clair-kbd-portrait-2-bonj.png`, `tab8/sombre-app-08b-accueil-paysage.png`).
- Le popup d'accents s'ouvre au-dessus de la barre de suggestions, les touches étant hautes (64 dp de pas) ; fond visible dans les deux thèmes (`tab8/sombre-kbd-portrait-3-accents-e.png`).
- Sur cette image, Google Messages ouvre sa recherche (en haut de l'écran) au lieu du composeur : le clavier a été vérifié dans ce champ. La touche Entrée prend la forme « rechercher » en bleu, comme le veut #394 (PR #395).
- Thème clair : **N2** (`tab8/clair-kbd-portrait-1-lettres.png`).

### `tab11` (1280×800 dp, Android 14)

- Même constat que `tab8` : étirement inchangé (#365). Clavier, popup, `123`, emoji et app corrects dans les deux thèmes et les deux orientations (`tab11/sombre-kbd-paysage-2-bonj.png`, `tab11/clair-kbd-portrait-2-bonj.png`, `tab11/sombre-app-04-firstDictation.png`).
- Orientation : la rotation 0 de cette tablette est le paysage. Dans ce dossier, les captures app sans suffixe sont en paysage, celles en `-portrait` en portrait.
- Thème clair : **N2** (`tab11/clair-kbd-paysage-1-lettres.png`).

## Ce qui a changé depuis le #339

| Constat du #339 | État au 08/12 | Capture |
|---|---|---|
| B2 « Essayez maintenant » sans champ (#344) | réglé, portrait et paysage | `petit/clair-app-04-firstDictation.png`, `police/clair-app-04-firstDictation.png` |
| B3 champ caché en paysage (#127, #355) | réglé dans Messages et l'onboarding (PR #341, #357) | `petit/clair-kbd-paysage-2-bonj.png`, `petit/clair-app-04b-firstDictation-paysage.png` |
| V1 Accueil en paysage non défilable | réglé (PR #353) | `petit/clair-app-08d-accueil-paysage-glisse-milieu.png` |
| V2 suggestions vides après rotation | réglé (PR #354) | `petit/sombre-kbd-paysage-2-bonj.png` |
| V3 Réglages écrasés en police agrandie | réglé (PR #356, #361) | `police/clair-app-10-reglages.png` |
| V4 tablettes étirées (#365) | inchangé | `tab11/clair-app-08-accueil.png` |
| C1 halo du micro coupé | réglé (PR #362) | `std/clair-kbd-paysage-2-bonj.png`, `police/clair-kbd-portrait-2-bonj.png` |
| C2 suggestions tronquées en police agrandie | réglé (PR #356) | `police/clair-kbd-portrait-2-bonj.png` |
| C3 aperçu de l'étape langue coupé | défile, voulu par la PR #362 | `petit/sombre-app-02c-language-defile.png` |

Non revus ici : B1 (barre d'onglets sous la navigation 3 boutons d'Android 15+), car aucun profil de cette passe n'est en Android 15 ou 16 avec 3 boutons ; C4 et le pliable, hors des cinq profils demandés.

## Défauts nouveaux (2)

| # | Défaut | Profils | Écran | Capture | Correctif sans risque ? |
|---|---|---|---|---|---|
| N1 | Accueil de l'onboarding en paysage avec police agrandie : la vidéo est dessinée sur le titre, le sous-titre est coupé, la page ne défile pas | `police` (clair et sombre) | Onboarding, étape 1 | `police/clair-app-01c-welcome-paysage-8s.png` | non : choix de mise en page (masquer l'illustration en paysage, ou faire défiler) |
| N2 | Thème clair : touches du clavier presque invisibles sur leur fond (`#E8E8ED` sur `#F2F2F7`, 1,09:1 ; 1,19:1 en sombre, 1,50:1 sur iOS clair) | tous | Clavier | `std/clair-kbd-portrait-1-lettres.png` | non : couleur du clavier, choix de design |

Brouillons d'issues (anglais) : `/home/pierre/OpenBot/Shared/pilotage/dictus-android/audit/2026-12-08-issues-draft.md`.

Aucun texte coupé ni illisible en sombre, aucune couleur codée en dur visible (tous les écrans suivent le thème choisi dans les deux sens), aucun élément hors écran en dehors de N1, aucun champ caché en paysage.

Correctifs : aucun. Les deux défauts demandent un choix (mise en page de l'accueil, couleur des touches) et N2 touche l'aspect du clavier : pas de PR, brouillons seulement.

## Limites

- Émulateur, pas d'appareil réel ; images `google_apis` sans surcouche constructeur.
- L'étape « Microphone » de l'onboarding n'a pas été capturée : reprendre l'onboarding sur cette étape renvoie à « Ajouter le clavier » (`OnboardingStep.resumed`), et l'atteindre par le flux demande de télécharger le modèle. Les étapes ont été ouvertes en écrivant `onboarding_step` dans le DataStore, pas en parcourant le flux.
- Pas de modèle installé : l'Accueil montre l'état « Télécharger un modèle pour commencer ».
- Google Messages : sur Android 10, il ne suit pas le mode nuit (composeur clair sous le clavier sombre) ; sur les tablettes, il ouvre sa recherche au lieu du composeur.
- `tab11` : les captures clavier en paysage ont été refaites dans une seconde session courte (12:38-12:40), après une erreur de renommage de ma part qui avait écrasé celles de la première.

## Méthode

- Build sous `flock /tmp/dictus-gradle.lock`, au premier plan, code de sortie 0 ; APK copié dans `_work/app-libre-debug-194c929.apk` (non versionné sur la branche).
- `_work/bin/boot.sh` attend hors de tout verrou que `free -m` donne au moins 4096 Mo disponibles et qu'aucun `qemu-system` ne tourne, prend le verrou émulateur (`DICTUS_LOCK_NAME=emulator lock.sh`), démarre l'AVD avec 2 Go. `stop.sh` arrête l'émulateur et rend le verrou dès les captures du profil prises ; 2 minutes de pause avant le profil suivant.
- `_work/bin/pass.py <profil> <clair|sombre> <app|kbd|all>` fait une passe ; `keys.py` trouve les rangées de touches sur la capture (uiautomator ne voit pas l'IME), les centres viennent des largeurs de la disposition (`KeyboardLayouts.azertyLetters`) ; `measure.py` sort le tableau de mesures ; `sheet.py` fait les planches.
- `dictus_prefs.py` (outil du banc clavier) réécrit tout le fichier de préférences à partir de ce qu'il vient de lire ; une lecture vide sous charge a effacé les autres clés une fois. `drive.py` relit donc toutes les clés écrites après chaque écriture et réécrit celles qui manquent ; la passe concernée a été refaite.
- AVD `audit339v2_*` créés pour l'audit (`_work/bin/mkavd.sh`) et supprimés à la fin ; `dictus_api35` non touché.
