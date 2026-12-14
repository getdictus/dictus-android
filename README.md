# #536 — largeur bornée de l'app (#365, 1/2) : avant / après

Avant : `develop` à `09f20427`. Après : tête de la PR, `d2b46f2a`. Les deux en `./gradlew :app:assembleLibreDebug -Pdictus.emulatorAbi=true` (x86_64), sous `flock /tmp/dictus-gradle.lock`, puis `./gradlew --stop`. Fait le 14/12/2026, un émulateur à la fois, sous le verrou émulateur du skill `verify-dictus-android`. Thème Sombre, interface en français, police 1,0, animations à 0 (la scène de l'accueil de l'onboarding montre son image fixe, pour une comparaison au pixel). Aucune dictée, aucun modèle.

Mêmes écrans dans chaque dossier `develop/` et `apres/` :

- `app-01-onboarding-*` : onboarding, étape 1 (`onboarding_step = welcome` écrit dans le DataStore) ;
- `app-02-accueil-*` : Accueil ;
- `app-03-reglages-*` : Réglages ;
- `app-04-dialogue-*` : Réglages → « Réinitialiser les mots appris », la confirmation (fermée par Retour, rien n'est effacé).

Chacun en portrait et en paysage. `planche.png` met develop à gauche et l'après à droite.

## Profils (ceux du #339 v3, `_work/bin/mkavd.sh`)

| Dossier | AVD | Écran | Taille dp | Plus petite largeur | Android | Navigation |
|---|---|---|---|---|---|---|
| `tab8` | `audit365_tab8` (`10.1in WXGA (Tablet)`, écran 800x1280 @160) | 800x1280 | 800x1280 | 800 | 13 (API 33) | 3 boutons |
| `tab11` | `audit365_tab11` (`pixel_tablet`) | 2560x1600 @320 | 1280x800 | 800 | 14 (API 34) | gestes, barre des tâches |
| `fold-ouvert` | `audit365_fold` (`7.6in Foldable`, ouvert) | 1768x2208 @420 | 673x841 | 673 | 15 (API 35) | gestes |
| `phone-api35` | `dictus_api35` (téléphone, inchangé) | 1080x2280 @440 | 393x829 | 393 | 15 (API 35) | gestes |

Les trois AVD `audit365_*` ont été supprimés à la fin ; `dictus_api35` a été remis comme trouvé (IME Gboard, mode jour, rotation auto, échelles d'animation, `avd-state.txt`).

## Tablettes et pliable ouvert

Sur `tab8`, `tab11` et `fold-ouvert`, dans les deux orientations, chaque écran est une colonne de 600 dp au milieu, les côtés dans le fond du thème : 100 dp de chaque côté sur `tab8` en portrait, 340 dp sur `tab11` en paysage, 36 dp sur le pliable en portrait. Barre d'onglets, cartes et lignes de réglages suivent la colonne. Le dialogue est celui de Material, déjà à moins de 560 dp : il ne change pas. Rien n'est coupé ni sous une barre système (`tab11/planche.png`, `fold-ouvert/planche.png`).

## Téléphone : rien ne bouge

`phone-api35/pixdiff.txt` compare chaque capture develop / après, pixel par pixel (`_work/bin/pixdiff.py`), la barre d'état exclue (24 dp, 66 px : l'heure est celle du système, le mode démo ne prend pas sur cette image API 35) :

- onboarding, Accueil, Réglages, portrait et paysage, dialogue en paysage : **identiques** ;
- dialogue en portrait : la carte du dialogue est **identique** ; l'écran derrière est défilé de quelques pixels de plus (le défilement jusqu'à « Réinitialiser les mots appris » n'est pas reproductible au pixel près : pendant la mise au point, deux passages du même APK ont eux aussi fini à des positions différentes, en paysage). Sur un téléphone, le code de la PR compose `AppNavHost` sans aucun enveloppant, comme develop.

## Méthode

- `_work/bin/run.sh <avd> <dossier> <nav> <rot portrait> <rot paysage>` : verrou émulateur, démarrage (`-no-snapshot`, `-no-snapshot-save` pour `dictus_api35`), français, Dictus comme clavier, puis les APK develop, app et clavier tour à tour, mêmes captures (`cap.py`), remise en état, arrêt.
- `cap.py` : lance l'app en portrait puis la tourne (sur API 35 une app lancée après la rotation reste en portrait), remet le portrait avant chaque arrêt forcé, défile sans élan (doigt immobile avant de lever).
- `sheet.py` fait les planches, `pixdiff.py` la comparaison.

## Limites

- Émulateur, images `google_apis` x86_64. Pas de vraie tablette ni de vrai pliable.
- `tab11` : `pixel_tablet` est en paysage à la rotation 0, d'où « portrait » = rotation 1.
