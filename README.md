# Proofs for PR #540 (refs #311, audit row 4)

Emulator dictus_api35 (1080x2280, 440 dpi), filmed with adb shell screenrecord.
Gestures: input swipe 540 1700 540 1590 40 (40 dp flick in 40 ms), then input swipe 540 1800 540 1250 1500 (200 dp slow drag in 1.5 s).

- home-flick-then-drag-before.mp4: develop 7fcccfa5. Flick: nothing. Slow drag: History.
- home-flick-then-drag-after.mp4: PR head 77990759. Flick: History; back; slow drag: History.

History was emptied for the recording (database backed up and restored), so no dictation text shows.
