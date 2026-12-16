# #547: space-bar trackpad cost per move, before / after (PR #555)

Pixel 4 (Android 13), 2026-12-16. Measurement only: the timing log below was never pushed.

## APK heads

| Run | Source | versionName on the Pixel |
|---|---|---|
| Installed before the session | develop | `1.5.0-398-g0c735c21` |
| Before | develop `0faf3972` + temporary timing log | `1.5.0-405-g0faf3972-dirty` |
| After | PR head `edc5d903` + temporary timing log | `1.5.0-406-gedc5d903-dirty` |
| Left on the Pixel | origin/develop `0faf3972`, no log | `1.5.0-405-g0faf3972` |

The PR's later commit `94353596` changes a comment only. Flavor: `libre` debug, the one installed.

## Method

- Field: the Dictus feedback form's message field (Réglages → Envoyer un retour). It is a Compose `OutlinedTextField` in Dictus's own process. Dummy text only: 500-char chunks of « lorem ipsum… » through `adb -s $S shell input text`. Some injected characters are dropped, more as the field grows, so the lengths below are the ones the log read: before 2,769 then 24,743 chars, after 2,778 then 24,710.
- Timing log (temporary, lengths and microseconds only, never the text): around the read (`getExtractedText` before; the bounded or full read after), around `BreakIterator`, around `setSelection`, around the whole `moveCursorBy` / `moveBy` call ("move"), and around the whole `onMoveCursor` handler.
- Drags: `adb -s $S shell input swipe <x1> 2070 <x2> 2070 3000` on the space bar (1080×2280 screen). A prep drag 820 → 320, then drag 1: 320 → 820, drag 2: 820 → 320, drag 3: 320 → 820. 500 px is about 22 steps of 8 dp; the first 300 ms of travel happen before the trackpad arms. Space-bar touches arrive one per frame, so one move per frame at most.
- Controls: a hold without moving (570 → 570, 3 s) and a move under one step (570 → 585, 3 s). Both arm the trackpad and move nothing.
- Frames: `dumpsys gfxinfo dev.pivisolutions.dictus reset` before each gesture, then `Total frames rendered`, `Janky frames` and `Number Slow UI thread` after it. The field shares the keyboard's process, so these counts include the field's own frames.
- Moves at a real end of the text (the last step of drags 1 and 3 after the fix) go through the DPAD fallback in both builds and are not in the timings.

## Step 1: what grows with the length (develop)

| Part of one move, p50 over 3 drags | 2,769 chars | 24,743 chars |
|---|---|---|
| `getExtractedText` (whole text) | 0.22 ms | 0.41 ms: grows |
| `BreakIterator.setText` + steps | 0.14 ms | 0.12 ms: flat |
| `setSelection` | 1.77 ms | 3.21 ms: grows the most |
| Whole move | 2.20 ms | 3.73 ms |

`setSelection` is the field's work. With the field in Dictus's process it runs synchronously inside the keyboard's call. A field in another app gets it as a one-way call and does that work on its own thread. That case was not measured: the rules forbid typing in another app.

## Per drag

| Build | Field | Drag | Moves (bounded) | Read p50 | BreakIterator p50 | setSelection p50 | Move p50 / p90 / max (ms) | Frames | Janky | Slow UI thread |
|---|---|---|---|---|---|---|---|---|---|---|
| before | 2,769 | 1 | 20 (0) | 0.23 | 0.13 | 1.80 | 2.24 / 2.39 / 2.43 | 98 | 39 (40 %) | 39 |
| before | 2,769 | 2 | 20 (0) | 0.22 | 0.14 | 1.76 | 2.20 / 2.34 / 2.43 | 101 | 37 (37 %) | 37 |
| before | 2,769 | 3 | 20 (0) | 0.19 | 0.14 | 1.77 | 2.10 / 2.29 / 2.37 | 98 | 41 (42 %) | 41 |
| before | 24,743 | 1 | 20 (0) | 0.43 | 0.12 | 3.24 | 3.79 / 4.12 / 4.29 | 101 | 79 (78 %) | 79 |
| before | 24,743 | 2 | 20 (0) | 0.40 | 0.12 | 3.23 | 3.72 / 4.16 / 4.96 | 100 | 80 (80 %) | 80 |
| before | 24,743 | 3 | 20 (0) | 0.40 | 0.11 | 3.20 | 3.67 / 4.14 / 4.52 | 101 | 78 (77 %) | 78 |
| after | 2,778 | 1 | 19 (19) | 0.25 | 0.14 | 1.78 | 2.19 / 2.28 / 2.40 | 101 | 37 (37 %) | 37 |
| after | 2,778 | 2 | 20 (19) | 0.25 | 0.16 | 1.78 | 2.28 / 2.34 / 2.35 | 101 | 38 (38 %) | 38 |
| after | 2,778 | 3 | 19 (19) | 0.25 | 0.14 | 1.75 | 2.16 / 2.39 / 2.43 | 100 | 37 (37 %) | 37 |
| after | 24,710 | 1 | 19 (19) | 0.17 | 0.12 | 3.20 | 3.52 / 3.82 / 4.09 | 100 | 77 (77 %) | 77 |
| after | 24,710 | 2 | 20 (19) | 0.19 | 0.14 | 3.06 | 3.35 / 3.83 / 3.96 | 99 | 78 (79 %) | 78 |
| after | 24,710 | 3 | 19 (19) | 0.17 | 0.12 | 3.18 | 3.51 / 3.93 / 4.09 | 100 | 77 (77 %) | 77 |

After the fix, the only full read is the first move of drag 2 (the previous drag ended at the end of the text through the DPAD fallback, which drops the known cursor).

## Pooled over the 3 drags

| Field | Build | Read p50 / p90 / max | setSelection p50 | Move p50 / p90 / max (ms) |
|---|---|---|---|---|
| ~2.8k | before | 0.22 / 0.24 / 0.30 | 1.77 | 2.20 / 2.35 / 2.43 |
| ~2.8k | after | 0.25 / 0.27 / 0.34 | 1.78 | 2.18 / 2.35 / 2.43 |
| ~24.7k | before | 0.41 / 0.46 / 1.20 | 3.21 | 3.73 / 4.14 / 4.96 |
| ~24.7k | after | 0.17 / 0.21 / 0.29 | 3.14 | 3.44 / 3.90 / 4.09 |

## Controls (no move)

| Build | Field | Control | Frames | Janky | Slow UI thread |
|---|---|---|---|---|---|
| before | 2,769 | hold, no move | 31 | 3 (10 %) | 3 |
| before | 2,769 | move under one step | 31 | 3 (10 %) | 3 |
| before | 24,743 | hold, no move | 32 | 9 (28 %) | 9 |
| before | 24,743 | move under one step | 29 | 12 (41 %) | 12 |
| after | 2,778 | hold, no move | 31 | 2 (6 %) | 2 |
| after | 2,778 | move under one step | 31 | 4 (13 %) | 4 |
| after | 24,710 | hold, no move | 32 | 9 (28 %) | 9 |
| after | 24,710 | move under one step | 30 | 13 (43 %) | 13 |

## Verdict

- The keyboard's read no longer depends on the field's length: 0.41 → 0.17 ms p50 at ~25k chars.
- Target "every move under 2 ms at 25k": **not met** (3.44 ms p50). Janky share: **unchanged** (~78 %, controls 28-43 %). Both come from `setSelection` in a field that shares the keyboard's process.

## Video

[drag-25k.mp4](https://github.com/getdictus/dictus-android/blob/proofs/555/547/drag-25k.mp4): after build, one drag (320 → 820, 3 s) in the same 24,710-char field. The cursor was first put on the first line by a tap, so it is visible: at the end of the text the field does not scroll to it. The log for that drag: 1 full read (the tap moved the selection), then 19 bounded reads.
