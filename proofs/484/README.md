# #432 PR 7 (swipe in Spanish and German): proofs

Emulator dictus_api35, x86_64 debug builds (`-Pdictus.emulatorAbi=true`), 2026-12-05. Order: develop b9117083 (A, the PR's base), the branch ebcb0ec2, develop (B). A first branch build, 8dda03d2, was run too (`*-8dda03d2*`): it read German's capitals table on the main thread (540 ms on the first German lift); ebcb0ec2 reads it off the main thread. The two differ only on the switch-on path.

## Switch off: nothing changes

- `bench/`: keyboard bench fr and en (`tools/keyboard-bench/run.sh --keyboard dictus`), `debug_swipe_typing` and `debug_swipe_trail` off. commits.tsv, texts.tsv and keys.tsv of the branch and of develop B are identical to develop A (`cmp`); taps.tsv identical without its timing columns (`cut -f1-7,10`). `latency.md`: down→text, up→text and down→up medians and p95.
- tools/keyboard-bench has no Spanish or German sentences. Instead, on the es (QWERTY) and de (QWERTZ) keyboards, key by key (`input swipe x y x y 60`) in a fresh field: `hola que tal gracias amigo manana ` and `ich bin in der strasse das haus ist gut `. Every build types `Hola que tal gracias amigo mañana` and `Ich bin in der straße das haus ist gut`; the screens below the status bar are pixel-identical to develop A's (`android/*-typed.png`, `typed-es-de-develop-vs-branch.png`).
- `logs/*-off.txt`: Dictus's keyboard log over each whole run (bench fr and en, then the es and de sentences): `Swipe typing: off` at each start, and no `Swipe decoder model loaded` or `German capitals` line on any build. On the branch those two lines are the only places es.hextm, de.hextm and de.capitals are opened (`SwipeTyping.decoder` and `SwipeTyping.readCapitals`, reached only through a stroke, which needs the switch on); the spatial autocorrect reads fr and en only (`SpatialAutocorrect.MODEL_LANGUAGES`).

## Switch on

`swipe-es-de-on-and-off.png` (from `android/branch-on-*` and `android/branch-off-*`), `logs/branch-on.txt`:

- Spanish, QWERTY with no ñ key: m-a-n-a-n-a gives `Mañana`, then a-n-o gives `año` (ñ swiped through n). Log: `Swipe decoder model loaded: es` on the first swipe.
- German, QWERTZ: `in der ` tapped, then s-t-r-a-s-e gives `Straße` (ß through s, the noun's capital from `de.capitals`; the same word tapped stays `straße`), then h-a-u-s gives `Haus`. Log: `Swipe decoder model loaded: de`, then `German capitals: loaded in 642 ms` on a background thread (thread id ≠ main), no `waited` line: the table was ready before the lift.
- Switch off, same drags: `M` and `S`, the first letter only, as on develop.

## APK size

`apk-sizes.txt`, `apk-entries-*.txt`: the x86_64 debug APK grows by 7,440,130 bytes (7.4 MB): es.hextm 3,599,993 and de.hextm 3,599,995 stored uncompressed (memory-mapped, as en and fr), de.capitals 738,275 deflated to 223,384, and about 15 KB of code. The assets are the same in every build type.

## JVM swipe bench

`swipe-bench/report.md` and one TSV per language and style: en, fr, es and de, four finger styles. Every first-word and top-4 figure and every word count matches iOS's README (getdictus/dictus-ios 48acfa2c, tools/swipe-bench/README.md) to the tenth.

## Refresh on 5c9d9867 (develop merged in), 2026-12-15

Same switch-on check on the new head: x86_64 debug build (`-Pdictus.emulatorAbi=true`), dictus_api35, `debug_swipe_typing` and `debug_swipe_trail` on, keyboard bench `FieldActivity` as the field. Video: `swipe-es-de-on-5c9d9867.mp4` (Spanish part, then German part).

- Spanish, QWERTY: m-a-n-a-n-a gives `Mañana`, then a-n-o gives `año` (ñ through n).
- German, QWERTZ: `in der ` tapped, then s-t-r-a-s-e gives `Straße` (ß through s, the noun's capital), then h-a-u-s gives `Haus`. Field: `In der Straße Haus`.
- `logs/branch-5c9d9867-on.txt`: `Swipe decoder model loaded: es` / `de`, then `German capitals: loaded in 1130 ms` on a worker thread (thread id ≠ the main thread's), no `waited` line. A first German take dropped the tapped `d` (`In er`, taps 60 ms apart); the retake with 0.4 s between taps is the one filmed, and both read `Straße` and `Haus`.

## Coverage at 06700b05e805c94e716ccba8bf436297d13b1406 (20 December)

No new device run. The captures and logs above are historical emulator evidence.
The 5c9d986760f4267cc4da0fd30bc476056ad317b1 video covers **on only**.
The on/off comparison is from ebcb0ec2caf81f15f6ba055a14d9272afc831c27.
The spatial assets match both builds byte for byte. The video predates the
language-at-touch-down fix in 83a3ef55 (covered by GermanCapitalsTest) and
later IME changes. Commit 06700b05 only relocates the swipe description and
Hex attribution. None of these recordings establishes Pixel timing or feel.

### Reserved test checklist (pending)

- [ ] Use a debug build and a field with suggestions. Check which switch controls
  swipe typing. With debug_swipe_setting_visible off, use debug_swipe_typing.
- [ ] ES on, QWERTY. Swipe m-a-n-a-n-a then a-n-o. Expect Mañana and año.
- [ ] DE on, QWERTZ. Tap in der and a space, then swipe s-t-r-a-s-e and h-a-u-s.
  Expect Straße and Haus capitalised mid-sentence. Check the first German lift.
- [ ] Off, repeat the first drag in each empty field. Expect M and S only.
  Check ordinary taps and accents. Restore the original settings.
