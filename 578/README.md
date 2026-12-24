# PR #578: the model wait screen scrolls and its lines are whole

Before: `develop` `9824ed37`. After: emulator debug builds of the PR, captured on 2026-12-24 in the onboarding, with a real download of Base, then with a real failure (Wi-Fi and mobile data off).

| File | Shows | After build |
| --- | --- | --- |
| `small-phone-failure-landscape.jpg` | 360x640 dp, Android 10, landscape, failed download: swiping did nothing before; « Réessayer » is reached after | `a2a54568` |
| `small-phone-download.jpg` | Portrait, download: two lines cut with « … » before, whole after | `a2a54568` |
| `small-phone-failure.jpg` | Portrait, failed download: « Réessayer » stays at the same place | `a2a54568` |
| `large-font.jpg` | 341x740 dp, Android 11, font size 1.3: the lines that cannot fit wrap at their full size, the failure title is whole | `2093af92` (head) |

The head `2093af92aeee197a39bdd7f8ccfd78a72482bceb` differs from `a2a54568` only for a line that still does not fit once shrunk, which does not happen on the 360x640 dp phone at the default font size.

iOS: no capture. Code references: [`ModelLoadingOverlay.swift` L144-224](https://github.com/getdictus/dictus-ios/blob/63e2b59a465488d4d81038853f856031ca890cb4/DictusApp/Views/ModelLoadingOverlay.swift#L144-L224) for the layout, L395-403 for the lines that shrink (`minimumScaleFactor` 0.8 and 0.75).
