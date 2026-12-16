# #554: preview bubble and accent strip sized from the row (PR #556)

Emulator `dictus_api35` (1080x2280, API 35). « e » held in Dictus's feedback message field (Réglages › Envoyer un retour) with `input motionevent DOWN`, captured once at touch-down (preview) and once 1.2 s later (accent strip). `before` = develop `8d35995f` (`ime/`), `after` = PR head `8329a2fe`, both `assembleLibreDebug -Pdictus.emulatorAbi=true`. Density 440 (default), then `wm density 160` and `wm density reset`. `*-crop.png` = the keyboard area of the full capture.

## Measured (px read from the captures, dp = px / (dpi / 160))

| | 440 before | 440 after | 160 before | 160 after |
|---|---|---|---|---|
| preview (w x h) | 42.2 x 52 dp | 62.5 x 48 dp | 42 x 52 dp | 84 x 48 dp |
| accent strip height | 44 dp | 48 dp | 44 dp | 48 dp |
| popup bottom (px row) | 1553 | 1553 | 2011 | 2011 |

The bottom row is unchanged, so the #551 position (key top minus 4 dp) is kept. The pressed « e » key is 35.3 dp wide at 440 dpi (cell 39.3 dp, so 39.3 + 24 = 63.3 dp) and 56 dp at 160 dpi (the 600 dp tablet keyboard: 56 + 4 + 24 = 84 dp).

## iOS reference (getdictus/dictus-ios `dcfd248`, code; no iOS screenshot taken)

- `DictusKeyboard/Vendored/Views/KeyboardView.swift:621-623` (`longpressKeySize`): `height = max(24, (bounds.height / rows - popupCornerRadius * 2) * 0.6)`.
- `DictusKeyboard/Vendored/Models/Theme.swift:138`: `popupCornerRadius: 12.0`.
- `DictusKeyboard/Vendored/Views/KeyOverlayView.swift:26-53`: content inset 12 on each side, at least the key cell wide; `getOverlayPoints`: bubble height = content + 2 x 12.
- `KeyboardView.swift:388-390`: overlay at least the cell + 24 wide; `:404-410` kept inside the keyboard; `:460`, `:491`, `:550-559`: the preview letter and the accent options are `longpressKeySize().height` tall.

Values: an iPhone row is about 54 pt in portrait and 40 pt in landscape. (54 - 24) x 0.6 = 18 gives the 24 pt floor, and the bubble is 24 + 24 = 48 pt tall, about 63 pt wide over a 39 pt cell on a 393 pt phone. Android rows are 40 to 64 dp, so the same floor applies: 48 dp, as measured above.
