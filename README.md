# Proofs for PR #533 (#486, the keyboard panel lists all four languages)

AVD `dictus_api35` (Pixel 4 profile, API 35), x86_64 debug builds (`-Pdictus.emulatorAbi=true`, playstore flavour). Host field: Dictus › Réglages › « Envoyer un retour ». Switches `debug_keyboard_panel` and `debug_layout_picker_visible` set with `dictus_prefs.py set --bool … true`; in Réglages › Clavier › « Langues actives », English, Español and Deutsch unchecked, so the DataStore holds `keyboard_active_languages = {fr}` (read back from the file after the install of this branch).

- `board-ios-vs-android.png`: iOS develop `1cb60454` `docs/agents/screens/kbd.panel.png` | Android develop `6404b9cf` | this branch, same stored data.
- `pr1-before-develop.png`: develop, ☰ tapped: the panel lists Français only.
- `pr1-after.png`: this branch (`b762ee69`) installed over it with `install -r`, ☰ tapped: Français (checked), English, Español, Deutsch, as iOS.
- `ios-kbd.panel.png`: the iOS reference as is.
