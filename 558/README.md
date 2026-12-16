# #558 (issue #552): key vertical margins as iOS, visual only

Emulator `dictus_api35` (Pixel 4 profile, 1080x2280), `assembleLibreDebug -Pdictus.emulatorAbi=true`:

- **Before**: develop `8d35995f` (key margin 2 dp).
- **After**: `fix/552-key-margins` `f1551d6e` (5.5 dp portrait, 4 dp landscape, 5.5 dp on the five-row page).

Host field: the keyboard-bench harness `FieldActivity`. Each board shows a held « e » (`input motionevent DOWN`, 1.3 s, `UP`), recorded with `screenrecord`: the preview bubble frame on the left, the accent strip frame on the right, before on top, after below. 160 dpi with `wm density 160`, then `wm density reset` (440). The number row was turned on with `dictus_prefs.py` (`debug_number_row_visible`, `keyboard_number_row`) and turned off again afterwards.

| Board | Configuration |
|---|---|
| [440-port.png](440-port.png) | 440 dpi, portrait |
| [440-land.png](440-land.png) | 440 dpi, landscape |
| [440-digits.png](440-digits.png) | 440 dpi, portrait, number row on (five-row page) |
| [160-port.png](160-port.png) | 160 dpi, portrait (smallest width 675 dp: the large-screen keyboard, 600 dp wide) |
| [160-land.png](160-land.png) | 160 dpi, landscape |
| [160-digits.png](160-digits.png) | 160 dpi, portrait, number row on |
| [440-port-gap-taps.png](440-port-gap-taps.png) | after, 440 dpi portrait: three taps in the margins, see below |

## Measured on the captures (px, first frame, column through the E key)

| Configuration | Gap between two rows' keys, before → after | Expected after | Key height, before → after | Keyboard + nav bar height, before / after |
|---|---|---|---|---|
| 440 dpi portrait | 13 → 29-32 | 2 × 5.5 dp = 30.25 | 133 → 114 | 870 / 870 |
| 440 dpi portrait, number row | 13-14 → 30-33 | 30.25 | 133 → 114 | 1016 / 1016 |
| 440 dpi landscape | 12 → 22 | 2 × 4 dp = 22 | 98 → 88 | 726 / 726 |
| 160 dpi portrait | 4 → 12 | 2 × 6 px (5.5 dp rounded) | 50 → 42 | 320 / 320 |
| 160 dpi portrait, number row | 4 → 11-12 | 12 | 50 → 42-43 | 374 / 374 |
| 160 dpi landscape | 4 → 8 | 2 × 4 dp = 8 | 50 → 46 | 320 / 320 |

The keyboard's height is the same in every configuration. The preview bubble and the accent strip sit two margins above the key, as #551's rule says (popup bottom = key top − 2 × margin): 11 dp upright, 8 dp turned.

## Gap taps (after, 440 dpi portrait)

On the "after" build the drawn E key ends at y 1689 and the D key starts at y 1721, so the border between the two rows is at y 1705. `adb shell input swipe 269 Y 269 Y 60`, in an empty field:

- y 1697, in the gap's upper half → `E`
- y 1713, in the gap's lower half → `d`
- y 1566, in the top row's margin above the drawn E key → `e`

Field: `Ede` ([440-port-gap-taps.png](440-port-gap-taps.png)). No tap in a margin is lost.

## iOS reference (getdictus/dictus-ios develop `dcfd248`, code only, no iOS screenshot)

- Values: iPhone letter pages draw Apple's key plane, `KeyPlaneGeometry.apple` (`DictusCore/Sources/DictusCore/KeyPlaneGeometry.swift:112-126`). Gap above and below a key = (rowPitch − keyHeight) / 2: (54 − 43) / 2 = **5.5 pt** upright on the 16e to 17 Pro, (56 − 45) / 2 = 5.5 pt on the Pro Max, (54 − 42) / 2 = 6 pt on the SE; (106/3 − 82/3) / 2 = **4 pt** turned (SE: (40 − 32) / 2 = 4). The theme's 5.5 / 3.5 pt (`DictusKeyboard/Vendored/Models/Theme.swift:196-214`) applies where the plane does not: the five-row digit page, a grid too short, iPad (`KeyboardView.swift:1573-1575`).
- Touch: the keycap is inset in its cell (`KeyView.swift:293-297`), the cells tile the grid with no spacing (`KeyboardView.swift:1758-1766`, `1775-1782`), and a touch is resolved by `indexPathForItem(at:)` on the clamped point (`KeyboardView.swift:876-880`, `1224-1225`, `1252-1258`): the cell, margin included.
- Height: unchanged by the plane (`KeyboardView.swift:1577-1579`).

An iOS screenshot is not needed for these values: the cited code gives them.

## Emoji search mini keyboard (review fix, head `be0fd9a8`)

Titus's review of `ea765f47` found that the emoji search's mini keyboard took the grid's new 5.5 dp margin through `KeyButton`, with no touch area past its drawing (`KeyTouchArea.NONE`). Its cells are about 23 dp tall in the picker's 216 dp key area, so the space bar was drawn 12 dp tall instead of 19 dp and the strip in between typed nothing. From `be0fd9a8` the margin is a `KeyButton` parameter that only the grid's `KeyRow` sets; the mini keyboard keeps develop's 2 dp.

Before = `ime/src/main` of develop `756c7b1e`, after = `be0fd9a8`, both `assembleLibreDebug -Pdictus.emulatorAbi=true` on `dictus_api35`, keyboard-bench host field, 😊 then the search icon:

| Board | Configuration |
|---|---|
| [440-emoji-search.png](440-emoji-search.png) | 440 dpi, portrait |
| [160-emoji-search.png](160-emoji-search.png) | 160 dpi, portrait |

Pixel comparison of the mini keyboard region, before vs after: identical at 440 dpi; at 160 dpi the largest difference is 5 grey levels out of 255, with no shift (mean 0.26 at offset 0 against 3.1 at ±1 px). The mini keyboard is drawn as on develop.

`EmojiSearchKeyTouchTest` (taps 8 dp above and below the space bar's centre) fails on `ea765f47` and passes on `be0fd9a8`.
