# Typing feel against Gboard on the Pixel 4 (#508)

Study only: nothing under `app/`, `ime/`, `core/` or `trie/` changes. All measurements were taken on 2026-12-09 between 16:24 and 16:33 on Pierre's Pixel 4. The traces, captures, per-tap tables and scripts are on the orphan branch `proofs/508` and in `/home/pierre/Dev/dictus-proofs/508/`.

Pierre's report (#508): typing on Dictus feels less responsive and less pleasant than on Gboard on the same phone, with a small delay, autocorrect quality aside. What the measurements say:

- **The letter reaches the field as fast as on Gboard.** From the finger's lift to the letter presented on screen, Dictus takes 16.8 ms (median) and Gboard 17.4 ms. Both keyboards write a letter on the lift, as iOS does.
- **What Dictus shows under the finger comes later.**
  - The key lights 20.4 ms after the touch on Dictus, against 14.2 ms on Gboard (p90 26.7 against 19.3).
  - The preview balloon above the key shows at 32.9 ms on Dictus (p90 39.4). On Gboard it shows with the key highlight (inferred, see Latency).
- **Where Dictus's time goes.**
  - Each letter press opens a new popup window for its preview balloon, then closes it. The frame drawn after the touch takes 24.9 ms of the main thread on Dictus, against 1.6 ms on Gboard. Adding, laying out and removing that window costs about 14 ms of synchronous calls to `system_server` per tap. That is an average over the run, spread over the frame after the touch, the next two frames and the lift (the removal).
  - The lift then holds the main thread 14.0 ms, against 4.1 ms on Gboard. 11.2 ms of it is spent waiting, mostly on synchronous reads of the field's text. Dictus makes about 12 such reads per letter, Gboard none.
  - Over 53 taps, 100 Dictus frames missed the 11.1 ms budget of the 90 Hz screen, for 2157 ms in total. No Gboard frame missed it.
- **Vibration is the same on both keyboards.** Each tap starts a ~20 ms prebaked `CLICK` about 6 ms after the touch.
- **#387's geometry no longer matches Pierre's Gboard.**
  - On #387's emulator, Gboard's keys were shorter than Dictus's. On Pierre's Pixel, Gboard's keys are 140 px tall (50.9 dp) against 134 px (48.7 dp) for Dictus. Its rows are 167 to 168 px apart against 146 px. Its keyboard is 939 px tall against 868 px.
  - Key widths and x positions are within 5 px of Dictus's.
  - So "as tall as Gboard" on this phone means taller rows, not shorter ones.
- **Dead zones.**
  - Since #387, #400 and #401 have made every point of the key grid type the nearest key. The bottom row now reaches the navigation bar (`ime/.../ui/KeyTouchArea.kt:21-30`).
  - Only the strip between the toolbar and the top row still types nothing. #387 measured it at 3.6 dp, and it is unchanged since.

The fix with the largest measured effect is drawing the preview balloon inside the keyboard's own window, as iOS and Gboard do (fix 1 below).

## 1. Latency

### Method

- **Same conditions for both keyboards.**
  - Phone and field: the Pixel 4 (LineageOS, Android 13, 1080 x 2280 px, 440 dpi, 90 Hz), and the body field of a new Google Keep note. Keep discarded the note at the end, once emptied.
  - Same taps: 53 per keyboard, the test words `bonjour merci salut demain` typed twice (46 letters, 7 spaces).
  - Keyboards were switched with `ime set`.
- **Builds and settings.**
  - Dictus: the batch build already installed, `1.5.0-315-g68f36279`. On the tap path it equals develop `dc703da5`: the batch only changes key colours (#498). French AZERTY.
  - Dictus settings: vibration on and key sound on (both defaults, `SettingsViewModel.kt:157`, `DictusImeService.kt:1531`), suggestions on, autocorrect at the French profile's default, swipe typing off.
  - Gboard `18.6.5.1002251336`, French AZERTY, with Pierre's settings. Its settings can't be read from outside. It vibrated on every tap and autocorrect was active (it capitalised one word).
  - System haptic and touch-sound settings were left as found (`haptic_feedback_enabled=1`, `sound_effects_enabled=1`). The only phone setting that changed was "Rester activé", which Pierre turned on himself before the run.
- **Taps.**
  - Each tap is `input swipe x y x y 70`: a 70 ms press at the key's centre, read from a capture of each keyboard.
  - The touchscreen node (`/dev/input/event2`) refuses writes from the shell (SELinux), so the taps go through `InputManager` injection. They skip the touch controller and `InputReader`, which cost the same for both keyboards.
  - Two runs per keyboard: taps about 0.6 s apart (`*1`) and about 0.12 s apart, a fast typing pace (`*_fast`).
- **Clock.** One Perfetto system trace per run (`scripts/trace.cfg`: ftrace with the `input`, `view`, `gfx`, `wm`, `am`, `hal`, `aidl` categories, binder, sched, and SurfaceFlinger's frame timeline). Each interval starts at the injected event's `eventTimeNano`, as delivered to the keyboard (`deliverInputEvent`), converted from MONOTONIC to the trace clock.
- **Endpoints.**
  - Key lit: the present time of the keyboard window's first frame that starts after the touch-down is delivered.
  - Preview balloon: the present time of the popup window's first frame (Dictus only; Gboard has no separate window).
  - Letter shown: the present time of Keep's first frame that starts after `InputConnection#commitText` ends in Keep.
  - Vibration: the vibrator HAL's `Vibrator::perform`.
- **Script.** `scripts/lat.py` writes one row per tap and the medians, in `tables/lat_*.tsv`.

### Results (ms, median / p90)

53 taps per run (46 letters, 7 spaces), except Dictus at 0.12 s: the trace holds 52 of its 53 taps (taps 0 to 51). The balloon row counts letters only (46), since a space has no balloon.

| Step | Gboard, 0.6 s apart | Dictus, 0.6 s apart | Gboard, 0.12 s apart | Dictus, 0.12 s apart |
|---|---:|---:|---:|---:|
| Touch-down → vibration starts | 6.0 / 7.2 | 5.6 / 6.5 | 4.9 / 6.3 | 8.3 / 12.4 |
| Touch-down → key lit | **14.2 / 19.3** | **20.4 / 26.7** | 12.9 / 17.2 | 20.0 / 23.6 |
| Touch-down → preview balloon shown | with the key (inferred) | **32.9 / 39.4** | with the key (inferred) | not used* |
| Lift → `commitText` runs in Keep | 4.5 / 5.2 | 2.7 / 4.5 | 4.0 / 5.3 | 2.4 / 4.7 |
| `commitText` → letter shown | 12.7 / 14.3 | 13.9 / 14.7 | 12.3 / 13.8 | 13.7 / 15.0 |
| **Lift → letter shown** | **17.4 / 19.0** | **16.8 / 17.4** | 16.3 / 18.2 | 16.3 / 17.5 |
| Touch-down → letter shown (70 ms press) | 93.1 / 97.5 | 90.0 / 96.7 | 93.0 / 96.1 | 92.8 / 97.6 |

\* At 0.12 s, `lat.py` takes the first popup frame within 300 ms of each touch, so a space or a tap whose popup frame came late is matched to the next tap's window (for example 148.7 ms on a space). Both the median and the p90 are left out.

Two notes on the table:
- **Spaces show the cost of the balloon.** A space has no preview balloon on Dictus, and it lights in 15.1 ms (median, 7 taps): Gboard's level. Letters, which open a balloon, light in 21.0 ms.
- **Gboard's balloon is inferred.** Gboard shows its balloon from its touch-down handler (`TouchActionBundle.showPopup` in the trace) without any window call. So it is drawn in the keyboard window's next frame, the one measured as "key lit". This is inferred from the trace, not measured on the screen.

### Where the time goes on the keyboard's main thread (ms, median / p90, 0.6 s apart)

| | Gboard | Dictus |
|---|---:|---:|
| Touch-down handler (`deliverInputEvent`) | 3.1 / 3.6 | 2.6 / 2.9 |
| First frame after the touch-down (`Choreographer#doFrame`) | **1.6 / 2.2** | **24.9 / 26.8** |
| Lift handler (`deliverInputEvent`) | **4.1 / 4.7** | **14.0 / 16.2** |
| … of which the thread was waiting, not running | 0.0 / 0.0 | 11.2 / 12.0 |
| Lift handler on a space (autocorrect), 7 taps | 5.3 / 5.6 | 17.1 / 57.3 |
| Frames over 11.1 ms (one frame at 90 Hz), over the 53 taps | 0 | 100 (2157 ms) |
| Synchronous binder calls to `system_server`, total over the 53 taps | 28 ms (vibration) | 796 ms |
| Reads of the field (`getTextBeforeCursor`, `getExtractedText`, `getTextAfterCursor`) seen in Keep | 0 | 401 + 166 + 83 (about 12 per tap) |

Dictus, step by step (develop `dc703da5`), with the measured cost:

1. **Dispatch.** The touch reaches the keyboard about 1.5 to 1.8 ms after its event time, on both keyboards.
2. **Touch-down.** `KeyButton` (`ime/src/main/java/dev/pivisolutions/dictus/ime/ui/KeyButton.kt:451-486`) sets `isPressed` and `previewLabel` (`:474-475`), vibrates (`:478`, `HapticHelper.kt:31-34`, `KEYBOARD_TAP`) and asks for the system key click (`:479`, `KeyboardSoundPlayer.kt:32-35`; on by default, `DictusImeService.kt:1531`, and the system's touch sounds were on). The handler takes 2.6 ms. Of the 29 ms of binder calls made from `AndroidOwner:onTouch` over the run (156 calls, about 3 per tap), most go to the vibration and the key click.
3. **Key animation and preview: the frame after the touch-down, 24.9 ms.**
   - The pressed colour is a plain colour swap with no animation (`KeyButton.kt:96-100`, `:227`).
   - `isPressed` also opens the preview balloon: `showPreviewPopup` (`:193`) composes a Compose `Popup` (`:638-643`).
   - A `Popup` is a new window. Compose recomposes (about 6 to 7 ms, `Recomposer:recompose`), adds the window, then lays it out (`relayoutWindow#first=true`, about 5 ms) and draws it.
   - The lift removes the window (`Compose:onForgotten`).
   - Over the run, synchronous `system_server` calls cost about 14 ms per tap, not all in that frame: the trace shows a layout in each of the next two frames, and the removal after the lift. The calls: 512 ms under `relayoutWindow` (138 calls), 128 ms under `onForgotten`, 105 ms under `onRemembered`.
   - The trace counts 46 popup windows, one per letter.
4. **Lift: 14.0 ms, of which 11.2 ms waiting.**
   - The letter is typed on the lift (`KeyButton.kt:541-573`), through `KeyRow.kt:94`, `KeyboardScreen.kt:189` and `KeyboardScreen.kt:272-276` to `DictusImeService.commitText` (`DictusImeService.kt:1623`, `:1935`).
   - There, `inputConnection.commitText` (`:2019`) goes out first, 2.7 ms after the lift. Then the same handler reads the field synchronously: auto-capitalisation (`:2031`, read at `:2480`) and the French adaptive key (`:2030`, read in `FrenchAdaptiveInput.kt:16`).
   - Keep answers each read on its own main thread, after its `commitText` (5 ms). That wait is the 11.2 ms.
   - Then `onUpdateSelection` (`:842`) reads again (`:853`, `:861` via `:2480`, `:887`) before it asks for suggestions.
   - Gboard makes none of these reads: the trace shows it keeps its own copy of the text (`InputContextChangeTracker.onCommitText`, `onUpdateSelection`).
5. **Autocorrect.** It runs on a space (`DictusImeService.kt:1961-1977`) or a punctuation mark (`:1978`), not on a letter. A space's lift handler takes 17.1 ms median and 57.3 ms at p90 (7 taps), against 5.3 ms for Gboard.
6. **`commitText` to the letter on screen** is Keep's own frame, 13 to 14 ms for both keyboards.

So the measured delay is not in the letter. It is in what the finger sees on the touch-down (key and balloon). There is also a main thread busy for about 40 ms per letter (the 25 ms frame plus the 14 ms lift), which leaves less room for the next touch at speed.

## 2. Geometry on the Pixel

Read on full-resolution captures of each keyboard in the same Keep field (`captures/`, `scripts/geo.py`). A key is a run of pixels that differ from the keyboard's background. The keyboard's top edge is the window's top (`dumpsys window`, Dictus `[0,1412]`) or, for Gboard, where its background starts (y = 1341). Values are in px, with dp in brackets (440 dpi, 2.75 px per dp). The last column is #387's emulator Gboard on the same screen (`dictus_api35`, Gboard 14.2 preload).

| | Gboard, Pixel | Dictus, Pixel | #387 Dictus, emulator | #387 Gboard, emulator |
|---|---:|---:|---:|---:|
| Keyboard, top to the screen bottom | **939 (341.5)** | 868 (315.6) | 870 (316.4) | 822 (298.9) |
| Bar above the keys (top to row 1) | 146 (53.1) | 155 (56.4) | 155** | 121 (44.0) |
| Letter key, width | 94-95 (34.4) | 96-97 (35.1) | 97 (35.3) | 94 (34.2) |
| Letter key, height | **140-141 (50.9)** | 134 (48.7) | 134 (48.7) | 111 (40.4) |
| Gap between two keys | 12-13 (4.4) | 11-12 (4.2) | 11 (4.0) | 12 (4.4) |
| Gap between two rows | 27-28 (9.8) | 12-13 (4.4) | 12 (4.4) | 27 (9.8) |
| Screen edge to the first key | 12 (4.4) | 6 (2.2) | 6 (2.2) | 12 (4.4) |
| Row pitch (top to top) | **167-168 (60.9)** | 146 (53.1) | 146 (53.1) | 138 (50.2) |
| Keys, top of row 1 to bottom of row 4 | 645 (234.5) | 569 (206.9) | 571 (207.6) | 531 (193.1) |
| Space bar, width | 416 (151.3) | 569 (206.9) | 569 (206.9) | 416 (151.3) |
| Below row 4 to the screen bottom | 148 (53.8) | 144 (52.4) | 144 (52.4) | 148 (53.8) |

\*\* #387's table gives 144 for Dictus's bar, but its own totals give 870 - 571 - 144 = 155, the value measured here.

Dictus on the Pixel matches #387 to 2 px. Gboard's widths match #387 exactly, but its heights do not. On Pierre's Pixel, Gboard draws taller keys (+29 px), rows further apart (+30 px) and a keyboard 117 px taller than #387's emulator preload. Gboard has a keyboard height setting; whether Pierre changed it, or Gboard 18.6 changed its default, cannot be read from outside the app.

### Middle row (key centres, px)

Row centre y: Gboard 1724, Dictus 1780 (Gboard's row sits 56 px higher on the screen).

| | q | s | d | f | g | h | j | k | l | m |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| Gboard x | 58.5 | 164.5 | 271 | 378 | 485 | 592 | 699 | 806 | 913 | 1020 |
| Dictus x | 53.5 | 161 | 269 | 377 | 485 | 593 | 701 | 809 | 917 | 1025 |

### Bottom row (drawn spans, px)

Row centre y: Gboard 2060, Dictus 2070.

| Gboard | ?123 | , | emoji | space | . | return |
|---|---|---|---|---|---|---|
| x span (centre) | 12-159 (85.5) | 172-265 (218.5) | 278-371 (324.5) | 384-799 (591.5) | 812-906 (859) | 919-1067 (993) |

| Dictus | 123 | emoji | space | return |
|---|---|---|---|---|
| x span (centre) | 6-135 (70.5) | 147-275 (211) | 287-855 (571) | 867-1073 (970) |

Two more differences in the bottom row. Gboard has `,` and `.` keys there, and Dictus does not. Under its keys, Dictus's navigation bar band is black; Gboard paints it in its own background (`captures/side-by-side.png`).

## 3. What differs under the finger

Gboard is measured, not read: it is not open source. iOS is develop `d32922b9` of `getdictus/dictus-ios`, read with `gh api`; `KV` stands for `DictusKeyboard/Vendored/Views/KeyboardView.swift`. Android is develop `dc703da5`.

| Behaviour | Dictus Android | Gboard (Pixel, measured) | Dictus iOS |
|---|---|---|---|
| Dead zones | None on the key grid since #400 and #401. The bottom row reaches the navigation bar. The strip between the toolbar and the top row types nothing (`KeyTouchArea.kt:21-30`; 3.6 dp measured in #387). | None, from the suggestion strip to the navigation bar (#387). | Touch targets tile the grid; the top and bottom rows reach the grid's edges (`DictusCore/Sources/DictusCore/KeyPlaneGeometry.swift:106`, `:128-132`). Edge touches are pulled 4 pt inside (`KV:1111-1117`). A finger that drifts up to 12 pt past its key keeps it (`DictusCore/Sources/DictusCore/KeyBorderCushion.swift:27`). Android has no such margin (no match for it in `ime/src/main`). |
| Press feedback on the key | Colour swap on touch-down, no animation (`KeyButton.kt:96-100`, `:475`). Lit 20.4 ms after the touch (letters), 15.1 ms (space). | Lit 14.2 ms after the touch. | Colour swap on touch-down (`KV:1008`, `KV:809`, `Vendored/Views/KeyView.swift:41-57`), no animation. Target 16.67 ms (`DictusKeyboard/TouchHandling/KeyTapSignposter.swift:15-18`). |
| Preview balloon | A Compose `Popup`, so a new window for each press (`KeyButton.kt:193`, `:638-643`). Shown 32.9 ms after the touch, removed on the lift. | Shown from the touch-down handler without a new window (`TouchActionBundle.showPopup`). It is in the same frame as the key highlight (inferred). | A `GhostKeyView` subview added on touch-down (`KV:810`, `KV:383-398`), so no window. Removed 0.04 s after the lift (`KV:660`, `KV:795-797`). |
| Vibration | On touch-down, `performHapticFeedback(KEYBOARD_TAP)` (`KeyButton.kt:478`, `HapticHelper.kt:31-34`). Measured: prebaked `CLICK`, usage TOUCH, ~20 ms, 5.6 ms after the touch. | On touch-down. Measured: prebaked `CLICK`, usage TOUCH, ~20 ms, 6.0 ms after the touch. | On touch-down, `UISelectionFeedbackGenerator.selectionChanged()` (`KV:924`, `DictusCore/Sources/DictusCore/HapticFeedback.swift:187`), prepared again after each use. |
| Key sound | On by default (`SettingsViewModel.kt:161-162`, `DictusImeService.kt:1531`; `SettingsViewModel.kt:172` is the dictation sound). The system keyboard click, on touch-down (`KeyButton.kt:479`, `KeyboardSoundPlayer.kt:32-35`). | Not measured (Pierre's setting). | `UIDevice.current.playInputClick()` on touch-down (`DictusKeyboard/KeyboardMetrics.swift:93`). |
| When the letter is typed | On the lift (`KeyButton.kt:541-573`). | On the lift: `commitText` 4.5 ms after it. | On the lift (`Vendored/Models/KeyDefinition.swift:122-133`, `DictusKeyboard/DictusKeyboardBridge.swift:518`). |
| Long-press delay (accents) | 400 ms (`KeyButton.kt:483`). The accent popup's window is created at 472 ms (trace). | Accent popup at 305 ms (trace). | 0.5 s (`KV:627`), allowed movement 10 pt (`KV:621`). |
| Space held (cursor trackpad) | 300 ms (`KeyButton.kt:401`). | Not measured. | 0.35 s (`DictusCore/Sources/DictusCore/TrackpadCursor.swift:38`). |
| Delete on touch-down | Deletes one character at once: 21 ms after the touch (trace, `KeyButton.kt:321`). | Nothing deleted before 408 ms in a 3 s hold (trace). | Deletes on touch-down (`Vendored/Models/KeyDefinition.swift:122-127`). |
| Delete repeat | Starts at 400 ms, then every 100 ms (`BackspacePolicy.kt:14-15`). Measured 433 ms, then every ~107 ms. Whole words from the 11th deletion (`BackspacePolicy.kt:16-24`). | Measured from 408 ms, then every ~53 ms; still single characters after 3 s (49 deletions). | Pause of 0.5 s, then every 0.1 s (`KV:68-69`). Whole words after 20 repeats, every 0.35 s (`KV:673`, `KV:74`). |
| Field reads per letter | About 12 synchronous reads (section 1). | 0. | Suggestions run on a background queue (`DictusKeyboard/TextPrediction/SuggestionState.swift:124-127`). Field reads were not traced. |

## 4. Ranked fixes

Each fix is a separate PR behind a debug switch. Ranking is by measured or expected effect, then by cost. Every fix is checked with the method above (`scripts/`), before and after, on the Pixel.

| # | Fix | Expected effect | Cost and risk |
|---|---|---|---|
| 1 | **Draw the preview balloon inside the keyboard window**, as iOS (`GhostKeyView`) and Gboard do, instead of a `Popup` window per press (`KeyButton.kt:638-643`). The accent popup (`:664`) can follow later. The balloon over the top row then needs room in the window: the toolbar's height is there. | Removes about 14 ms of `system_server` calls and one window per letter. The frame after the touch should drop from 24.9 ms toward Gboard's 1.6 ms. The key should light at about the space's 15 ms instead of 21 ms, with the balloon in the same frame instead of 33 ms. Estimated from the space taps (no balloon) and from the trace, not measured. | Medium. Touches `KeyButton`, `KeyboardView` and the window's touchable region. Risks: the balloon clipped at the top row or at the screen edges, and how it draws over the toolbar. |
| 2 | **No synchronous field reads on the main thread after a letter.** Keep a local copy of the text before the cursor, updated from Dictus's own commits and from `onUpdateSelection`, as Gboard does. Re-read only when the copy is unknown. The readers are `DictusImeService.kt:2030`, `:2031`, `:853`, `:887`. | The lift handler should drop from 14.0 ms toward about 3 ms: 11 ms of main thread freed per letter, and about 12 binder round trips. The letter itself would not come sooner (it already goes out first). Expected gain at speed: fewer late frames between two touches. | High. Auto-capitalisation, the French adaptive key, autocorrect undo and suggestions all rest on these reads. A copy that drifts from the field breaks them. Needs the #382 bench before and after, and the autocorrect tests. |
| 3 | **Re-measure the recomposition after fixes 1 and 2.** `Recomposer:recompose` takes 6 to 7 ms in the frame after the touch and 12 to 15 ms in the frame after the lift (suggestion bar, popup removal). | Unknown until fixes 1 and 2 are in: part of it is the popup. | Low for the measurement. Any fix depends on what is left. |
| 4 | **Row height.** Pierre's suggestion: on this Pixel, Gboard's keys are 6 px taller and its rows 21 px further apart, so matching Gboard means taller rows, about +60 px for the keyboard (`KeyboardSizing.kt`). | Not measured. #387's replay shows that dead zones moved errors, not key size. The effect on errors needs the #382 bench on a profile with these rows. | Low in code. It is a product choice: less of the app is visible. |
| 5 | **Top strip under the toolbar types the top row** (#387 fix 3, still open after #400 and #401). | At most 3 letters on the #382 replay (#387). | Low. The toolbar keeps its touches. |

Not proposed:
- **Changing the vibration.** It is the same effect at the same moment as Gboard's.
- **Changing the long-press and delete timings.** They differ from Gboard's (305 ms; 53 ms repeat with no word mode), and Dictus already follows iOS's model. Moving them is a parity choice, not a latency fix.

## Limits

- **Injected taps, not a finger.** The taps go through `InputManager`, not the touch controller: one finger, a 70 ms press, no movement noise, no overlapping touches. The touch controller's own latency is not in these numbers, and it is the same for both keyboards.
- **One field, one phone, one session.** Keep's body field, on the Pixel 4 at 90 Hz (inferred from ~11 ms frame spacing), between 16:24 and 16:33. Each keyboard was traced once at each pace.
- **Two inferred endpoints.** Gboard's preview balloon is inferred from the trace, not measured on the screen. "Key lit" is the first keyboard frame after the touch, assumed to carry the highlight. For Dictus, the trace shows recomposition in that frame.
- **The fast-pace balloon value is not used.** At 0.12 s apart, a popup frame can be matched to the wrong tap (up to 207 ms), so neither its median nor its p90 is reported.
- **Spaces are few.** Only 7 spaces per run, so the autocorrect timings (space lift handler) are indicative.
- **Gboard's settings are its own** (autocorrect, sound, height) and can't be read from outside the app.
- **The geometry was read on captures.** Touch areas were not measured again (#387's figures are reused, with #400 and #401 read in the code).

## Files

On `proofs/508` (`proofs/508/`) and in `/home/pierre/Dev/dictus-proofs/508/`:

| Path | What |
|---|---|
| `captures/*.png` | Both keyboards in the same field, full resolution and side by side. |
| `traces/*.pftrace.gz` | The six Perfetto traces: 0.6 s, 0.12 s and hold runs, for each keyboard. |
| `tables/lat_*.tsv`, `tables/taps_*.txt` | Per-tap latencies, and each tap's key and start time. |
| `scripts/` | `trace.cfg`, `plan.py` (tap script), `trace_run.sh`, `lat.py` (latency), `binders.py` (binder calls by caller), `hold.py` (long press, delete repeat), `geo.py` (geometry), key positions. |
