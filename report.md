# #339 v3 — Android 15 à 3 boutons et pliable

Build : `develop` à `7712afae` (#521), `./gradlew :app:assembleLibreDebug -Pdictus.emulatorAbi=true` sous `flock /tmp/dictus-gradle.lock`, code de sortie 0, versionName `1.5.0-346-g7712afae`, interface en français. Fait le 13/12/2026 entre 15:02 et 16:21, un émulateur à la fois (AVD de 2 Go). L'émulateur a gardé le verrou Gradle de son démarrage à son arrêt (`_work/bin/boot.sh`, `stop.sh`).

Périmètre : les deux zones que la v2 (`proofs/339-v2`, 08/12) n'a pas revues. B1, la barre d'onglets sur Android 15 avec navigation à 3 boutons (edge-to-edge imposé). C4, le pliable plié puis ouvert, et le passage de l'un à l'autre.

Même méthode que la v2 : composeur de Google Messages avec 5554, « Bonj » tapé sur les touches de Dictus (glissement de 60 ms au centre de chaque touche), mesures en dp sur les captures et la fenêtre IME (`dumpsys window`), une planche par profil et par variante. Chaque profil est passé quatre fois : thème clair (`theme = light`, Android en mode jour) et sombre (`theme = dark`, Android en mode nuit), chacun avec la police à 1,0 puis à 1,3 (`font_scale`). Develop est pris tel quel : les interrupteurs debug sont à leur valeur par défaut, contrairement à la v2.

Aucune dictée, aucun modèle téléchargé.

## Profils

| Profil (dossier) | AVD (profil SDK) | Écran (px) | Densité | Taille dp | Android | Navigation | Planches |
|---|---|---|---|---|---|---|---|
| `b1` | `audit339v3_b1` (`medium_phone`) | 1080×2400 | 420 | 411×914 | 15 (API 35) | 3 boutons | `b1/planche-<variante>.png` |
| `c4-plie` | `audit339v3_c4` (`7.6in Foldable`, plié) | 884×2208 | 420 | 337×841 | 15 (API 35) | gestes | `c4-plie/planche-<variante>.png` |
| `c4-ouvert` | même AVD, ouvert | 1768×2208 | 420 | 674×841 | 15 (API 35) | gestes | `c4-ouvert/planche-<variante>.png` |
| `c4-pliage` | même AVD, passage plié ↔ ouvert | — | 420 | — | 15 (API 35) | gestes | `c4-pliage/planche-<variante>.png` |

Variantes : `clair-n`, `sombre-n`, `clair-p13`, `sombre-p13` (thème, puis police 1,0 ou 1,3). Les captures sont nommées `<variante>-<écran>.png` ; chaque dossier a son `metrics.txt` (cadre de la fenêtre IME, barres système, onglets, densité, police, rotation de chaque capture).

L'SDK de cette machine n'a pas de profil `pixel_fold` ; `7.6in Foldable` (« Fold-in with outer display », écran externe 884×2208) est le profil pliable le plus proche. Voir Limites pour la façon dont l'écran externe est simulé.

## B1 : la barre d'onglets sous la navigation 3 boutons ?

Non. Sur Android 15 avec la navigation à 3 boutons (barre de 48 dp, `navigationBars` = `[0,2274][1080,2400]`), la barre d'onglets s'arrête au-dessus de la barre système dans toutes les variantes. Les libellés finissent à 2206 px (police 1,0) ou 2212 px (1,3), soit 26 et 24 dp au-dessus des boutons (`b1/clair-n-app-08-accueil.png`, `b1/sombre-p13-app-09-modeles.png`, `metrics.txt` ligne `tabs=`). En paysage, la barre système passe à droite (`[2274,0][2400,1080]`) et l'app s'arrête à sa gauche (`b1/clair-n-app-08b-accueil-paysage.png`). Le correctif de #343 tient.

## Clavier : mesures

Mesuré sur `*-kbd-*-1-lettres.png` (`_work/measures.txt`). Identique dans les quatre variantes, à 1 dp près (ombre des touches).

| Profil | Orientation | Écran (dp) | Fenêtre IME | Pas des rangées | Colonne de lettre | Espace au-dessus | Bas des touches |
|---|---|---|---|---|---|---|---|
| `b1` | portrait | 411×914 | 326 dp (36 %), barre de navigation comprise | 55,6 dp | 41,1 dp | 588 dp | 3-4 dp au-dessus des boutons |
| `b1` | paysage | 914×411 | 216 dp, large de 866 dp (boutons à droite) | 40,0 dp | 86,6 dp | 195 dp | — |
| `c4-plie` | portrait | 337×841 | 286 dp (34 %) | 45,3 dp | 33,7 dp | 555 dp | 28 dp au-dessus du trait |
| `c4-plie` | paysage | 841×337 | 313 dp (93 %), mode plein écran d'Android | 40,0 dp | 84,1 dp | 24 dp | 29 dp |
| `c4-ouvert` | portrait | 674×841 | 360 dp (43 %) | 64,0 dp | 67,4 dp | 481 dp | 20 dp |
| `c4-ouvert` | paysage | 841×674 | 360 dp (54 %) | 64,0 dp | 84,1 dp | 313 dp | 20 dp |

La police à 1,3 ne change pas le clavier (ses tailles sont en dp). En paysage plié, la fenêtre IME couvre presque tout l'écran parce qu'Android passe Messages en saisie plein écran (champ « bonj » et OK en haut, `c4-plie/sombre-p13-kbd-paysage-2-bonj.png`) : le texte tapé reste visible. La colonne de 33,7 dp en portrait plié est la largeur de toucher de #370, pas un défaut nouveau.

## Constats par profil

### `b1` (411×914 dp, Android 15, 3 boutons)

- Barre d'onglets : au-dessus des boutons, voir plus haut.
- Clavier : lettres, « Bonj / Bonjour / Bonjours », popup d'accents, `123` et emoji corrects dans les quatre variantes, en portrait et en paysage (`b1/clair-n-kbd-portrait-2-bonj.png`, `b1/sombre-p13-kbd-paysage-2-bonj.png`). La rangée du bas s'arrête juste au-dessus des boutons ; Android ajoute sous le clavier son bouton de fermeture et le sélecteur de clavier.
- Onboarding : accueil, langue, ajout du clavier, « Essayez maintenant » clavier ouvert, « C'est prêt » corrects en portrait dans les quatre variantes (`b1/sombre-p13-app-04a-firstDictation-clavier.png`). En paysage, « Essayez maintenant » montre son champ au-dessus du clavier (`b1/clair-n-app-04b-firstDictation-paysage.png`) ; l'étape langue fait défiler son contenu sous « Continuer » (`b1/sombre-p13-app-02b-language-paysage.png`), comportement voulu par la PR #362 (#358), déjà noté en v2.
- Réglages : libellés sur deux lignes à 1,3 sans coupure (« Garder la correction si l'app la coupe », « Version » et sa valeur, `b1/sombre-p13-app-10-reglages.png`, `b1/sombre-p13-app-10c-reglages-defile2.png`).
- **D1** : en thème clair, les icônes de la barre d'état sont blanches sur le fond clair de l'app, et les boutons Retour / Accueil / Récents sont gris foncé sur la bande grise de la barre de navigation : les deux sont presque invisibles, sur tous les écrans de l'app, en portrait et en paysage (`b1/clair-n-app-08-accueil.png`, `b1/clair-n-app-08b-accueil-paysage.png`, `b1/clair-p13-app-01-welcome.png`). Mesure : boutons `#45464F` sur `#565657`. En sombre, icônes et boutons sont clairs et lisibles (`b1/sombre-n-app-08-accueil.png`). Google Messages, sur le même appareil en mode jour, a des icônes d'état sombres et lisibles (`b1/clair-n-kbd-portrait-1-lettres.png`).

### `c4-plie` (337×841 dp, écran externe)

- Clavier : correct dans les quatre variantes, en portrait et en paysage (`c4-plie/clair-n-kbd-portrait-2-bonj.png`, `c4-plie/sombre-p13-kbd-portrait-3-accents-e.png` : les sept accents tiennent dans la largeur).
- Onboarding : titres sur deux lignes à 1,3 (« Essayez / maintenant », « Parlez. Dictus / écrit. »), rien de coupé (`c4-plie/sombre-p13-app-01-welcome.png`, `c4-plie/sombre-p13-app-04a-firstDictation-clavier.png`). « Essayez maintenant » garde champ, bannière et « Passer » au-dessus du clavier : C4 du #339 v1 (champ d'essai réduit) est réglé.
- Paysage (337 dp de haut) : l'accueil masque l'illustration et tient en entier, même à 1,3 (`c4-plie/sombre-p13-app-01b-welcome-paysage.png`), au contraire de N1 de la v2 sur `police` ; l'étape langue fait défiler son contenu et revient en haut d'un glissement (`c4-plie/sombre-p13-app-02c-language-paysage-glisse-bas.png`).
- **D1** (barre d'état seulement, la navigation est en gestes) : icônes blanches sur fond clair en thème clair (`c4-plie/clair-n-app-08-accueil.png`). Le trait de navigation reste visible.

### `c4-ouvert` (674×841 dp)

- Clavier et app étirés sur toute la largeur (touches de 67 dp de large, `c4-ouvert/clair-n-kbd-portrait-2-bonj.png`, `c4-ouvert/sombre-p13-app-10-reglages.png`) : relève de #365, voir plus bas.
- Aucun texte coupé, aucun élément sous une barre système, dans les quatre variantes et les deux orientations (`c4-ouvert/sombre-p13-app-04b-firstDictation-paysage.png`).
- **D1** : même barre d'état illisible en thème clair (`c4-ouvert/clair-n-app-08-accueil.png`).

### `c4-pliage` (passage plié ↔ ouvert)

Étapes (`_work/bin/pass.py … plier` et `plier-retour`) : un écran affiché plié, dépliage, capture, puis repliage, capture. Toutes les variantes ont été passées ; les constats sont les mêmes dans les quatre.

- « Essayez maintenant », clavier ouvert : après le dépliage puis le repliage, l'étape, le champ, la bannière, « Passer » et le clavier restent là, le clavier se replace en bas de l'écran à la nouvelle largeur (`c4-pliage/clair-n-plier-2a-essayez-plie-clavier.png`, `…-2b-essayez-ouvert-apres-depliage.png`, `…-2c-essayez-plie-apres-pliage.png`).
- Onboarding, étapes accueil, langue et ajout du clavier : l'étape est gardée dans les deux sens (`c4-pliage/sombre-p13-plier-4b-welcome-plie-apres-pliage.png`, `…-5b-keyboardSetup-plie-apres-pliage.png`, `…-3b-langue-ouvert-apres-depliage.png`).
- Réglages défilés et onglet Modèles : l'onglet et la position de défilement sont gardés (`c4-pliage/sombre-p13-plier-6a-reglages-plie-defile.png` → `6b` → `6c`, `…-7a-modeles-plie.png` → `7b`).
- Google Messages : au dépliage, Messages remplace la conversation par son propre écran « Se connecter » (`c4-pliage/clair-n-plier-1c-messages-ouvert-apres-depliage.png`). C'est un comportement de Messages, pas de Dictus ; le test « Bonj tapé puis dépliage » a donc été refait dans un champ de Dictus (« Envoyer un retour »).
- **D2** : dans « Envoyer un retour », « Bonj » tapé dans « Votre nom », clavier ouvert : au dépliage, le texte reste mais le champ perd le focus et le clavier se ferme ; au repliage, pareil (`c4-pliage/clair-n-plier-8b-retour-plie-bonj.png`, `…-8c-retour-ouvert-apres-depliage.png`, `…-8d-retour-ouvert-2s.png`, `…-8f-retour-plie-apres-pliage.png`). Une simple rotation, plié, fait la même chose (`c4-pliage/sombre-p13-plier-9a-retour-plie-clavier-avant-rotation.png`, `…-9b-retour-plie-apres-rotation.png`) : le défaut vient du changement de configuration, pas du pliage seul.

## Défauts par profil

| # | Défaut | `b1` | `c4-plie` | `c4-ouvert` | `c4-pliage` | Capture |
|---|---|---|---|---|---|---|
| D1 | Thème clair sur Android 15 : icônes de la barre d'état blanches sur fond clair ; avec 3 boutons, boutons de navigation sombres sur bande grise. Presque invisibles. | oui (état et navigation, clair-n et clair-p13) | oui (état) | oui (état) | oui (état) | `b1/clair-n-app-08-accueil.png`, `b1/clair-n-app-08b-accueil-paysage.png` |
| D2 | « Envoyer un retour » : après un pliage, un dépliage ou une rotation, le champ perd le focus et le clavier se ferme ; le texte reste | non testé | oui (rotation) | — | oui (dans les deux sens, 4 variantes) | `c4-pliage/clair-n-plier-8c-retour-ouvert-apres-depliage.png` |

Gravité : D1 est visible sur chaque écran de l'app en thème clair, sur tout appareil Android 15+ (la barre d'état), et sur ceux à 3 boutons (la navigation). D2 demande de retoucher le champ ; rien n'est perdu.

Causes probables :

- D1 : l'activité utilise `@style/Theme.AppCompat.NoActionBar` (`app/src/main/AndroidManifest.xml:23` et `:28`), un thème sombre dont la barre d'état a des icônes claires, et aucun code de l'app ne règle l'apparence des barres système selon le thème de Dictus (pas d'`enableEdgeToEdge(SystemBarStyle…)` ni d'`isAppearanceLightStatusBars` dans `app/` et `core/`). Avant Android 15, la barre d'état avait son propre fond sombre, ce qui cachait le problème ; avec l'edge-to-edge imposé par `targetSdk 36` (`app/build.gradle.kts:231`), elle est transparente sur le fond clair. Pour les boutons de navigation sombres sur bande grise, je n'ai pas trouvé d'où vient la couleur : je ne donne pas de cause.
- D2 : `MainActivity` n'a pas de `android:configChanges` (`app/src/main/AndroidManifest.xml:26`), donc un changement de taille ou d'orientation recrée l'écran ; le texte est restauré, pas le focus. « Essayez maintenant » redemande le focus et le clavier à chaque retour au premier plan (`app/src/main/java/dev/pivisolutions/dictus/onboarding/OnboardingTestRecordingScreen.kt:181-193`), d'où son bon comportement ; `FeedbackScreen.kt` ne le fait pas (aucun `FocusRequester`). Je n'ai pas vérifié en journal que l'activité est bien recréée : le même PID et le même enregistrement d'activité restent au premier plan.

## Ce qui relève de #365

Sur le pliable ouvert (674×841 dp) : clavier de 360 dp de haut et colonnes de 67 dp étirées sur toute la largeur, cartes Modèles et Réglages étirées, onboarding étiré sur toute la largeur (`c4-ouvert/clair-n-kbd-portrait-2-bonj.png`, `c4-ouvert/clair-n-app-09-modeles.png`, `c4-ouvert/sombre-p13-app-02-language.png`). C'est l'étirement de V4 du #339, inchangé ; noté pour #365, pas compté comme défaut.

## Ce qui a changé depuis le #339 v1

| Constat | État au 13/12 | Capture |
|---|---|---|
| B1 barre d'onglets sous la navigation 3 boutons (#343) | réglé sur Android 15, portrait et paysage, police 1,0 et 1,3 | `b1/clair-p13-app-08-accueil.png` |
| C4 champ d'essai réduit sur l'écran externe | réglé : champ, bannière et « Passer » au-dessus du clavier | `c4-plie/clair-n-app-04a-firstDictation-clavier.png` |

## Limites

- Émulateur, images `google_apis` x86_64 sans surcouche constructeur ; pas de `pixel_fold` dans l'SDK installé.
- Pliage simulé : sur cette image API 35, `adb emu fold` fait bien passer l'état de l'appareil à `CLOSED`, mais l'écran reste à 1768×2208 (avec ou sans fenêtre d'émulateur). L'écran externe est donc obtenu avec `wm size 884x2208` (la `displayRegion` du profil), en même temps que `emu fold`, comme le #339 v1. L'app reçoit le même changement de configuration (taille d'écran) qu'au vrai pliage, mais un vrai Fold change d'écran physique ; à vérifier sur un appareil si D2 doit être confirmé ailleurs que sur la rotation.
- B1 : sur la première passe, l'overlay `navbar.threebutton` se lisait actif alors que le lanceur dessinait encore le trait des gestes ; les captures ont été jetées et refaites après bascule gestes → 3 boutons (`boot.sh` le fait maintenant). Toutes les captures `b1` du rapport ont la barre de 48 dp (`metrics.txt`, `navigationBars`).
- D2 n'a pas été passé sur `b1` (la rotation y aurait suffi), ni « Envoyer un retour » ouvert dans d'autres variantes que la rotation `sombre-p13`.
- Les étapes de l'onboarding ont été ouvertes en écrivant `onboarding_step` dans le DataStore, pas en parcourant le flux ; l'étape Microphone n'est pas capturée (elle renvoie à l'ajout du clavier sans modèle, comme en v2).
- Pas de modèle installé : l'Accueil montre « Télécharger un modèle pour commencer ».

## Méthode

- `_work/bin/mkavd.sh <nom> <api> <profil SDK>` crée `audit339v3_<nom>` (2 Go, pas de clavier physique, pas de micro). Les deux AVD ont été supprimés à la fin ; `dictus_api35` n'a pas été touché.
- `_work/bin/boot.sh <nom> <gestural|threebutton>` attend 4 Go disponibles et aucun `qemu`, prend `/tmp/dictus-gradle.lock` et le passe à l'émulateur, qui le garde jusqu'à `adb emu kill` (`stop.sh`, qui liste ensuite les détenteurs du verrou : seulement d'autres sessions). Serveur adb démarré avant le verrou pour qu'il n'en hérite pas.
- `_work/bin/pass.py <dossier> <clair|sombre> <n|p13> <étapes>` : `app` (onboarding, Accueil, Modèles, Réglages, portrait et paysage), `kbd` (Messages, « Bonj », accents, `123`, emoji, portrait et paysage), `fold`/`unfold`, `plier` (passages plié ↔ ouvert) et `plier-retour` (même chose dans « Envoyer un retour »). `drive.py` est le pilote adb (préférences revérifiées après chaque écriture, voir la v2) ; `keys.py` trouve les rangées de touches sur la capture ; `measure.py` sort `_work/measures.txt` ; `sheet.py` fait les planches.

## Issue drafts

### D1 — Light theme: status bar icons (and 3-button nav icons) unreadable on Android 15+

**Profile:** Android 15 (API 35) emulator, `medium_phone` 1080×2400 @420, 3-button navigation; also the 7.6" foldable (gesture navigation, status bar only). Dictus `develop` 7712afae, theme `Clair`, Android in day mode, font scale 1.0 and 1.3.

**Steps:**
1. Android 15 device with 3-button navigation, system in light (day) mode.
2. Dictus › Réglages › Thème › Clair.
3. Open any screen: Accueil, Modèles, Réglages, any onboarding step.

**Expected:** dark status bar icons on the light background, and readable Back / Home / Recents buttons, as in Google Messages on the same device.

**Observed:** status bar icons (time, network, battery) are white on the light app background; the 3-button navigation buttons are dark grey (`#45464F`) on a grey band (`#565657`). Both are nearly invisible, in portrait and landscape. The dark theme is fine.

**Captures:** `proofs/339-v3` branch, `b1/clair-n-app-08-accueil.png`, `b1/clair-n-app-08b-accueil-paysage.png`, `c4-plie/clair-n-app-08-accueil.png`; dark for comparison `b1/sombre-n-app-08-accueil.png`.

**Likely cause:** the activity uses `@style/Theme.AppCompat.NoActionBar` (`app/src/main/AndroidManifest.xml:23,28`), a dark theme with light status bar icons, and nothing sets the system bar appearance from the Dictus theme (no `enableEdgeToEdge(SystemBarStyle…)` / `WindowInsetsControllerCompat.isAppearanceLightStatusBars`). Before Android 15 the status bar had its own dark background; with the edge-to-edge enforced by `targetSdk 36` it is transparent over the light background. Where the dark navigation icons come from is not established.

Refs #339, #343.

### D2 — « Envoyer un retour »: the field loses focus and the keyboard closes after a fold, unfold or rotation

**Profile:** 7.6" foldable emulator (API 35), folded (884×2208) and unfolded (1768×2208), all four variants (light/dark, font 1.0/1.3). Dictus `develop` 7712afae.

**Steps:**
1. Réglages › Envoyer un retour.
2. Tap « Votre nom », type « Bonj » on the Dictus keyboard.
3. Unfold the device (or fold it back, or rotate it).

**Expected:** the field keeps the focus and the keyboard stays up, as on « Essayez maintenant » in the onboarding, which keeps both through the same fold and unfold.

**Observed:** « Bonj » is kept, but the field is no longer focused and the keyboard is closed; the user has to tap the field again. Same after folding back, and after a rotation while folded.

**Captures:** `proofs/339-v3` branch, `c4-pliage/clair-n-plier-8b-retour-plie-bonj.png` → `c4-pliage/clair-n-plier-8c-retour-ouvert-apres-depliage.png` → `c4-pliage/clair-n-plier-8f-retour-plie-apres-pliage.png`; rotation: `c4-pliage/sombre-p13-plier-9a-retour-plie-clavier-avant-rotation.png` → `…-9b-retour-plie-apres-rotation.png`.

**Likely cause:** `MainActivity` declares no `android:configChanges` (`app/src/main/AndroidManifest.xml:26`), so a size or orientation change rebuilds the screen; the text is restored, the focus is not. `OnboardingTestRecordingScreen.kt:181-193` requests the focus and shows the keyboard again each time the page comes back to the front; `FeedbackScreen.kt` has no `FocusRequester`. Not confirmed with a log that the activity is recreated.

**Note:** fold simulated with `adb emu fold` + `wm size 884x2208` (the API 35 image keeps one display); the rotation case reproduces it without the simulation.

Refs #339.
