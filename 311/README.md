# PR #548 proofs: accent strip haptic (#311 audit row 8)

Emulator `dictus_api35` (1080 x 2280), Messages as host, Dictus French AZERTY. Each run holds « e » 0.8 s, slides up onto the strip, across it, and lifts.

- `before.mp4` / `before-vibrations.txt`: develop `b1982d59`. One vibration: the touch-down tick (`constant=3`, KEYBOARD_TAP).
- `after.mp4` / `after-vibrations.txt`: PR head `a804f14b`. The touch-down tick, then `constant=0` (LONG_PRESS, played as HEAVY_CLICK) 403 ms later when the strip opens; nothing during the slide.

The `*-vibrations.txt` files are the Dictus lines of `adb shell dumpsys vibrator_manager` (« Recent vibrations ») after each run.
