# PR #541 — predictive back (#311, audit row 3)

Emulator `dictus_api35` (Android 15, x86_64, 1080x2280, gesture navigation), `app-libre-debug.apk`
built with `-Pdictus.emulatorAbi=true`: `before` = develop `7fcccfa5`, `after` = PR head `acd558bb`.
Filmed with `adb shell screenrecord`; the swipe is `adb shell input motionevent` from x = 3 px at
y = 1200: in to 450 px over ~1 s, held 1.5 s, then released at 620 px (`*-release`) or brought back
to 5 px and lifted (`*-cancel`). `*-sheet.png`: 4 frames per second.

| Clip | Before | After |
|---|---|---|
| History, held then released | only the system chevron; History leaves after the lift | History slides down with the finger over Home, closes on release |
| Réglages > Sons, held then released | only the chevron | Sons slides right over Réglages, finishes on release |
| Réglages > Sons, held then cancelled | stays (nothing moved) | slides right, comes back, stays on Sons |

History rows are transcriptions of the synthetic French test clips (#149).
