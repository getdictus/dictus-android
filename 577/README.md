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

## Review fixes

Made at `f060011c666ffa6f84dd36baae6ebd6c42dacd1b`. The files above are from `f8779163` and were not redone; at normal text size the half-height and full-height sheets look the same.

The files below compare `4f9532ff` (before) with `f060011c666ffa6f84dd36baae6ebd6c42dacd1b` (after). Same emulator, both named 1.6.0, the installed APK's SHA-256 checked against the local one, `last_version_seen` set back to 1.5.0 before each launch.

| File | What it shows |
| --- | --- |
| `8-large-text.png` | 360 x 640 dp, text x1.35. Before, a drag on the notes opens the sheet and the last highlights cannot be read at half height. After, it scrolls them, and they end above « Continuer ». |
| `9-landscape-1024x600.png` | a 1024 x 600 dp landscape window: half height before, full height after |
| `10-rotation.png` | phone turned with the sheet at half height, then turned back, on the new head |
| `review-fixes.log` | output of both scripted runs, crash count included. The rotation passes on `4f9532ff` too, which already had its fix; the crash itself was only reproduced in a unit test. |

## Momentum at half height

Left, `f060011c`; right, the app code of `a149acf132b5c6656e26989707fd5ec2000a7213`. Same emulator session, 360 x 640 dp window, text x1.35, same gesture, each installed APK's SHA-256 checked.

| File | What it shows |
| --- | --- |
| `11-flick.mp4` | one flick of 300 px in 75 ms. Left, the notes stop where the finger lifts. Right, they go on to their end above « Continuer », and the sheet stays at half height. |
| `12-two-flicks.mp4` | two flicks 150 ms apart. Left, the second one opens the sheet. Right, it scrolls the notes. |
| `flick.log` | output of the scripted run, with two more gestures: a slower swipe, and two flicks 600 ms apart |

## PR head

`a8070dda45abc42700d18632e8b405ad87561eec`. The two commits after `a149acf1` change when the sheet is recorded as seen, the Play script, tests and docs. Unit and shell tests cover them; the captures were not redone.
