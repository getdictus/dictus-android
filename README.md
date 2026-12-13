# Proofs for #529 (fixes #527)

« Envoyer un retour »: « Bonj » typed in « Votre nom » with the Dictus keyboard, then a rotation (`dictus_api35`) or an unfold and fold back (temporary foldable AVD). Before = `develop` 7712afae's `FeedbackScreen.kt`; after = PR head (`fix/527-feedback-focus`, 9eb2ed50 for the app code). Both are `assembleLibreDebug -Pdictus.emulatorAbi=true` builds, installed over the same app data.

Each `*.log` holds the state read by `bin/drive.py` after each step: `mInputShown` (`dumpsys input_method`), whether the IME window is visible (`dumpsys window InputMethod`), the focused EditText (uiautomator), screen size and rotation.

## Rotation, `dictus_api35` (Android 15, 1080×2280, portrait → landscape → portrait)

| | Before (develop) | After (this PR) |
|---|---|---|
| Typed, keyboard up | `rotation/rotation-before-1-before.png` | `rotation/rotation-after-1-before.png` |
| After rotation to landscape | `rotation/rotation-before-2-after-rotation.png`: « Bonj » kept, field unfocused, keyboard closed | `rotation/rotation-after-2-after-rotation.png`: field focused, Dictus keyboard up |
| After rotation back | `rotation/rotation-before-3-after-rotation-back.png`: same loss | `rotation/rotation-after-3-after-rotation-back.png`: focused, keyboard up |
| Video | `rotation/rotation-before.mp4` | `rotation/rotation-after.mp4` |
| Log | `mInputShown=false`, `focusedEditText=[]` after each rotation | `mInputShown=true`, `focusedEditText=['Bonj']` after each rotation |

## Fold, temporary AVD `audit527_fold` (`7.6in Foldable`, API 35), deleted afterwards

Fold simulated as in the #339 v3 audit: `adb emu fold` / `unfold` plus `wm size 884x2208` / `wm size reset` (this API 35 image keeps one display; the app gets the same screen-size configuration change as a real fold). `dumpsys device_state` reads `CLOSED` / `OPENED` at each step (see the logs).

| | Before (develop) | After (this PR) |
|---|---|---|
| Folded (884×2208), typed, keyboard up | `fold/fold-before-1-before.png` | `fold/fold-after-1-before.png` |
| After unfold (1768×2208) | `fold/fold-before-2-after-unfold.png`: « Bonj » kept, field unfocused, keyboard closed | `fold/fold-after-2-after-unfold.png`: field focused, Dictus keyboard up |
| After folding back | `fold/fold-before-3-after-fold.png`: same loss | `fold/fold-after-3-after-fold.png`: focused, keyboard up |
| Video | `fold/fold-before.mp4` | `fold/fold-after.mp4` |

## Not covered here

- A real foldable (a real fold switches physical displays). Not available.
- Coming back from « Voir ce qui sera envoyé » not reopening the keyboard: covered by the unit test `FeedbackScreenFocusTest`, not driven on the emulator.

## Scripts

`bin/boot.sh` (waits for `/tmp/dictus-gradle.lock`, hands it to qemu until `adb emu kill`), `bin/setup-fold.sh` (installs Dictus on the fresh foldable AVD and copies `dictus_api35`'s app preferences so onboarding is skipped), `bin/drive.py <serial> <apk> <out> <label> <rotate|fold>`.
