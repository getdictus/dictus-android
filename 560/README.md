# #560 proofs (PR #561)

dictus_api35 (x86_64, API 35), 1080x2280 at 440 dpi, Dictus as keyboard in the Messages compose field.
Before: develop `4c50716e`. After: PR head code (`61f1ed9a`). Debug builds with `-Pdictus.emulatorAbi=true`.

- `560-portrait.png`: held « e » (centred under its strip), « a » (left screen edge), « o » (right side).
- `560-landscape.png`: the same, plus « n » (2 accents) and « y » (1 accent), where iOS would draw its regular bubble.
  Column 1 is iOS's outline computed by `boards.py` from getdictus/dictus-ios@dcfd248
  `KeyOverlayView.getOverlayPoints` (wide branch when the overlay is at least two key cells wide, else the
  regular bubble), with iOS's constants (12 pt radius, 10 pt key corners, 3 pt margin, option = key cell,
  narrowed by `AccentPopupFit`), drawn on the Android keys measured in the develop capture: **not an iOS
  screenshot**. Column 2 develop, column 3 this PR, column 4 this PR with the iOS outline in red.
- `raw/<build>-<port|land>-<letter>.png`: full screenshots, `input motionevent DOWN`, `screencap` while held, `UP`.
- `raw/<build>-slide-e-up.png`, `-slide-e-row.png`: hold « e », slide in 6 steps to (346, 1480) on the strip,
  or along the row to (330, 1634), capture while held, lift. Both builds type « ę » both times (default
  reading, `debug_accent_strip_hit_test` off).
- `raw/<build>-two-e-r.png`, `-two-e-k.png`: two fingers with `sendevent` on `/dev/input/event2` (adb root).
  Finger 1 holds « e » until the strip opens; finger 2 taps « r » (378, 1634: inside the strip's width, on the
  held row) or « k » (810, 1780: outside). develop: « er », « ek ». This PR: « er », « ek ».
- `raw/first-build-two-e-r.png`, `-two-e-k.png`: the PR's first build, tail drawn in the strip's own
  (touchable) window: « r » was lost (« e » only), « ek » typed. Why the outline has its own window that takes no touch.
