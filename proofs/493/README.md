# #493 — What's new sheet after an update (refs #442)

Emulator `dictus_api35` (x86_64, API 35, 1080x2280), 2026-12-08. The build is debug x86_64 of
`22bf83da`, named 1.6.0 (`VERSION_NAME=1.6.0 VERSION_CODE=10600999`). It was installed with
`adb install -r` over develop `dc7e6083`, named 1.5.0, so the data was kept. The switch and the key
were set with `tools/keyboard-bench/dictus_prefs.py`. The captures were taken with `adb screencap`.
`last_version_seen = 0` stands for an absent key: the rule treats both the same, since « 0 » is
older than any version.

| File | What it shows | Key `last_version_seen` |
| --- | --- | --- |
| `0-develop-1.5.0-home-fr.png` | develop named 1.5.0, before the update | `0` |
| `off-1-home-fr.png`, `off-2-settings-about-fr.png` | 1.6.0 over it, `debug_whats_new_visible` off: no sheet, no « Nouveautés » row between Version and « Envoyer un retour » | still `0` |
| `1-update-shown-fr.png` | switch on, first launch: the sheet | `1.6.0` once on screen |
| `3-relaunch-not-shown-again-fr.png` | app force-stopped, relaunched: no sheet | `1.6.0` |
| `4a-settings-row-fr.png`, `4b-…-fr.png`, `4c-…-end-fr.png` | Réglages › À propos › Nouveautés, then the full list (top and end) | |
| `1-update-shown-en.png`, `4a-settings-row-en.png`, `4b-reopened-from-settings-en.png` | key set back to `1.5.0`, app locale `en` | `1.6.0` after the sheet |
| `2a-new-install-onboarding-fr.png`, `2-new-install-fr.png` | onboarding not completed, key `0`: the launch records the version; after the onboarding, no sheet | `0` → `1.6.0` at the onboarding launch |

The `board-*.jpg` files put iOS's `docs/agents/evidence/974/` captures (getdictus/dictus-ios
develop) next to the emulator's. Those iOS captures show the old full-screen design. The current
iOS sheet, which Android follows, is in `board-1b-ios-current-sheet.jpg`
(`docs/agents/evidence/974/sheet/`).

At the end the AVD was put back the way it was: switch off, app locale `fr`. The `last_version_seen`
key stays at `1.6.0`.
