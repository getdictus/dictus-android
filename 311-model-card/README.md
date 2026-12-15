# Proofs for PR #543 (refs #311, audit row 6): model card swipe-to-delete

Emulator `dictus_api35` (Android 15, x86_64, 1080 x 2280 at 440 dpi), `app-libre-debug.apk` built with
`-Pdictus.emulatorAbi=true`: `before` from develop's `ModelCard.kt` (7fcccfa5), `after` from the PR head.
Filmed with `adb -s emulator-5580 shell screenrecord`, driven with `adb shell input`, on the « Small Q5 »
card (downloaded, not active; Tiny active). 80 dp = 220 px.

Script, both videos:
1. Slow drag with pauses: 800 -> 700 -> 600 -> 460 px (one `motionevent` move per 20 px), 1 s pause at each
   stop, release at 460 (340 px, past the 220 px action).
2. Tap the card (x 250) to close it.
3. Slow drag of 80 px (29 dp, below half), pause, release.
4. Fast short flick: `input swipe 800 -> 700` (100 px = 36 dp, below half) in 60 ms.
5. Tap the card to close it.

- `before.mp4`: the card trails the finger and keeps moving after each stop, a hard stop at 80 dp, bounces
  on release and on the tap. The flick snaps back, so the closing tap lands on a closed card and **selects**
  Small Q5 (the video ends on « On prépare votre modèle »; Tiny was made active again afterwards).
- `after.mp4`: the card stays under the finger, stretches at a fifth past 80 dp, springs back to the action
  on release; the tap closes it without a bounce; the 29 dp slow drag snaps back; the flick opens; the tap
  closes it; Small Q5 stays not active.
- `before.png`, `after.png`: one frame per second (before) and two per second (after), cropped to the card.
