# PR #568: #567, the space-bar trackpad moves the cursor up and down by rows

Code: branch `feat/567-trackpad-vertical`, head 106aef46 (after the review fixes: one read
per gesture, complete hard lines only, single-line no-op). The first recording, on head
783b265f, is in this branch's history; this one replaces it, same scenario, same result.

`trackpad-up-down.mp4` (13 s, emulator `dictus_api35`, API 35, 1080x2280, debug x86_64 build
of that head). Google Messages with a 6-line draft (« Ligne un du texte » … « Ligne six du
texte »), Dictus as the keyboard, cursor at the end of « Ligne six du texte ».

- 0–2 s: cursor at the end of line six.
- ~2 s: the space bar is held (`input motionevent DOWN` at 572,2070) and the trackpad arms
  after 350 ms: the key labels disappear.
- ~3–7 s: the finger slides up 180 px (3 rows of 20 dp at 440 dpi): the cursor goes to line
  cinq, then quatre, then trois (the field scrolls to show line deux above), each time in about
  the same place along the line.
- ~8–11 s: the finger slides back down 180 px: the cursor goes back to quatre, cinq, six.
- The finger lifts: no space is typed.

Driven by a shell script on the device (`screenrecord`, then `input motionevent` with 10 px
steps every ~0.3 s).
