# Proofs for #576 (closes #557): key plane gaps as iOS

PR head: `5267987391212569ffae8771f02458f60dad9d9d`. The installed APK was built from the same main sources as `7b3b8a51`; the commit after it only changes docs.

Boards show each keyboard at the same scale. The red marks on the right are the gaps above, between and below the rows, in dp (pt on iOS), and the grey figure is the key height.

| File | What it shows |
| --- | --- |
| [standard-portrait.png](standard-portrait.png) | iPhone 17, Android before, Android with this PR |
| [standard-landscape.png](standard-landscape.png) | the same, turned |
| [small-portrait.png](small-portrait.png) | iPhone SE, Android 360 dp wide with this PR |
| [small-landscape.png](small-landscape.png) | the same, turned |
| [standard-123.png](standard-123.png) | the `123` page with this PR, both orientations: the same gaps as the letters |
| [number-row-on.png](number-row-on.png) | the debug number row on: letters keep the even grid, `123` sits at the bottom |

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

## Method

- **Android after**: emulator `dictus_api35`, 1080 x 2280 at 440 dpi (393 dp wide, Pixel 4 size). Small profile: `wm size 1080x1920` and `wm density 480` (360 x 640 dp). Captures by `screencap`, measured in pixels by counting the background runs between keys, then divided by the density.
- **Android before**: the « after » half of [`440-port.png` and `440-land.png` from `proofs/558`](https://github.com/getdictus/dictus-android/tree/proofs/558/558), the PR that set develop's current even gaps. The « e » key is held in it. There is no « before » for the small profile.
- **iOS**: simulator captures of Dictus from `getdictus/dictus-ios`, branch `study/disposition-apple-captures` at `bb565549`, `docs/study-captures/*-dictus-apres.png`. They measure as the table in `KeyPlaneGeometry.swift` on iOS develop `63e2b59a` says.

Not covered: the 411 dp class (Pro Max values) has unit tests, no capture. No real phone was used.
