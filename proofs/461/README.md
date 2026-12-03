# Preuves de la PR #461 (issue #458) : mot tapé entre guillemets

- `458-light.png`, `458-dark.png` : colonnes iOS develop (capsules) | Android interrupteur allumé | Android interrupteur éteint (= develop), au moment où le mot est sur le point d'être corrigé (`bonjout` tapé, avant Space).
- `android-on-*-b.png`, `android-off-*-b.png` : émulateur `dictus_api35` (profil Pixel 4, 1080 x 2280), build debug x86_64 de `feat/458-quotes-and-undo-row` à 0a5f0e5c (même code que la tête f236019b, qui n'ajoute que la carte de vérification), champ message du formulaire « Envoyer un retour » de Dictus, clavier français. Interrupteur : `debug_suggestion_capsules` réglé avec `tools/keyboard-bench/dictus_prefs.py` ; thème avec `set theme light|dark`.
- `ios-on-*-b.png` : repris de `proofs/457` (eux-mêmes de la PR iOS #1092, simulateur iPhone 17 Pro, iOS 27.2), iOS develop montre `“bonjout”`. Pas recapturés.

Émulateur seulement ; rien ici n'est une validation sur appareil.
