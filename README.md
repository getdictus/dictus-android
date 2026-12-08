# Preuves #497 (PR #500)

Accueil de l'onboarding en paysage avec une grande police. Avant : develop `194c929`. Après : `0c7ab98`, le head de la PR. APK `assembleLibreDebug -Pdictus.emulatorAbi=true`, interface en français, émulateurs x86_64 `google_apis`, navigation par gestes.

| Planche | Profil |
|---|---|
| [planche-police-0c7ab98.png](planche-police-0c7ab98.png) | `police`, API 30, 1080×2340, densité 440 portée à 506, police 1,3 (740×342 dp en paysage) : paysage clair, sombre, après un glissement, et police 2,0 |
| [planche-police-portrait-0c7ab98.png](planche-police-portrait-0c7ab98.png) | `police` en portrait (non-régression), et police 2,0 |
| [planche-std-0c7ab98.png](planche-std-0c7ab98.png) | `std`, API 34, 1080×2400, 420 dpi (411×914 dp) : paysage et portrait, clair et sombre (non-régression) |

Résultats :

- `police`, paysage, avant : la scène est dessinée sur le titre et le sous-titre est coupé à mi-hauteur. Après : aucune scène ; titre et sous-titre entiers au-dessus des points, pager de 135 dp au lieu de 95 (la barre du haut, vide, est repliée). Identique en clair et en sombre.
- `police` à la police 2,0 (le maximum, réglé en ligne de commande) : le titre et le sous-titre tiennent. Le titre touche le haut de la page, sans marge, mais n'est pas coupé.
- `police` en portrait : mêmes bornes avant/après.
- `std` en paysage : bornes uiautomator de la scène, du titre, du sous-titre, des points et de « Commencer » identiques au pixel (fichiers `.xml`). Seul nouveau nœud : un `ScrollView` qui n'a rien à faire défiler. Portrait identique.

Les fichiers `police/*.png` et `std/*.png` sont les captures brutes, `*.xml` les arbres uiautomator correspondants.
