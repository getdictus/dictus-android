# #537 — clavier borné (#365, 2/2) : avant / après

Avant : `develop` à `09f20427`. Après : tête de la PR, `19efbee3`. Les deux en `./gradlew :app:assembleLibreDebug -Pdictus.emulatorAbi=true` (x86_64), sous `flock /tmp/dictus-gradle.lock`, puis `./gradlew --stop`. Fait le 14/12/2026, un émulateur à la fois, sous le verrou émulateur du skill `verify-dictus-android`. Thème Sombre, interface en français. Aucune dictée, aucun modèle.

Hôte : Google Messages (`am start -a SENDTO -d sms:5554` ; sur les tablettes Messages ouvre son champ de recherche, qui sert de champ). « Bonj » est tapé sur les touches de Dictus (glissement de 60 ms au centre de chaque touche), puis effacé.

Mêmes écrans dans `develop/` et `apres/` :

- `kbd-01-lettres-*` : clavier ouvert, lettres ;
- `kbd-02-bonj-*` : « Bonj » tapé, la barre montre « bonj / bonjour / bonjours » ;
- `kbd-03-emoji-portrait` : le panneau emoji.

Portrait et paysage. `planche.png` : develop à gauche, l'après à droite.

## Profils (ceux du #339 v3, `_work/bin/mkavd.sh`)

| Dossier | AVD | Taille dp | Plus petite largeur | Android | Navigation |
|---|---|---|---|---|---|
| `tab8` | `audit365_tab8` (`10.1in WXGA (Tablet)`, écran 800x1280 @160) | 800x1280 | 800 | 13 (API 33) | 3 boutons |
| `tab11` | `audit365_tab11` (`pixel_tablet`, 2560x1600 @320) | 1280x800 | 800 | 14 (API 34) | gestes, barre des tâches |
| `fold-ouvert` | `audit365_fold` (`7.6in Foldable` ouvert, 1768x2208 @420) | 673x841 | 673 | 15 (API 35) | gestes |
| `phone-api35` | `dictus_api35` (1080x2280 @440) | 393x829 | 393 | 15 (API 35) | gestes |

Les `audit365_*` ont été supprimés à la fin ; `dictus_api35` remis comme trouvé (`avd-state.txt`).

## Mesures (fenêtre IME de `dumpsys window`, rangées trouvées sur la capture)

| Profil | Orientation | Fenêtre IME, develop → après | Pas des rangées | Largeur des touches (zone) |
|---|---|---|---|---|
| `tab8` | portrait | 360 → 320 dp | 64 → 54 dp | 800 → 600 dp (x 100 à 700) |
| `tab8` | paysage | 360 → 320 dp | 64 → 54 dp | 1280 → 600 dp (x 340 à 940) |
| `tab11` | portrait | 360 → 320 dp | 64 → 54 dp | 800 → 600 dp |
| `tab11` | paysage | 360 → 320 dp | 64 → 54 dp | 1280 → 600 dp |
| `fold-ouvert` | portrait | 360 → 320 dp | 64 → 54 dp | 673 → 600 dp |
| `fold-ouvert` | paysage | 360 → 320 dp | 64 → 54 dp | 841 → 600 dp |
| `phone-api35` | portrait / paysage | inchangée (316 / 264 dp) | inchangé | toute la largeur |

La fenêtre IME compte la bande de navigation (48 dp) : 312 + 48 = 360, 272 + 48 = 320. Colonne d'une lettre : 60 dp au lieu de 80 (`tab8` portrait), 128 (`tab11` paysage) ou 67 (pliable portrait). Les côtés prennent le fond du clavier ; la barre (☰, suggestions, micro), les touches et le panneau emoji tiennent dans les 600 dp. « Bonj » tapé au centre des touches bornées donne bien « bonj », la frappe suit les touches déplacées (`*/apres/kbd-02-bonj-*.png`).

## Téléphone : rien ne bouge

`phone-api35/pixdiff.txt`, la barre d'état exclue (24 dp : l'heure est celle du système) : les cinq captures sont **identiques** en paysage ; en portrait, seuls 10 pixels diffèrent, tous dans le trait de navigation gestuelle (x 392 à 687, y 2176 à 2186), dont Android calcule la couleur d'après ce qu'il y a derrière ; aucun pixel du clavier ne change. Sur un téléphone, la PR compose l'arbre de develop sans enveloppant.

## Méthode

`_work/bin/run.sh`, `cap.py`, `drive.py` (pilote adb du #339 v3), `keys.py` (rangées de touches sur la capture), `pixdiff.py`, `sheet.py`. Voir le README de `proofs/536` pour le déroulé d'une session.

## Limites

- Émulateur, images `google_apis` x86_64 ; pas de vraie tablette ni de vrai pliable. La sensation des touches de 60 dp à deux pouces reste à voir sur un appareil.
- Pas de dictée : l'écran d'enregistrement et celui de transcription suivent la même borne par construction (même conteneur), sans capture ici.
