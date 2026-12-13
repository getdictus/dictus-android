# Proofs for PR #522 (#191, keyboard language panel)

Branch head `ba30c487`, x86_64 debug build (`-Pdictus.emulatorAbi=true`), AVD `dictus_api35` (Pixel 4 profile, API 35, system language en-US, so the keyboard shows the iOS EN strings; the French ones are covered by `KeyboardPanelUiTest`). Host field: Dictus › Réglages › « Envoyer un retour ». Switch set with `dictus_prefs.py set --bool debug_keyboard_panel true`; the store was backed up before and restored byte for byte after (`cmp` identical).

- `board-ios-vs-android.png`: iOS develop `docs/agents/screens/kbd.panel.png` beside the emulator, dark and light. No « Dictus Pro » pill on Android (`PremiumFlags.PAYWALL_VISIBLE = false`, iOS's gate).
- `android-panel-dark.png`, `android-panel-light.png`: full-size emulator captures; `ios-kbd.panel.png`: the iOS reference as is.
- `panel-language-and-layout.mp4` (19 s) and `video-contact-sheet.png` (1 frame/s): ☰ opens the panel (fade visible), English is checked, the panel stays; the English AZERTY pill fills; ✕ shows English on AZERTY (« space »); reopened, English back to QWERTY, French chosen, ✕.
- `back-closes-gear-opens-settings.png`: after the system back key, the keys are back (left); the gear closes the panel and opens Réglages (right).
- `switch-off-cycles.png`: switch restored (unset): ☰ cycles as on develop, FR → EN, and after a full turn back to FR.
