# #560 round 2 proofs (PR #561): one-accent strips and narrow strips

dictus_api35 (x86_64, API 35), 1080x2280 at 440 dpi, Dictus as keyboard in the Messages compose field.
Before: PR head `d85efbd9`. After: this push (code `ba37b56a`). Debug builds with `-Pdictus.emulatorAbi=true`.
Screens are cropped below the text field, whose draft is not ours.

- `560-landscape.png`: held « y » (one accent, the strip narrower than the key), « y » slid onto « ÿ »,
  held « n » (two accents, below two landscape key cells).
- `560-portrait.png`: held « e » (seven accents, wide) and « y » (one accent, below two key cells).
- Columns: 1. iOS's outline computed by `boards.py` from getdictus/dictus-ios@dcfd248
  `KeyOverlayView.getOverlayPoints` (regular bubble below two key cells, `:145`, else the wide branch), with
  iOS's constants, drawn on the same keys: **not an iOS screenshot**. 2. before. 3. after. 4. after with the
  iOS outline in red. iOS's options are a key cell wide, so its strips are wider than Android's 44 dp cells.
- `raw/after-land-a.png`: « a » in landscape, whose key reaches 3 px past the strip's 4 dp screen inset:
  the tail covers the key to its left edge.
- Drag and second finger on the after build, cursor at the end of the field:
  - `raw/after-slide-e-up.png`, `-slide-e-row.png`: hold « e », slide to (346, 1480) / (330, 1634): « ę » both
    times, as develop `4c50716e` (round 1).
  - `raw/after-two-e-r.png`, `-two-e-k.png`: hold « e », second finger on « r » / « k » (`sendevent`):
    « er » and « ek », as develop.
  - `raw/*-land-y-pick.png`: hold « y », slide up onto « ÿ »: « ÿ » highlighted and typed, before and after.
