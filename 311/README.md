# PR #542 evidence (#311, accent strip hit test)

Emulator `dictus_api35` (Android 15, 1080 x 2280, 440 dpi), debug build of `fix/311-accent-strip-hit-test` (dfa43c4f) with `-Pdictus.emulatorAbi=true`, French AZERTY, show touches on, real touchscreen events (`sendevent`).

- `before_off.mp4`: `debug_accent_strip_hit_test` off. One slow slide across the « E » strip and back, lift on « Ê »: the highlight runs ahead of the finger, « Ë » is typed.
- `after_on.mp4`: switch on, same gesture: the highlight follows the finger, « Ê » is typed.
- `before_strip.png`, `after_strip.png`: frames of the slide, keyboard area only.
