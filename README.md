# Proofs for PR #534 (#486, remove « Langues actives »)

AVD `dictus_api35` (Pixel 4 profile, API 35), x86_64 debug builds (`-Pdictus.emulatorAbi=true`, playstore flavour). Switch set with `dictus_prefs.py set --bool debug_layout_picker_visible true` in both runs.

- `board-settings-before-after.png`: Réglages › Clavier, develop `6404b9cf` beside this branch (`a730f7a4`).
- `pr2-before-settings.png`: develop, switch on: « Langues actives » under « Langue du clavier ».
- `pr2-after-settings.png`: this branch, switch still true in the DataStore: no row; « Retour haptique » follows « Langue du clavier ».
