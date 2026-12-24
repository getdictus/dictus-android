# Proofs for #576 (closes #557): key plane gaps as iOS

PR head: `c6db228ea2b2515199ff3d425241e79fcac2d3af`. It holds the review fix `a4823d1e`, a merge of develop, a stricter `KeyTouchAreaRtlTest`, and the px remainder of the even grid's rows put above the first row (at most a few px, number row and tablets only).

The gap captures were taken on `52679873`. The review fix `a4823d1e` only changes which side a key's touch area grows to in right-to-left; nothing is drawn differently, so they still hold. The right-to-left captures show both builds.

Boards show each keyboard at the same scale. The red marks on the right are the gaps above, between and below the rows, in dp (pt on iOS), and the grey figure is the key height.

| File | What it shows |
| --- | --- |
| [standard-portrait.png](standard-portrait.png) | iPhone 17, Android before, Android with this PR |
| [standard-landscape.png](standard-landscape.png) | the same, turned |
| [small-portrait.png](small-portrait.png) | iPhone SE, Android 360 dp wide with this PR |
| [small-landscape.png](small-landscape.png) | the same, turned |
| [standard-123.png](standard-123.png) | the `123` page with this PR, both orientations: the same gaps as the letters |
| [number-row-on.png](number-row-on.png) | the debug number row on: letters keep the even grid, `123` sits at the bottom |
| [rtl-landscape-taps.png](rtl-landscape-taps.png) | review fix: the same 8 taps before and after, system in Arabic, small phone turned |

## Measured gaps

| Capture | Grid height | Above row 1 | Between rows | Below row 4 | Key height | Sides | Between keys |
| --- | --- | --- | --- | --- | --- | --- | --- |
| iPhone 17, portrait | 216 | 8 | 11.3 / 11 / 11 | 2.7 | 43 | 6.7 | 5.7 to 6 |
| Android before, 393 dp, portrait | 216.4 | 7.6 | 10.9 / 10.9 / 10.2 | 7.6 | 42.2 | 2.2 | 4 |
| **Android, 393 dp, portrait** | 216.4 | 8 | 11.3 / 11.3 / 11.3 | 2.9 | 42.9 | 6.5 | 6.2 |
| iPhone 17, landscape | 175 | 37.7 | 8 | 4 | 27.3 | 3.7 | 5.7 to 6 |
| Android before, landscape | 164 | 6.2 | 8 | 6.2 | 32 | 2.2 | 4 |
| **Android, landscape** | 164 | 26.9 | 8 | 4 | 27.3 | 4 | 6.2 |
| iPhone SE, portrait | 216 | 8 | 12 | 4 | 42 | 6.5 | 5.5 to 6 |
| **Android, 360 dp, portrait** | 198.3 | 7.7 | 12 | 4 | 37.7 | 6.7 | 6 |
| iPhone SE, landscape | 175 | 19 | 8 | 4 | 32 | 72 | 5.5 to 6 |
| **Android, 360 dp, landscape** | 164 | 8 | 8 | 4 | 32 | 72 | 6 |

The grid keeps the height it has on develop. It is shorter than iOS's when turned (164 dp instead of 175 pt) and on a small phone upright. Turned, the missing height comes out of the gap above row 1; upright, out of the keys.

## Taps in the gaps (393 dp, portrait)

60 ms presses at x 275, in the letters page. Drawn keys of row 1 end at y 1693, those of row 2 start at y 1724.

| Press at | Where | Typed |
| --- | --- | --- |
| y 1700 | upper half of the gap | `E` |
| y 1716 | lower half of the gap | `d` |
| y 1557 | strip above row 1 | `e` |

## Right-to-left touch areas (review of `52679873`)

Emulator `dictus_api35`, 640 x 360 dp landscape (`wm size 1080x1920`, `wm density 480`), system language Arabic (`ar-EG`), French AZERTY. The rows are mirrored. Same taps on both builds, 60 ms, y 516 px. Each APK's sha256 was checked on the device before the taps.

| Tap at x | Where | Before `52679873` | After `a4823d1e` |
| --- | --- | --- | --- |
| 6 | left edge of the screen | nothing | `p` |
| 180 | left strip, near `p` | nothing | `p` |
| 372 | left end of `o` | `p` | `o` |
| 434 | middle of `o` | `p` | `o` |
| 540 | left part of `i` | `p` | `i` |
| 1740 | right strip, near `a` | nothing | `a` |
| 1914 | right edge of the screen | nothing | `a` |
| 1488 | middle of `z` | `z` | `z` |

`KeyTouchAreaRtlTest` runs the same check in unit tests, in both directions, on all ten keys.

## Page heights with the number row (review of `52679873`)

Not a visible defect: 384 x 800 dp at 2x with the number row on, `KeyboardScreen` renders 630 px (104 toolbar + 526 grid) on letters, `123`, `#+=` and the emoji picker. At `a4823d1e` the five letter rows added up to 528 px, but `KeyboardScreen` gives the grid a fixed height; with that height removed as an experiment, the letters page alone went to 632 px and the new test failed. The rows now add up to the grid's 526 px themselves (`KeyPlaneTest`, « the even grid's cells tile the grid to the px too »). Test: `KeyboardHeightTest`, « with the number row every page has the same height to the px ».

## Method

- **Android after**: emulator `dictus_api35`, 1080 x 2280 at 440 dpi (393 dp wide, Pixel 4 size). Small profile: `wm size 1080x1920` and `wm density 480` (360 x 640 dp). Captures by `screencap`, measured in pixels by counting the background runs between keys, then divided by the density.
- **Android before**: the « after » half of [`440-port.png` and `440-land.png` from `proofs/558`](https://github.com/getdictus/dictus-android/tree/proofs/558/558), the PR that set develop's current even gaps. The « e » key is held in it. There is no « before » for the small profile.
- **iOS**: simulator captures of Dictus from `getdictus/dictus-ios`, branch `study/disposition-apple-captures` at `bb565549`, `docs/study-captures/*-dictus-apres.png`. They measure as the table in `KeyPlaneGeometry.swift` on iOS develop `63e2b59a` says.

Not covered: the 411 dp class (Pro Max values) has unit tests, no capture. No real phone was used.
