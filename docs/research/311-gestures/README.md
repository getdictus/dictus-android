# Gestures audit (#311)

An audit of every surface the user drags, swipes, holds or flings in Dictus Android, against
the `gestures` skill, with `improve-animations` for the method (recon, frequency map, vetting
each finding at its file and line). Audit only: no app code changes here. Each proposed fix
becomes its own issue after review (see [Proposed issues](#proposed-issues-to-decide)).

- **Code**: `develop` at `09f2042` (Merge pull request #533).
- **Skills**: [emilkowalski/skills](https://github.com/emilkowalski/skills) at commit
  `cdc447ac47ade70daa931b5134a56f9ba0b26e95`, installed 2026-11-30 (`~/.agents/.skill-lock.json`).
  `gestures/SKILL.md` sha256 `a5eed4d3…c5ed9f`, `improve-animations/SKILL.md` sha256 `632be90e…f6c6f6`.
- **Device**: emulator `dictus_api35` (Android 15, x86_64, 1080 x 2280 at 440 dpi, the Pixel 4
  screen, gesture navigation), `app-libre-debug.apk` built from that commit with
  `-Pdictus.emulatorAbi=true`. Driven with `adb shell input` (`swipe`, `motionevent`), filmed
  with `screenrecord`.
- **Evidence**: on the orphan branch
  [`proofs/535`](https://github.com/getdictus/dictus-android/tree/proofs/535/311). No image or
  video is in this PR.

## The skill, translated to Compose

The skill is written for the web (React, Motion, Vaul, CSS). The principles carry over; the
recipes do not. This is the reading used for every row below.

| Skill rule (web) | Compose / Android reading |
|---|---|
| Track 1:1 with a `useMotionValue`, never a spring | The drag offset is a plain value (`mutableFloatStateOf`, `Animatable.snapTo`, `AnchoredDraggableState`), read in a layout or draw lambda (`Modifier.offset { }`, `graphicsLayer { }`). Never `animate*AsState(target = dragOffset)`: that is a spring on the finger. |
| No React state per move event | No recomposition per move: read the drag value in the layout/draw phase, not in the composable body. |
| Rubber-band past an edge (`dragElastic ≈ 0.2`) | Past a bound, move by a fraction of the overshoot (or let `overscroll` do it), instead of `coerceIn`. |
| Release: spring seeded with the gesture velocity | `Animatable.animateTo(target, spring(...), initialVelocity = v)`, or `AnchoredDraggableState`'s fling; velocity from `VelocityTracker`, `onDragStopped`, `onPreFling`. |
| Dismiss on distance **or** velocity | `positionalThreshold` and `velocityThreshold` (anchoredDraggable), or both checks by hand on release. |
| Bounce only at the end of a drag; fast snap-back | `dampingRatio` 1 (no bounce) for programmatic moves, 0.8-0.9 at most after a drag; `StiffnessMedium` or stiffer for a snap-back, never `StiffnessLow`. |
| Never a keyframe on anything a gesture can touch | A `tween` restarts without the current velocity: springs for anything a gesture (including system back) can interrupt. |
| Linked values derive from drag progress | Derive from the gesture state (`pagerState.currentPageOffsetFraction`, the drag offset), not from a second animation. |
| Use the library for drawers (Base UI, Vaul) | Material 3 `ModalBottomSheet`, `SwipeToDismissBox`, `HorizontalPager`, foundation `anchoredDraggable`, predictive back. |
| Hold gestures: linear progress, fast cancel | On Android the hold's end is marked by a haptic (`LONG_PRESS`) and a visual change; no progress bar for a 300-400 ms hold. |
| `touch-action`, hover gating | Nested scroll and pointer consumption; no hover on touch. |
| `prefers-reduced-motion` | The system animator scale (« Supprimer les animations »): Compose scales `tween` and `spring` by it. |

## Findings, ordered by user impact

Frequency drives the order: the keyboard is touched hundreds of times a day, History and the
system back gesture daily, the Models screen and onboarding rarely.

| # | Gesture | Code | What it does today | Rule broken | Severity | Proposed fix | Evidence |
|---|---|---|---|---|---|---|---|
| 1 | Long-press accent strip, slide to pick (`typing.accents`) | `ime/.../ui/KeyButton.kt:207-228`, `:282-291`, `:521-535`, `:684-692` | The highlighted accent is not the one under the finger. Measured: the hit test reads cells about **80 px** wide while the strip draws them **121 px** (44 dp). One slide across the « e » strip (cells from x = 18 px, 121 px each): finger at x = 220 (over « è ») picks « ê », 300 (over « ê ») picks « ë », 380 (over « ë ») picks « ę », 460 (over « ë ») picks « ē », 540 (over « ę ») picks nothing, and lifting there types the plain « e ». | Track phase: the target follows the finger 1:1. | **High** | Hit-test against the strip as laid out: record the popup row's window rect (`onGloballyPositioned` on the `AccentPopup` row) and map the pointer, in window coordinates, to `(x - left) / cellWidth`, instead of the parallel geometry in `resolveAccentIndex`. The cause of the 0.65 ratio is not pinned in this audit: confirm on the Pixel 4 first. Add a Compose UI test that slides to each cell. | [accent-strip-offset.png](https://github.com/getdictus/dictus-android/blob/proofs/535/311/accent-strip-offset.png) (red line = finger), [accent-strip-past-end.png](https://github.com/getdictus/dictus-android/blob/proofs/535/311/accent-strip-past-end.png) |
| 2 | Quick horizontal drag on the space bar (`typing.trackpad`) | `ime/.../ui/KeyButton.kt:403-415`, `:436-452` | The trackpad arms only after a 300 ms hold. A drag that starts sooner moves nothing (`motion.start` takes the position at arming, earlier travel is dropped) and, lifted on the key, types a space. Measured: « bonjour », a 300 px drag in 150 ms, then « X » gives « bonjour X… », the cursor did not move. | Intent read from distance or velocity, not from time only: a deliberate drag is ignored. | Medium | Decide first (iOS parity): arm the trackpad when the finger travels one key width horizontally before 300 ms, as Gboard does, and never type a space for a touch that armed it. The hold path stays. | [space-quick-drag.png](https://github.com/getdictus/dictus-android/blob/proofs/535/311/space-quick-drag.png) (top: after the quick drag and « X »; bottom: after a held drag and « Y », cursor moved to the start) |
| 3 | System back swipe in the app | `app/src/main/AndroidManifest.xml:14` (no `android:enableOnBackInvokedCallback`), `app/.../navigation/AppNavHost.kt:431-434`, `history/HistoryScreen.kt:242`, `ui/onboarding/OnboardingShell.kt:153` | On Android 13-15 the back swipe shows only the system chevron: the screen does not move until the finger lifts, then the pop transition plays. Navigation 2.8.9 and activity 1.9.3 can drive the NavHost pop transitions from the swipe once the app opts in. | Track phase: the screen being dismissed follows the finger; the gesture can be caught and cancelled. | Medium | Opt in with `android:enableOnBackInvokedCallback="true"`, check every `BackHandler` still fires (`HistoryScreen`, `OnboardingShell`, the IME is not concerned), and let the NavHost seek `screenPopExit`/`screenPopEnter`. Android 16 with `targetSdk 36` may already have it on by default: verify on `dictus_api36`. | [back-swipe-no-preview.png](https://github.com/getdictus/dictus-android/blob/proofs/535/311/back-swipe-no-preview.png) (left: finger 380 px in, History has not moved) |
| 4 | Swipe up on Home to open History (`history.home-entry`) | `app/.../home/HomeScreen.kt:121-124`, `:324-341` | Nothing moves while the finger drags. On release, History opens only if the drag went past 120 dp; velocity is never read. A fast 109 dp flick does nothing. The sheet then slides in with `ScreenSpring` from zero velocity. | Dismiss/commit on distance **or** velocity; the release spring starts at the finger's velocity. | Medium | In `onPreFling`, open when `upwardDrag > 120 dp` **or** (`upwardDrag > 24 dp` and `available.y < -1000 dp/s`). Larger option for the same issue: make the History sheet follow the finger and finish with the release velocity. | [home-flick-then-drag.mp4](https://github.com/getdictus/dictus-android/blob/proofs/535/311/home-flick-then-drag.mp4), [contact sheet](https://github.com/getdictus/dictus-android/blob/proofs/535/311/home-flick-then-drag.png) (flick: nothing; 200 dp drag: Home still until release) |
| 5 | Pull down on History to close it (`history.list`) | `app/.../history/HistoryScreen.kt:157-193` (list), `:195-220` (empty, loading, error states) | The list does not move with the pull. At 96 dp, while the finger is still down, `onBack()` fires and the sheet slides away on its own. A fast flick shorter than 96 dp is ignored (`onPostFling` only resets; from the code). | Track and release phases mixed: the decision is taken mid-drag; velocity ignored. Spatial consistency is right: it entered from the bottom and leaves downward. | Medium | Decide on release (`onPreFling` / `onDragStopped`) on distance **or** velocity. Better: translate the screen with the pull (`graphicsLayer { translationY = pull }`) and finish with a spring seeded by the release velocity, or with predictive back's progress (row 3). | [history-pull-to-close.mp4](https://github.com/getdictus/dictus-android/blob/proofs/535/311/history-pull-to-close.mp4), [contact sheet](https://github.com/getdictus/dictus-android/blob/proofs/535/311/history-pull-to-close.png) |
| 6 | Swipe a model card left to reveal Delete (`models.delete`) | `app/.../ui/models/ModelCard.kt:136-143`, `:163-168`, `:181`, `:194-226` | The drag writes `offsetX`; the card draws `animateFloatAsState(offsetX, spring(MediumBouncy, StiffnessLow))`, so it trails the finger: one 160 px jump of the finger kept the card moving for about 1.4 s, overshooting. Hard stop at 80 dp (`coerceIn`). Release snaps on distance only (half of 80 dp): a fast 100 px flick snaps back. Every settle bounces, including the tap that closes it and the Delete tap. Each move recomposes the card. | 1:1 tracking; no state per move; rubber-band; distance **or** velocity; bounce only after a drag; fast snap-back. | Medium | `anchoredDraggable` with anchors `{0, -80 dp}`, `positionalThreshold` 50 %, `velocityThreshold` ≈ 125 dp/s, settle `spring(dampingRatio = 0.85f, stiffness = StiffnessMedium)`, offset read in `Modifier.offset { }`; 0.2 resistance past -80 dp; tap-to-close and Delete use `animateTo` with `dampingRatio = 1f`. | [model-card-trails-finger.png](https://github.com/getdictus/dictus-android/blob/proofs/535/311/model-card-trails-finger.png) and [.mp4](https://github.com/getdictus/dictus-android/blob/proofs/535/311/model-card-trails-finger.mp4); [model-card-clamp-bounce-flick.png](https://github.com/getdictus/dictus-android/blob/proofs/535/311/model-card-clamp-bounce-flick.png) and [.mp4](https://github.com/getdictus/dictus-android/blob/proofs/535/311/model-card-clamp-bounce-flick.mp4) |
| 7 | Space-bar trackpad, per step (`typing.trackpad`) | `ime/.../DictusImeService.kt:1880-1886`, `ime/.../input/TrackpadCursor.kt:51-76`, `ime/.../ui/KeyButton.kt:427-434` | Each 8 dp step runs, on the main thread, `getExtractedText` (the whole text over IPC), `setSelection`, `refreshFrenchAdaptiveKeyState` and `clearSuggestionState`. A fast move yields several steps in one event and fires that many haptics in the same frame, which the motor merges into one buzz. Steps are linear (no acceleration): crossing a long paragraph takes several holds. | Per-move work must not drop frames. | Low (to measure) | Measure on the Pixel 4 in a long field first. Then: one `moveCursorBy(delta)` per frame (coalesce), track the selection from `onUpdateSelection` instead of re-extracting, bound `ExtractedTextRequest.hintMaxChars`, one haptic per frame. Acceleration is a separate decision. | Code only (needs a long document on the phone) |
| 8 | Hold to open the accent strip and the ☰ settings (`typing.accents`, `keyboard.panel`) | `ime/.../ui/KeyButton.kt:490-495`; `ime/.../ui/KeyboardToolbar.kt:209-217` | The accent strip appears after 400 ms with no haptic; the highlight moves between accents without a tick. The ☰ long-press opens Settings with the same down haptic as a tap and no pressed state, so nothing marks the hold completing. The space-bar hold does it right (`performMicHaptic` on arming). | Hold gestures signal their completion; cancel is instant. | Low | `LONG_PRESS` haptic when the strip opens and when the ☰ hold completes; a light tick when the highlighted accent changes; the ☰ glass takes the pressed look while held. | Code only (haptics) |
| 9 | Finger past either end of the accent strip | `ime/.../ui/KeyButton.kt:286-290` | Past the right end nothing is picked and the base letter is typed. `toInt()` truncates toward zero, so up to one cell left of the strip still reads index 0: the two ends behave differently. | Edges resist rather than drop. | Low | While the finger is above the key row, clamp to the first or last accent (iOS keeps the end accent); cancel only by sliding back onto the key, which `onOwnKey` already handles. Fix with row 1. | [accent-strip-past-end.png](https://github.com/getdictus/dictus-android/blob/proofs/535/311/accent-strip-past-end.png) |
| 10 | Delete slide, word boundaries (`typing.delete-swipe`) | `ime/.../input/DeleteWordSwipe.kt:104-126` | `floor((startX - x) / step)` with no hysteresis: a finger resting on a boundary deletes and restores the same word, one haptic each time. Otherwise right: reversible while down, one word per key width, nothing after lift. | Tracking is 1:1, but jitter at a threshold reads as the UI disagreeing. | Low | 20 % of a step as hysteresis: delete at `n + 0.2` steps, restore below `n - 0.2`. Check iOS (Hex) first, for parity. | Code only |
| 11 | Welcome carousel dots (`onboarding.welcome`) | `app/.../onboarding/OnboardingWelcomeScreen.kt:88-97`, `:254-265` | The pager itself is right. The dots follow `currentPage` with a 250 ms `EaseInOut` tween: they sit still during the drag, then animate once the page crosses half. | Linked values derive from drag progress. | Low | Width and colour lerped from `currentPage + currentPageOffsetFraction`, read in the layout/draw phase. | Code only (once per install) |
| 12 | Onboarding step slide | `app/.../ui/onboarding/OnboardingShell.kt:170-178` | Steps slide with `tween(300, EaseInOut)`. A back press mid-slide starts a new tween from zero velocity. | Springs for anything a gesture can interrupt. | Low | Reuse `ScreenSpring` (`navigation/ScreenTransitions.kt:36-40`), as the NavHost already does. | Code only |
| 13 | Key preview bubble and accent strip offsets | `ime/.../ui/KeyButton.kt:661`, `:687` | `IntOffset(0, -120)` and `IntOffset(accentShiftPx, -100)` are raw pixels: the gap to the finger changes with screen density (43 dp on the Pixel 4, 120 dp at mdpi). | Not a gesture rule: layout, listed because it moves what is under the finger. | Low | Offsets in dp, from the key's height. | Code only |

## Cleared: these follow the rules

| Surface | Code | Why it passes |
|---|---|---|
| Key press and release | `ime/.../ui/KeyButton.kt:236`, `:483-488` | State changes at once on touch-down, no animation on a high-frequency surface; the preview bubble shows the label at touch-down (#423). |
| Backspace hold (`typing.delete-swipe`) | `ime/.../ui/KeyButton.kt:317-387`, `input/BackspacePolicy.kt:13-26` | 400 ms then every 100 ms, words after 10; stops on lift, cancel, slide-off and disposal; the IME cancels a held touch on hide (#212). A hold that visualizes time needs no curve. |
| Swipe typing and its trail (`typing.swipe`, `typing.swipe-trail`, behind the switch) | `ime/.../ui/KeyButton.kt:297-313`, `:537-548`; `ui/SwipeTrailDrawing.kt:36-70`; `spatial/SwipeTrail.kt` | Unbuffered dispatch for real samples (#479); the trail is read in `drawWithContent` (a version counter, no recomposition per move), follows the finger, fades 200 ms after lift and clears at once on cancel. |
| ☰ panel (`keyboard.panel`) | `ime/.../ui/KeyboardPanel.kt:79-82` | No gesture beyond taps; one 180 ms ease-out fade on open, scaled by the system animator setting. |
| Emoji picker (`keyboard.emoji`) | `ime/.../ui/EmojiPickerScreen.kt:226`, `:291`, `:401` | Lazy grid and rows: platform scrolling and flinging. |
| Bottom sheets | `models/ModelsScreen.kt:239`, `ui/models/ModelLanguagesSheet.kt:52`, `vocabulary/VocabularyEditorSheet.kt:116`, `whatsnew/WhatsNewScreens.kt:73`, `ui/settings/TranscriptionDebugScreen.kt:219` | Material 3 `ModalBottomSheet`: drag follows the finger, velocity-aware dismissal, interruptible. The skill's first rule: use the library. |
| Vocabulary row swipe-to-delete (`vocabulary.delete`) | `vocabulary/VocabularyScreen.kt:311-320` | Material 3 `SwipeToDismissBox`; `confirmValueChange` returns false and asks to confirm, so the row springs back. |
| Welcome carousel paging (`onboarding.welcome`) | `onboarding/OnboardingWelcomeScreen.kt:88-97` | `HorizontalPager`: 1:1, velocity snapping, interruptible (dots: row 11). |
| Screen transitions | `navigation/ScreenTransitions.kt:36-81` | One critically damped spring, offsets and alpha only, interruptible; the History sheet enters from the bottom and leaves downward. |
| Mic pill press | `ime/.../ui/KeyboardToolbar.kt:133-137`, `:534-539` | A bouncy press spring, deliberate iOS parity (`AnimatedMicButton`): not re-litigated. |

## Proposed issues to decide

Not created. One per row group, highest impact first.

1. **Keyboard: the accent strip picks the accent under the finger** — rows 1 and 9: hit-test against the drawn strip, clamp at the ends; confirm on the Pixel 4 first.
2. **Keyboard: a quick drag on the space bar moves the cursor** — row 2: arm the trackpad on travel as well as on a hold, never type a space after it (decide against iOS parity).
3. **App: opt in to predictive back** — row 3: back swipes preview the pop transition; check every `BackHandler`.
4. **History: open and close on distance or velocity, decided on release** — rows 4 and 5, optionally with the sheet following the finger.
5. **Models: the card's swipe-to-delete tracks the finger 1:1** — row 6: `anchoredDraggable`, velocity threshold, no bounce on a tap.
6. **Keyboard: measure, then lighten, the trackpad's per-step work** — row 7: coalesce steps per frame, one haptic per frame.
7. **Keyboard: mark a completed hold** — row 8: haptic and pressed look for the accent strip and the ☰ settings hold.
8. **Keyboard: hysteresis on the delete slide's word boundaries** — row 10, after checking iOS.
9. **Onboarding: carousel dots follow the drag, steps slide on the shared spring** — rows 11 and 12.
10. **Keyboard: preview bubble and accent strip offsets in dp** — row 13.

## Limits

- Emulator only (tier 1). Rows 1, 2 and 7 should be confirmed on the Pixel 4 before their fix:
  row 1 is a measured mismatch whose cause is not pinned, row 7 needs a long document.
- `adb input` drives a single finger at fixed speeds; feel (spring tuning, haptic strength) is
  tier 3 with Pierre.
- Not covered: landscape and tablet layouts, the iOS app's own behaviour for rows 2, 9 and 10.
