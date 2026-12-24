# Proofs for #577: What's new after an update (#442)

App build: `f8779163e862ca3e8204c9ba48b0e5c18e5c6bf5`, debug, x86_64, named 1.6.0 (versionCode 10600999). Emulator `dictus_api35`, 1080x2280 at 440 dpi. The "old version" is develop `9824ed37` named 1.5.0 (10500999). Each upgrade is `adb install -r` of 1.6.0 over 1.5.0, data kept.

| File | What it shows | iOS side |
| --- | --- | --- |
| `1-half-fr.png` | the sheet as it opens after the upgrade, French, light and dark | capture from dictus-ios `proofs/1323` |
| `2-half-en.png` | the same in English | capture from `proofs/1120` |
| `3-full.png` | dragged to full height: every change, the end of the list, English | capture from `proofs/1323` |
| `4-once.png` | 1.5.0, upgrade, « Continuer », relaunch: shown once | none, rule in `WhatsNew.swift` |
| `5-new-install.png` | no sheet on a new install, nor after its onboarding | capture from `docs/agents/evidence/974` |
| `6-settings.png` | the Réglages row and its full list | captures from `docs/agents/evidence/974` (2.0.2) |
| `7-landscape.png` | landscape opens at full height | none |
| `scenarios.log` | output of the scripted run: sheet yes or no and `last_version_seen` after each launch, downgrade included | |
| `play-notes-v1.6.0.json` | what `play-release-notes.sh v1.6.0` sends to Play | |

The new install is simulated: the preferences file was replaced by an empty one, because the AVD is shared and clearing the app would have deleted its models. The rule reads nothing but that file.

The PR head is now `4f9532ff0adfa8255452717039ff1d7fee69b8c2`. Its extra commit fixes a crash when the phone is turned with the sheet at half height, plus scripts, tests and docs. The captures were not redone; `WhatsNewSheetTest` covers the rotation.
