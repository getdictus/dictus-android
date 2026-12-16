# #553 proofs (PR #559)

dictus_api35 (x86_64, API 35), 1080x2280 at 440 dpi, Dictus as keyboard in the app's feedback message field.
Before: develop `7b6ed35e`. After: PR head (`0286ff06` code, same as the head). Debug builds with `-Pdictus.emulatorAbi=true`.

- `553-portrait.png`, `553-landscape.png`: held « q » (row 2, left edge), « g » (centred), « p » (row 1, right edge).
  Column 1 is iOS's outline computed from getdictus/dictus-ios@dcfd248 `KeyOverlayView.getOverlayPoints`
  (regular bubble) with iOS's constants (12 pt radius, 3 pt key margin, 10 pt key corners, 48 pt bubble),
  drawn on the same keys: not an iOS screenshot. Column 2 develop, column 3 this PR, column 4 this PR with
  the iOS outline in red.
- `raw/`: the full screenshots, captured with `input motionevent DOWN`, `screencap` while held, `UP`.
- `rolls/`: two fingers with `sendevent` on `/dev/input/event2`. Finger 1 holds « s »; finger 2 lands at
  (240, 1660), on « e » under the « s » bubble, or at (235, 1778), on the left edge of « d ».
  - `before-roll-ctrl.png`: develop, finger 2 outside the bubble (300, 1660): « s » and « e » typed (control).
  - `before-roll-cover.png`: develop, finger 2 under the bubble: no « e » preview, only « s » typed (field « Gqp » → « Gqpses » across the control and this roll: « se » then « s »).
  - `after-roll-cover.png` / `-end.png`: this PR, same point: « e » preview shows, « s » and « e » typed (« Gqp » → « Gqpse »).
  - `after-roll-side.png` / `-end.png`: this PR, finger 2 on « d » beside the held « s », inside the preview window: « s » and « d » typed (« Gqpse » → « Gqpsesd »).
