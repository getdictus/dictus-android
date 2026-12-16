# #560 round 3 proofs (PR #561, review thread on KeyPopupShape.kt:98)

dictus_api35 (x86_64, API 35), 440 dpi, Dictus as keyboard in the Messages compose field, landscape.
Before: `3e4e256c`. After: `043a87d2`. Debug builds with `-Pdictus.emulatorAbi=true`.

- `round3-landscape-y.png`: held « y » (one accent, regular bubble) on the default 2280x1080 screen (829 dp
  wide keyboard) and with `wm size 1080x2970` (1080 dp wide, the review's case), then held « a » (wide strip).
  Before, the tail turned outward along a diagonal and the key's rounded top corners showed beside it
  (visible on the 1080 dp row). After, the tail steps out on a horizontal ledge at the strip's foot and
  rounds into the key's sides, so the whole key sits inside the outline. The « a » strip is unchanged
  except its left side, where the strip passes the key: that side now drops straight too.
  The « Ÿ » before on the 829 dp row is uppercase because shift was on for that capture.
- `raw/<before|after>-<land|wide>-<letter>.png`: screenshots from y = 340 down (keyboard only),
  `input motionevent DOWN`, `screencap` while held, `UP`.
