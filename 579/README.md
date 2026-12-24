# PR #579: the navigation bar under the keyboard takes its colour

Head `91a14bf9f52759d8f3893cbed9b7ea66721d8adc`, before: `develop` `9824ed37`. Emulator debug builds, captured on 2026-12-24 over the composer of Google Messages.

| File | Shows |
| --- | --- |
| `android10-3-buttons.jpg` | 360x640 dp, Android 10: black band before, keyboard colour and dark buttons after |
| `android14-gestures.jpg` | 411x914 dp, Android 14: the same with gestures, both themes, and the recording screen |
| `android15-buttons-zoom.png` | 411x891 dp, Android 15, light theme, bottom of the screen: before above the red line, after below. The hide and switch keyboard buttons were white on near white |
| `android15-gestures.jpg` | The same phone, whole screen, both themes |
| `dictus-voice.jpg` | 411x914 dp, Android 14: the « Dictus Voice » keyboard, both themes |
| `android16-3-buttons.jpg` | 392x916 dp, Android 16: grey scrim before, keyboard colour after |

Measured on the captures of Android 14, 15 and 16, light portrait, dark portrait and dark landscape: row pitch, key height, top of the keyboard's bar and gap below the last row are identical before and after.

iOS: no capture. Code reference: [`KeyboardViewController.swift` L231-241](https://github.com/getdictus/dictus-ios/blob/63e2b59a465488d4d81038853f856031ca890cb4/DictusKeyboard/KeyboardViewController.swift#L231-L241), the keyboard's view is clear.

`dictus-voice.jpg`, Android 14: opened three times per theme before and after, with the same result each time. The strip goes from `#000000` to the keyboard's `#F2F2F7` (light) and `#0A1628` (dark). On the first opening after a boot, Google Messages left a gap under its field, before and after alike.
