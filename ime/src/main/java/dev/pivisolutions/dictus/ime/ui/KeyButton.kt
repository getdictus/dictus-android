package dev.pivisolutions.dictus.ime.ui

import android.view.MotionEvent
import android.view.WindowManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.isOutOfBounds
import androidx.compose.ui.input.pointer.motionEventSpy
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import dev.pivisolutions.dictus.core.theme.DictusColorScheme
import dev.pivisolutions.dictus.core.theme.LocalDictusColors
import dev.pivisolutions.dictus.ime.R
import dev.pivisolutions.dictus.ime.haptics.HapticHelper
import dev.pivisolutions.dictus.ime.input.BackspaceDeletion
import dev.pivisolutions.dictus.ime.input.BackspaceRepeatPolicy
import dev.pivisolutions.dictus.ime.input.DeleteSwipeMove
import dev.pivisolutions.dictus.ime.input.DeleteWordSwipe
import dev.pivisolutions.dictus.ime.input.ReturnKeyRole
import dev.pivisolutions.dictus.ime.input.TrackpadCursor
import dev.pivisolutions.dictus.ime.input.TrackpadMotionAccumulator
import dev.pivisolutions.dictus.ime.model.KeyDefinition
import dev.pivisolutions.dictus.ime.model.KeyType
import dev.pivisolutions.dictus.ime.model.LetterShift
import dev.pivisolutions.dictus.ime.model.LocalLetterShift
import dev.pivisolutions.dictus.ime.spatial.KeyPlacement
import dev.pivisolutions.dictus.ime.spatial.LocalKeyTouches
import dev.pivisolutions.dictus.ime.spatial.LocalSwipeTrail
import dev.pivisolutions.dictus.ime.spatial.LocalSwipeTyping
import dev.pivisolutions.dictus.ime.spatial.SwipeTyping
import kotlin.math.roundToInt
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import timber.log.Timber

/** The corners of a drawn key. */
private val KEY_CORNER_RADIUS = 8.dp

/** The top corners of the preview bubble. */
private val KEY_PREVIEW_RADIUS = 8.dp

/** The preview's bubble, without its tail, for the tests. */
internal const val KEY_PREVIEW_BUBBLE_TAG = "keyPreviewBubble"

/** The accent strip's outline, its tail included, for the tests. */
internal const val ACCENT_OUTLINE_TAG = "accentOutline"

/** The accent strip's corners. */
private val ACCENT_STRIP_RADIUS = 10.dp

/**
 * The preview's window takes no touch, as iOS's overlay (KeyOverlayView.swift:56,
 * `isUserInteractionEnabled = false`): a second finger landing on it, on the row above or, with
 * its tail (#553), beside the held key, reaches the keyboard. Otherwise Compose's popup flags:
 * not focusable, not clipped to the screen.
 */
private val PREVIEW_POPUP_PROPERTIES = PopupProperties(
    flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
)

/** Room kept between the accent popup and each screen edge. */
private val ACCENT_POPUP_SCREEN_INSET = 4.dp

/**
 * The left edge, in px, of a popup [popupWidthPx] wide over a key at [keyLeftPx], [keyWidthPx]
 * wide: centred on the key, moved sideways to stay [insetPx] inside a screen [screenWidthPx] wide,
 * as iOS keeps its bubble inside the keyboard (`applyOverlayConstraints`). Whole px, as the popup
 * is laid out.
 */
internal fun keyPopupLeftPx(keyLeftPx: Int, keyWidthPx: Int, popupWidthPx: Int, screenWidthPx: Int, insetPx: Int): Int =
    (keyLeftPx + (keyWidthPx - popupWidthPx) / 2)
        .coerceIn(insetPx, (screenWidthPx - popupWidthPx - insetPx).coerceAtLeast(insetPx))

/**
 * The accent cell under a finger at [pointerX] in the touch area's frame, [touchLeftPx] left of
 * the key, as the default hit test reads it: the strip [stripWidthPx] wide centred on a key
 * [keyWidthPx] wide and moved by [shiftPx], its cells [cellWidthPx] wide [insetPx] inside it. The
 * centring is in whole px, as [keyPopupLeftPx] draws the strip. May be outside the cells.
 */
internal fun defaultAccentIndex(
    pointerX: Float,
    touchLeftPx: Int,
    keyWidthPx: Int,
    stripWidthPx: Int,
    shiftPx: Int,
    insetPx: Int,
    cellWidthPx: Int,
): Int {
    val stripLeftPx = touchLeftPx + (keyWidthPx - stripWidthPx) / 2 + shiftPx
    return ((pointerX - stripLeftPx - insetPx) / cellWidthPx).toInt()
}

/**
 * Places a key popup from its measured size (#554), the preview and the accent strip alike: over
 * its key by [keyPopupLeftPx], its bottom [gapPx] (the gap between two rows' keys, #552: 11 dp
 * upright, 8 dp turned) above the key's top (#311 row 13). iOS draws its key popup there: the overlay's bottom is the key's bottom and it is
 * a whole key cell taller than its bubble (getdictus/dictus-ios develop, KeyboardView.swift
 * `applyOverlayConstraints`, KeyOverlayView.swift `init`). The anchor is the drawn key, in window
 * px, whatever the layout direction. Its content runs [tailPx] below its bubble or strip, the tail
 * onto its key (#553, #560): it is placed by its bubble or strip.
 */
private class KeyPopupPositionProvider(
    private val screenWidthPx: Int,
    private val screenInsetPx: Int,
    private val gapPx: Int,
    private val tailPx: Int,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset = IntOffset(
        keyPopupLeftPx(anchorBounds.left, anchorBounds.width, popupContentSize.width, screenWidthPx, screenInsetPx),
        anchorBounds.top - gapPx - (popupContentSize.height - tailPx),
    )
}

/**
 * Places the accent strip's outline window (#560), which spans the strip and the held key: its left
 * is the strip's ([keyPopupLeftPx]) or the key's, whichever is further left, its top the strip's,
 * [stripHeightPx] above the gap between two rows' keys ([gapPx]) over the key.
 */
private class AccentOutlinePositionProvider(
    private val screenWidthPx: Int,
    private val screenInsetPx: Int,
    private val gapPx: Int,
    private val stripWidthPx: Int,
    private val stripHeightPx: Int,
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset = IntOffset(
        minOf(anchorBounds.left, keyPopupLeftPx(anchorBounds.left, anchorBounds.width, stripWidthPx, screenWidthPx, screenInsetPx)),
        anchorBounds.top - gapPx - stripHeightPx,
    )
}

/**
 * The space bar becomes the trackpad after this hold, as iOS (`TrackpadCursor.holdDelay`, 0.35 s:
 * Apple's arms 330 to 365 ms after touch-down).
 */
internal const val SPACE_TRACKPAD_HOLD_MS = 350L

/**
 * A space-bar touch that slides further than this from touch-down before the hold stays a tap and
 * types its space on lift, as iOS (`TrackpadCursor.holdSlop`, UIKit's `allowableMovement`, 10 pt).
 */
internal val SPACE_TRACKPAD_HOLD_SLOP = 10.dp

internal val KeyPressedSemantics = SemanticsPropertyKey<Boolean>("KeyPressed")
internal var SemanticsPropertyReceiver.keyPressed by KeyPressedSemantics

internal fun pressedKeyBackground(
    releasedColor: Color,
    keyTextColor: Color,
    isPressed: Boolean,
): Color = if (isPressed) lerp(releasedColor, keyTextColor, 0.18f) else releasedColor

/**
 * A key's background under a finger: the theme's pressed color when it has one, as iOS turns
 * every pressed key `activeColor` (#498), else the resting color blended toward the labels.
 */
internal fun pressedKeyBackground(
    releasedColor: Color,
    colors: DictusColorScheme,
    isPressed: Boolean,
): Color = colors.keyPressedBackground?.takeIf { isPressed }
    ?: pressedKeyBackground(releasedColor, colors.keyText, isPressed)

/**
 * Follows the delete gesture that started with [pointerId] until it ends and returns why: the
 * finger lifted or the system cancelled the pointer (a cancel arrives as an unpressed change), or
 * something else took the pointer. Each move goes to [onMove], also once the finger is off the
 * key: the delete slide (#408) keeps the finger on delete for its whole touch. [onSlidOff] is
 * called once, the first time the pointer leaves the key.
 */
private suspend fun AwaitPointerEventScope.followDeleteGesture(
    pointerId: PointerId,
    onSlidOff: () -> Unit,
    onMove: (x: Float) -> Unit,
): String {
    var slidOff = false
    while (true) {
        val change = awaitPointerEvent().changes.firstOrNull { it.id == pointerId }
            ?: return "pointer lost"
        when {
            !change.pressed -> return "released"
            change.isConsumed -> return "consumed"
        }
        if (!slidOff && change.isOutOfBounds(size, extendedTouchPadding)) {
            slidOff = true
            onSlidOff()
        }
        onMove(change.position.x)
    }
}

/** The key's label as drawn with or without shift: only a letter changes. */
private fun KeyDefinition.labelIn(shifted: Boolean): String = when (type) {
    KeyType.CHARACTER -> if (shifted) label.uppercase() else label.lowercase()
    else -> label
}

/**
 * Renders a single keyboard key with appropriate styling and gesture handling.
 *
 * Character keys use KeyBackground, special keys (shift, delete, etc.) use
 * KeySpecialBackground. The shift key gets an accent-colored background when active.
 *
 * Gesture handling varies by key type:
 * - Character keys: tap to type, long-press to open a local accent strip when available
 * - Other keys: tap on release
 * - DELETE: custom pointer input for key-repeat (400ms delay, then every 100ms),
 *   stopped by release, pointer cancel, sliding off the key or disposal
 *
 * The gestures run on [touchArea], the drawn key grown into the gaps around it (#400); "the key"
 * above is that area. The drawing, the popups and their anchors stay on the drawn key, which sits
 * in [cell]; null for a key outside the key grid, [KEY_VERTICAL_MARGIN] in from the top and bottom
 * of the height it is given. [keyGap] is the gap to the key beside it.
 */
// `historical`: a swipe keeps every sample the screen took between two pointer events (#432).
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun KeyButton(
    key: KeyDefinition,
    isShifted: Boolean,
    isCapsLock: Boolean = false,
    onPress: () -> Unit,
    onDeleteWord: () -> Unit = onPress,
    onDeleteSwipeMove: (DeleteSwipeMove) -> DeleteWordSwipe.Change? = { null },
    onDeleteSwipeEnd: () -> Unit = {},
    accentChars: List<String>? = null,
    accentsIn: ((shifted: Boolean) -> List<String>?)? = null,
    onAccentSelected: ((String) -> Unit)? = null,
    onSound: (KeyType) -> Unit = {},
    labelsVisible: Boolean = true,
    onTrackpadActiveChange: (Boolean) -> Unit = {},
    onTrackpadMove: (Int) -> Unit = {},
    onTrackpadMoveRows: (Int) -> Unit = {},
    touchArea: KeyTouchArea = KeyTouchArea.NONE,
    returnKeyRole: ReturnKeyRole = ReturnKeyRole.NEWLINE,
    onSwipedWord: (readings: List<String>) -> Unit = {},
    cell: KeyCell? = null,
    keyGap: Dp = KEY_GAP,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val density = LocalDensity.current
    var isPressed by remember { mutableStateOf(false) }
    // The preview shows the key as it was at touch-down, like the letter a tap types (#423).
    var preview by remember { mutableStateOf(key to isShifted) }
    // The finger down on this letter and the case it types (#614). The accents keep that case while
    // the finger is down, whatever becomes of shift.
    val letterShift = LocalLetterShift.current
    var heldLetter by remember { mutableStateOf<LetterShift.Landing?>(null) }
    val heldShifted = heldLetter?.shifted
    val previewLabel = preview.first.labelIn(heldShifted ?: preview.second)
    val shownAccents = if (heldShifted != null && accentsIn != null) accentsIn(heldShifted) else accentChars
    var keyWidthPx by remember { mutableStateOf(0) }
    var keyHeightPx by remember { mutableStateOf(0) }
    var keyPositionXPx by remember { mutableStateOf(0f) }
    // Where a letter key is, and where it was touched, for the spatial decoder (#385).
    val keyTouches = LocalKeyTouches.current.takeIf { key.type == KeyType.CHARACTER }
    val placement = remember { KeyPlacement() }
    if (keyTouches != null) {
        DisposableEffect(keyTouches, key.output) {
            keyTouches.register(key.output, placement)
            onDispose { keyTouches.unregister(key.output, placement) }
        }
    }
    // A letter touch may become a swipe (#432); null while swipe typing is off.
    val swipeTyping = LocalSwipeTyping.current.takeIf { key.type == KeyType.CHARACTER }
    if (swipeTyping != null) {
        DisposableEffect(swipeTyping, key.output) {
            swipeTyping.keys.register(key.output, placement)
            onDispose { swipeTyping.keys.unregister(key.output, placement) }
        }
    }
    var showAccentPopup by remember { mutableStateOf(false) }
    var highlightedAccentIndex by remember { mutableStateOf<Int?>(null) }
    val accentStrip = remember { AccentStripBounds() }
    val showPreviewPopup = isPressed && key.type == KeyType.CHARACTER && !showAccentPopup
    // The popups follow the height of this page's rows, as iOS (#554).
    val rowHeight = LocalKeyboardSizing.current.rowHeight
    val popupOptionHeight = keyPopupOptionHeight(rowHeight)
    val popupHeight = keyPopupHeight(rowHeight)
    // Whole px, as the strip lays them out, so the key reads the finger against the drawn cells.
    val popupInsetPx = with(density) { KEY_POPUP_INSET.roundToPx() }
    val screenInsetPx = with(density) { ACCENT_POPUP_SCREEN_INSET.roundToPx() }
    val screenWidthPx = view.rootView.width
    // Narrowed below 44 dp only when the list would not fit the screen on one row (#406).
    val accentCellWidthPx = AccentPopupFit.optionWidth(
        cellWidth = with(density) { 44.dp.toPx() },
        availableWidth = (screenWidthPx - 2 * screenInsetPx - 2 * popupInsetPx).toFloat(),
        count = shownAccents?.size ?: 0,
    ).toInt()
    val accentStripWidthPx = (shownAccents?.size ?: 0) * accentCellWidthPx + 2 * popupInsetPx
    // As the strip lays out its cells: each length rounded on its own.
    val accentStripHeightPx = with(density) { popupOptionHeight.roundToPx() } + 2 * popupInsetPx
    val keyCell = cell ?: with(density) { KeyCell.even(rowHeight.roundToPx(), KEY_VERTICAL_MARGIN.roundToPx()) }
    val popupGapPx = keyCell.rowGapPx
    // The preview (#553) and the accent strip (#560) run down onto the key's bottom, as iOS's overlay.
    val popupTailPx = popupGapPx + keyHeightPx
    val previewPosition = remember(screenWidthPx, popupGapPx, popupTailPx) {
        KeyPopupPositionProvider(screenWidthPx, 0, popupGapPx, popupTailPx)
    }
    val accentPosition = remember(screenWidthPx, screenInsetPx, popupGapPx) {
        KeyPopupPositionProvider(screenWidthPx, screenInsetPx, popupGapPx, 0)
    }
    val accentOutlinePosition = remember(screenWidthPx, screenInsetPx, popupGapPx, accentStripWidthPx, accentStripHeightPx) {
        AccentOutlinePositionProvider(screenWidthPx, screenInsetPx, popupGapPx, accentStripWidthPx, accentStripHeightPx)
    }
    val selectionSlopPx = with(density) { 8.dp.toPx() }

    // Horizontal shift (px) the default accent hit test expects the strip to have moved by.
    val accentShiftPx = remember(keyWidthPx, keyPositionXPx, shownAccents, accentStripWidthPx, screenInsetPx) {
        val accents = shownAccents ?: return@remember 0
        if (accents.isEmpty() || keyWidthPx <= 0) return@remember 0
        val keyLeftPx = keyPositionXPx.roundToInt()
        keyPopupLeftPx(keyLeftPx, keyWidthPx, accentStripWidthPx, view.rootView.width, screenInsetPx) -
            (keyLeftPx + (keyWidthPx - accentStripWidthPx) / 2)
    }
    val previewWidth = keyPreviewWidth(with(density) { keyWidthPx.toDp() }, keyGap)
    val previewShape = remember(keyWidthPx, keyPositionXPx, previewWidth, popupHeight, screenWidthPx, density) {
        with(density) {
            val keyLeftPx = previewKeyLeftPx(keyPositionXPx.roundToInt(), keyWidthPx, previewWidth.roundToPx(), screenWidthPx)
            val bubbleHeightPx = popupHeight.roundToPx().toFloat()
            val bubbleRadiusPx = KEY_PREVIEW_RADIUS.toPx()
            val tailRadiusPx = KEY_POPUP_INSET.toPx()
            val keyRadiusPx = KEY_CORNER_RADIUS.toPx()
            KeyPopupShape { size ->
                keyPreviewOutline(
                    bubbleWidth = size.width,
                    bubbleHeight = bubbleHeightPx,
                    keyLeft = keyLeftPx.toFloat(),
                    keyWidth = keyWidthPx.toFloat(),
                    keyBottom = size.height,
                    bubbleRadius = bubbleRadiusPx,
                    tailRadius = tailRadiusPx,
                    keyRadius = keyRadiusPx,
                )
            }
        }
    }
    // The outline window spans the strip, kept 4 dp inside the screen (keyPopupLeftPx), and the held
    // key, which may be wider or reach past the strip's side (#560).
    val heldKeyLeftPx = keyPositionXPx.roundToInt()
    val accentStripLeftPx = keyPopupLeftPx(heldKeyLeftPx, keyWidthPx, accentStripWidthPx, screenWidthPx, screenInsetPx)
    val accentOutlineLeftPx = minOf(accentStripLeftPx, heldKeyLeftPx)
    val accentOutlineWidthPx = maxOf(accentStripLeftPx + accentStripWidthPx, heldKeyLeftPx + keyWidthPx) - accentOutlineLeftPx
    val accentShape = remember(keyWidthPx, keyHeightPx, heldKeyLeftPx, accentStripLeftPx, accentOutlineLeftPx, accentStripWidthPx, popupTailPx, density) {
        with(density) {
            val wide = isWideAccentStrip(accentStripWidthPx.toFloat(), (keyWidthPx + keyGap.roundToPx()).toFloat())
            val stripRadiusPx = ACCENT_STRIP_RADIUS.toPx()
            val tailRadiusPx = KEY_POPUP_INSET.toPx()
            val keyRadiusPx = KEY_CORNER_RADIUS.toPx()
            KeyPopupShape { size ->
                accentStripOutline(
                    stripLeft = (accentStripLeftPx - accentOutlineLeftPx).toFloat(),
                    stripWidth = accentStripWidthPx.toFloat(),
                    stripHeight = size.height - popupTailPx,
                    keyLeft = (heldKeyLeftPx - accentOutlineLeftPx).toFloat(),
                    keyWidth = keyWidthPx.toFloat(),
                    keyTop = size.height - keyHeightPx,
                    keyBottom = size.height,
                    wide = wide,
                    stripRadius = stripRadiusPx,
                    tailRadius = tailRadiusPx,
                    keyRadius = keyRadiusPx,
                )
            }
        }
    }

    val dictusColors = LocalDictusColors.current
    val releasedBackgroundColor = releasedKeyBackground(key.type, isShifted, isCapsLock, returnKeyRole, dictusColors)
    val keyLabelColor = dictusColors.keyLabel
    // The shift arrow drawn as a vector when the theme has a filled one (#498): filled while shift
    // or caps lock is on, its outline at rest, the same shape in the same frame.
    val shiftOnGlyph = dictusColors.shiftOnGlyph.takeIf { key.type == KeyType.SHIFT }
    val backgroundColor = pressedKeyBackground(releasedBackgroundColor, dictusColors, isPressed)

    val displayLabel = key.labelIn(isShifted)

    val fontSize = when (key.type) {
        KeyType.CHARACTER, KeyType.SHIFT, KeyType.DELETE, KeyType.RETURN,
        KeyType.EMOJI, KeyType.ACCENT_ADAPTIVE -> 20.sp
        KeyType.SPACE, KeyType.LAYER_SWITCH, KeyType.KEYBOARD_SWITCH, KeyType.SPACER -> 14.sp
        KeyType.MIC -> 20.sp
    }

    val shape = RoundedCornerShape(KEY_CORNER_RADIUS)

    // rememberUpdatedState ensures that pointerInput always calls the latest
    // callbacks even though the coroutine launched by pointerInput(Unit) is
    // long-lived and would otherwise capture stale references.
    val currentOnPress = rememberUpdatedState(onPress)
    val currentLetterShift = rememberUpdatedState(letterShift)
    val currentOnDeleteWord = rememberUpdatedState(onDeleteWord)
    val currentOnDeleteSwipeMove = rememberUpdatedState(onDeleteSwipeMove)
    val currentOnDeleteSwipeEnd = rememberUpdatedState(onDeleteSwipeEnd)
    val currentOnAccentSelected = rememberUpdatedState(onAccentSelected)
    val currentOnSound = rememberUpdatedState(onSound)
    val currentOnTrackpadActiveChange = rememberUpdatedState(onTrackpadActiveChange)
    val currentOnTrackpadMove = rememberUpdatedState(onTrackpadMove)
    val currentOnTrackpadMoveRows = rememberUpdatedState(onTrackpadMoveRows)
    val currentKeyTouches = rememberUpdatedState(keyTouches)
    val currentSwipeTyping = rememberUpdatedState(swipeTyping)
    val currentSwipeTrail = rememberUpdatedState(LocalSwipeTrail.current)
    val currentShift = rememberUpdatedState(isShifted to isCapsLock)
    val currentOnSwipedWord = rememberUpdatedState(onSwipedWord)
    val currentOutput = rememberUpdatedState(key.output)
    val currentKey = rememberUpdatedState(key)
    val currentAccentStripHitTest = rememberUpdatedState(LocalAccentStripHitTest.current)
    // Return asks the apostrophe above it whether a tap at their border is its (#443).
    val apostropheReturnTaps = LocalApostropheReturnTaps.current
    val currentApostropheReturnTaps = rememberUpdatedState(apostropheReturnTaps.takeIf { key.type == KeyType.RETURN })
    val currentRowPitchPx = rememberUpdatedState(keyCell.rowPitchPx.toFloat())
    if (apostropheReturnTaps != null && key.type == KeyType.ACCENT_ADAPTIVE && key.output == "'") {
        DisposableEffect(apostropheReturnTaps, touchArea) {
            apostropheReturnTaps.register(placement, touchArea) {
                currentLetterShift.value?.type(landing = null) { currentOnPress.value() } ?: currentOnPress.value()
            }
            onDispose { apostropheReturnTaps.unregister(placement) }
        }
    }

    fun resolveAccentIndex(pointerX: Float): Int? {
        val accents = shownAccents ?: return null
        if (accents.isEmpty() || keyWidthPx <= 0) return null

        // #311 keeps this reading while `debug_accent_strip_hit_test` is off.
        val index = defaultAccentIndex(pointerX, touchArea.left, keyWidthPx, accentStripWidthPx, accentShiftPx, popupInsetPx, accentCellWidthPx)
        return index.takeIf { it in accents.indices }
    }
    // The letter gesture outlives a change of case (#423): it reads the accents and their
    // geometry as they are now, not as they were when it started.
    val currentAccentChars = rememberUpdatedState(shownAccents)
    val currentResolveAccentIndex = rememberUpdatedState(::resolveAccentIndex)

    // A letter touch that may become a swipe gets its touch's real samples only (#479): batched
    // touch events are resampled at each frame, and a sample extrapolated up to 8 ms past the
    // finger lands in the swipe's path (a fast m to e read "mardi" for "merci"). Unbuffered
    // dispatch delivers each event as it comes, unbatched and so never resampled, as iOS reads only
    // `coalescedTouches`. It lasts this one touch. The spy only reads the touch-down: the key's own
    // gesture below gets every event as before. Not composed while swipe typing is off.
    //
    // Not `pointerInteropFilter`, which shares the touch with the sibling keys: Compose then goes on
    // past the key under the finger to a neighbour under 48 dp, grown to its minimum touch target,
    // and one finger near their border typed both letters (#602). Remembered because the spy
    // restarts when its function changes.
    val realSamples = if (swipeTyping != null) {
        val askForRealSamples = remember(swipeTyping, view) {
            { event: MotionEvent ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN && swipeTyping.maySwipe(currentOutput.value)) {
                    view.requestUnbufferedDispatch(event)
                }
            }
        }
        Modifier.motionEventSpy(askForRealSamples)
    } else {
        Modifier
    }

    // Choose the right gesture modifier based on key type.
    // DELETE uses custom key-repeat logic; other keys use detectTapGestures.
    val gestureModifier = if (key.type == KeyType.DELETE) {
        Modifier.pointerInput(Unit) {
            coroutineScope {
                // The whole gesture stays in one pointer-event scope: events that arrive
                // while the handler is outside a scope are dropped, so a release landing
                // between "pressed" and "wait for release" used to leave the repeat
                // running (#212).
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)

                    isPressed = true
                    HapticHelper.performKeyHaptic(view)
                    currentOnSound.value(key.type)
                    currentOnPress.value()
                    var deletionCommandIndex = 1
                    var repeating = false

                    val repeatJob = launch {
                        delay(BackspaceRepeatPolicy.INITIAL_DELAY_MS)
                        repeating = true
                        Timber.d("Backspace repeat started")
                        while (isActive) {
                            HapticHelper.performKeyHaptic(view)
                            currentOnSound.value(key.type)
                            deletionCommandIndex++
                            when (BackspaceRepeatPolicy.deletionFor(deletionCommandIndex)) {
                                BackspaceDeletion.CHARACTER -> currentOnPress.value()
                                BackspaceDeletion.WORD -> currentOnDeleteWord.value()
                            }
                            delay(BackspaceRepeatPolicy.REPEAT_INTERVAL_MS)
                        }
                    }

                    // One word per letter-key width: the delete key is wider than a letter.
                    val wordStepPx = size.width / key.widthMultiplier
                    var swiping = false
                    var slidOff = false

                    // Disposal cancels this coroutine mid-wait, so the finally block
                    // also covers the key leaving composition.
                    var stopReason = "disposed"
                    try {
                        stopReason = followDeleteGesture(
                            pointerId = down.id,
                            onSlidOff = {
                                slidOff = true
                                repeatJob.cancel()
                            },
                        ) { x ->
                            val change = currentOnDeleteSwipeMove.value(
                                DeleteSwipeMove(down.position.x, x, wordStepPx, repeatRan = repeating),
                            ) ?: return@followDeleteGesture
                            if (!swiping) {
                                // The slide owns delete from here: the repeat stops before a
                                // tick can compete with it.
                                swiping = true
                                repeatJob.cancel()
                            }
                            repeat(change.steps) { HapticHelper.performKeyHaptic(view) }
                        }
                    } finally {
                        repeatJob.cancel()
                        isPressed = false
                        if (repeating && !swiping) {
                            Timber.d("Backspace repeat stopped: %s", if (slidOff) "slid off" else stopReason)
                        }
                        currentOnDeleteSwipeEnd.value()
                    }
                }
            }
        }
    } else if (key.type == KeyType.SPACE) {
        Modifier.pointerInput(Unit) {
            coroutineScope {
                // One scope for every gesture, as the letters below (#609).
                awaitPointerEventScope {
                    while (isActive) {
                        val down = awaitPointerEvent()
                        if (down.type != PointerEventType.Press) continue
                        val pointer = down.changes.firstOrNull { it.pressed && !it.previousPressed }
                            ?: continue

                        var latestPositionX = pointer.position.x
                        var latestPositionY = pointer.position.y
                        var trackpadActive = false
                        var released = false
                        var tapSucceeded = !pointer.isConsumed
                        var shouldCommitSpace = false
                        val motion = TrackpadMotionAccumulator(8.dp.toPx())
                        // Up and down by rows, as iOS's trackpad moves its point in two
                        // dimensions (#567): about a line of body text per row.
                        val rowMotion = TrackpadMotionAccumulator(TrackpadCursor.ROW_DISTANCE_DP.dp.toPx())
                        val holdSlopPx = SPACE_TRACKPAD_HOLD_SLOP.toPx()

                        isPressed = true
                        HapticHelper.performKeyHaptic(view)
                        currentOnSound.value(key.type)

                        val activationJob = launch {
                            delay(SPACE_TRACKPAD_HOLD_MS)
                            motion.start(latestPositionX)
                            rowMotion.start(latestPositionY)
                            trackpadActive = true
                            // No haptic on arming, as iOS: the touch-down tick is the space
                            // bar's only one (#311 row 7).
                            currentOnTrackpadActiveChange.value(true)
                        }

                        try {
                            while (!released) {
                                val event = awaitPointerEvent()
                                val trackedPointer = event.changes.firstOrNull { it.id == pointer.id }
                                if (trackedPointer != null) {
                                    latestPositionX = trackedPointer.position.x
                                    latestPositionY = trackedPointer.position.y
                                    // A batched move carries the frame's earlier samples: any of them past the slop counts.
                                    if (!trackpadActive &&
                                        (trackedPointer.historical.map { it.position } + trackedPointer.position)
                                            .any { (it - pointer.position).getDistance() > holdSlopPx }
                                    ) {
                                        activationJob.cancel()
                                    }
                                    if (trackedPointer.isConsumed && !trackpadActive) {
                                        tapSucceeded = false
                                        released = true
                                    } else {
                                        if (trackpadActive) {
                                            val steps = motion.moveTo(latestPositionX)
                                            // No haptic per move, as iOS: after the touch-down
                                            // tick the cursor moves silently (#311 row 7).
                                            if (steps != 0) currentOnTrackpadMove.value(steps)
                                            val rows = rowMotion.moveTo(latestPositionY)
                                            if (rows != 0) currentOnTrackpadMoveRows.value(rows)
                                        }
                                        if (!trackedPointer.pressed) {
                                            tapSucceeded = tapSucceeded &&
                                                trackedPointer.position.x in 0f..size.width.toFloat() &&
                                                trackedPointer.position.y in 0f..size.height.toFloat()
                                            released = true
                                        }
                                    }
                                }
                            }
                            shouldCommitSpace = !trackpadActive && tapSucceeded
                        } finally {
                            activationJob.cancel()
                            isPressed = false
                            if (trackpadActive) currentOnTrackpadActiveChange.value(false)
                        }

                        if (shouldCommitSpace) currentOnPress.value()
                    }
                }
            }
        }
    } else {
        // Keyed on the type only: autocapitalization flipping the case under a held letter
        // changes accentChars (é becomes É), and restarting here dropped the letter (#423).
        Modifier.pointerInput(key.type) {
            coroutineScope {
                // One scope for every gesture: events that arrive outside a scope are dropped. A scope per
                // gesture lost the second e of « journee » when its finger-down came before the handler
                // had resumed (#609). Not awaitEachGesture, which waits for every finger to lift.
                awaitPointerEventScope {
                    while (isActive) {
                        // Wait for finger down
                        val down = awaitPointerEvent()
                        if (down.type != PointerEventType.Press) continue
                        // Another finger landing reaches this key as a Press too, while its own
                        // finger is still down from a gesture that already typed: starting again
                        // there would type « errt » for an overlapping roll on e, r, t (#443).
                        val landing = down.changes.firstOrNull { it.changedToDown() }
                            ?: continue

                        val supportsAccentPopup =
                            (key.type == KeyType.CHARACTER || key.type == KeyType.ACCENT_ADAPTIVE) &&
                                !currentAccentChars.value.isNullOrEmpty()
                        // The key as drawn at touch-down is what a tap types, as iOS's activeKey:
                        // a case flip during the press does not change the letter. Its case is the one
                        // shift has now, as the keys may not be redrawn yet (#614).
                        val onPressAtDown = currentOnPress.value
                        val typesLetter = key.type == KeyType.CHARACTER || key.type == KeyType.ACCENT_ADAPTIVE
                        val shift = currentLetterShift.value.takeIf { typesLetter }
                        val letter = shift?.land()
                        heldLetter = letter
                        val type = { commit: () -> Unit -> shift?.type(letter, commit) ?: commit() }
                        val downPosition = landing.position
                        var accentTrackingActive = false
                        var released = false

                        preview = currentKey.value to currentShift.value.first
                        isPressed = true
                        showAccentPopup = false
                        highlightedAccentIndex = null
                        HapticHelper.performKeyHaptic(view)
                        currentOnSound.value(key.type)

                        val longPressJob = launch {
                            if (supportsAccentPopup) {
                                delay(400L)
                                showAccentPopup = true
                                // The hold completing is felt, as the space bar's (#311). iOS has
                                // this one only: moving between accents gives no tick there. Only
                                // when a strip is drawn: the adaptive key's accents can empty mid-hold.
                                if (!currentAccentChars.value.isNullOrEmpty()) HapticHelper.performMicHaptic(view)
                            }
                        }
                        // Positions are in the touch area's frame, placement in the drawn key's (#413).
                        val areaOffset = Offset(touchArea.left.toFloat(), touchArea.top.toFloat())
                        val swipe = currentSwipeTyping.value
                        val stroke = swipe?.let {
                            it.begin(
                                currentOutput.value,
                                placement.inWindow(downPosition - areaOffset),
                                landing.uptimeMillis,
                                currentSwipeTrail.value,
                                shifted = letter?.shifted ?: currentShift.value.first,
                                capsLock = currentShift.value.second,
                            )
                        }
                        var swiping = false

                        // A change of key.type restarts this handler mid-gesture: the finally block
                        // ends the press then too (#415).
                        var selectedAccent: String? = null
                        try {
                            while (!released) {
                                val event = awaitPointerEvent()
                                val pointer = event.changes.firstOrNull()
                                val position = pointer?.position

                                if (showAccentPopup && position != null) {
                                    if (!accentTrackingActive) {
                                        val distance = (position - downPosition).getDistance()
                                        accentTrackingActive = distance >= selectionSlopPx
                                    }
                                    // Still on its own key, level with it or lower, the finger has
                                    // picked no accent: the held letter is typed, as iOS (#443).
                                    // Without this, a drift of 8 dp on a held « e » types « ë ».
                                    val onOwnKey = position.y >= 0f &&
                                        position.x >= 0f && position.x < size.width
                                    highlightedAccentIndex = if (accentTrackingActive && !onOwnKey) {
                                        if (currentAccentStripHitTest.value) {
                                            // position is in the touch area's frame (#413).
                                            accentIndexAt(
                                                x = accentStrip.keyLeft + position.x - touchArea.left,
                                                left = accentStrip.left,
                                                width = accentStrip.width,
                                                count = currentAccentChars.value?.size ?: 0,
                                                rtl = accentStrip.rtl,
                                            )
                                        } else {
                                            currentResolveAccentIndex.value(position.x)
                                        }
                                    } else {
                                        null
                                    }
                                }

                                if (stroke != null && pointer != null && !showAccentPopup) {
                                    for (sample in pointer.historical) {
                                        placement.inWindow(sample.position - areaOffset)?.let { stroke.add(it, sample.uptimeMillis) }
                                    }
                                    placement.inWindow(pointer.position - areaOffset)?.let { stroke.add(it, pointer.uptimeMillis) }
                                    if (!swiping && stroke.isSwipe) {
                                        // The touch is a swipe from here: the key types nothing and opens no accents.
                                        swiping = true
                                        longPressJob.cancel()
                                        isPressed = false
                                    }
                                }

                                if (event.type == PointerEventType.Release || pointer?.pressed == false) {
                                    released = true
                                }
                            }

                            selectedAccent = highlightedAccentIndex
                                ?.let { index -> currentAccentChars.value?.getOrNull(index) }
                        } finally {
                            isPressed = false
                            showAccentPopup = false
                            highlightedAccentIndex = null
                            accentStrip.width = 0f
                            longPressJob.cancel()
                            heldLetter = null
                            if (!released) {
                                stroke?.cancel()
                                letter?.let { shift.end(it) }
                            }
                        }

                        val swipeEnd = if (swiping && swipe != null && stroke != null) swipe.end(stroke) else null
                        if (selectedAccent != null) {
                            type { currentOnAccentSelected.value?.invoke(selectedAccent) }
                        } else if (swipeEnd is SwipeTyping.End.Word) {
                            // One key tick for the word the lift types, as iOS: the touch-down gave
                            // the first, a slid tap and a swipe that read nothing get no second.
                            HapticHelper.performKeyHaptic(view)
                            type { currentOnSwipedWord.value(swipeEnd.readings) }
                        } else if (swipeEnd == null || swipeEnd == SwipeTyping.End.Tap) {
                            // downPosition is in the touch area's frame, placement in the drawn key's (#413).
                            currentKeyTouches.value?.touched(
                                currentOutput.value,
                                placement,
                                downPosition - Offset(touchArea.left.toFloat(), touchArea.top.toFloat()),
                            )
                            val apostrophe = currentApostropheReturnTaps.value
                                ?.redirect(placement, touchArea, downPosition, currentRowPitchPx.value)
                            apostrophe?.invoke() ?: type(onPressAtDown)
                        }
                        // A swipe that read as nothing typed no letter.
                        letter?.let { shift.end(it) }
                    }
                }
            }
        }
    }

    // Draw an underline on the shift key when caps lock is active, unless the theme draws caps
    // lock as shift (the iOS light keyboard, #498)
    val capsLockUnderline = if (key.type == KeyType.SHIFT && isCapsLock && dictusColors.capsLockUnderline) {
        Modifier.drawBehind {
            val strokeWidth = 2.dp.toPx()
            drawLine(
                color = keyLabelColor,
                start = Offset(size.width * 0.25f, size.height - strokeWidth),
                end = Offset(size.width * 0.75f, size.height - strokeWidth),
                strokeWidth = strokeWidth,
            )
        }
    } else {
        Modifier
    }

    val labelAlpha by animateFloatAsState(
        targetValue = if (labelsVisible) 1f else 0f,
        label = "keyboardLabelAlpha",
    )

    Box(
        modifier = modifier
            .height(with(density) { keyCell.heightPx.toDp() })
            .padding(top = with(density) { keyCell.topPx.toDp() }, bottom = with(density) { keyCell.bottomPx.toDp() })
            .touchArea(touchArea, realSamples.then(gestureModifier))
            .onSizeChanged {
                keyWidthPx = it.width
                keyHeightPx = it.height
            }
            .onGloballyPositioned { coordinates ->
                keyPositionXPx = coordinates.positionInWindow().x
                accentStrip.keyLeft = coordinates.positionOnScreen().x
                placement.coordinates = coordinates
            }
            .then(if (dictusColors.keyShadow) Modifier.shadow(elevation = 1.dp, shape = shape) else Modifier)
            .clip(shape)
            .background(backgroundColor)
            .then(capsLockUnderline)
            .semantics { keyPressed = isPressed },
        contentAlignment = Alignment.Center,
    ) {
        if (key.type == KeyType.RETURN) {
            // A glyph for the field's action in every language, as iOS draws an SF Symbol on
            // iPhone (#280, iOS #1023): white on the blue key; the word stays the spoken label.
            Icon(
                painter = painterResource(returnKeyIcon(returnKeyRole)),
                contentDescription = key.label,
                tint = returnGlyphColor(returnKeyRole, dictusColors),
                modifier = Modifier.size(22.dp).alpha(labelAlpha),
            )
        } else if (shiftOnGlyph != null) {
            // The iOS light keyboard's shift (#498): iOS `shift.fill` tinted `shiftTint` for shift
            // and caps lock, `shift` in the label color at rest (KeyView.setupShift).
            Icon(
                painter = painterResource(shiftGlyphIcon(isShifted)),
                contentDescription = key.label,
                tint = if (isShifted) shiftOnGlyph else keyLabelColor,
                modifier = Modifier.size(22.dp).alpha(labelAlpha),
            )
        } else {
            Text(
                text = displayLabel,
                color = keyLabelColor,
                fontSize = fontSize,
                fontFamily = keyLabelFontFamily(displayLabel),
                textAlign = TextAlign.Center,
                modifier = Modifier.alpha(labelAlpha),
            )
        }

        // Character preview popup (like Gboard) — shown on touch-down
        if (showPreviewPopup) {
            Popup(
                popupPositionProvider = previewPosition,
                properties = PREVIEW_POPUP_PROPERTIES,
            ) {
                Box(
                    modifier = Modifier
                        .size(width = previewWidth, height = popupHeight + with(density) { popupTailPx.toDp() })
                        .shadow(elevation = 4.dp, shape = previewShape)
                        .clip(previewShape)
                        .background(LocalDictusColors.current.keyBackground),
                ) {
                    Box(
                        modifier = Modifier.size(width = previewWidth, height = popupHeight).testTag(KEY_PREVIEW_BUBBLE_TAG),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = previewLabel,
                            color = keyLabelColor,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = keyLabelFontFamily(previewLabel),
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }

        if (showAccentPopup && !shownAccents.isNullOrEmpty()) {
            // The strip's outline and its tail onto the key (#560), in a window that takes no
            // touch, as the preview's: a second finger on a key beside the held one reaches the
            // keyboard. Added first, it is drawn below the strip's own window, which takes the
            // touches on its cells as before.
            Popup(
                popupPositionProvider = accentOutlinePosition,
                properties = PREVIEW_POPUP_PROPERTIES,
            ) {
                Box(
                    modifier = Modifier
                        .size(with(density) { accentOutlineWidthPx.toDp() }, with(density) { (accentStripHeightPx + popupTailPx).toDp() })
                        .shadow(elevation = 8.dp, shape = accentShape)
                        .clip(accentShape)
                        .background(LocalDictusColors.current.keyBackground)
                        .testTag(ACCENT_OUTLINE_TAG),
                )
            }
            Popup(
                popupPositionProvider = accentPosition,
                properties = PopupProperties(clippingEnabled = false),
            ) {
                val stripRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
                AccentPopup(
                    // The finger is read against the cells, inside the strip's insets.
                    cellsModifier = Modifier.onGloballyPositioned {
                        accentStrip.left = it.positionOnScreen().x
                        accentStrip.width = it.size.width.toFloat()
                        accentStrip.rtl = stripRtl
                    },
                    accents = shownAccents,
                    cellWidth = with(density) { accentCellWidthPx.toDp() },
                    cellHeight = popupOptionHeight,
                    highlightedIndex = highlightedAccentIndex,
                    onAccentSelected = { accent ->
                        showAccentPopup = false
                        isPressed = false
                        highlightedAccentIndex = null
                        val pick = { currentOnAccentSelected.value?.invoke(accent); Unit }
                        letterShift?.type(heldLetter, pick) ?: pick()
                    },
                )
            }
        }
    }
}

/**
 * The color of a key when no finger is on it. Caps lock comes before shift, since caps lock also
 * sets [isShifted]. The return key is blue only for a field that acts, as on iOS
 * (`KeyView.restingColor`); otherwise it is a special key.
 */
internal fun releasedKeyBackground(
    type: KeyType,
    isShifted: Boolean,
    isCapsLock: Boolean,
    returnKeyRole: ReturnKeyRole,
    colors: DictusColorScheme,
): Color = when {
    type == KeyType.SHIFT && isCapsLock -> colors.capsLockBackground
    type == KeyType.SHIFT && isShifted -> colors.shiftOnBackground
    type == KeyType.CHARACTER || type == KeyType.SPACE -> colors.keyBackground
    type == KeyType.RETURN && returnKeyRole.isAction -> colors.returnActionBackground
    else -> colors.keySpecialBackground
}

/** The return glyph: white on the blue key, the label color on a plain one (iOS `returnGlyphColor`). */
internal fun returnGlyphColor(role: ReturnKeyRole, colors: DictusColorScheme): Color =
    if (role.isAction) Color.White else colors.keyLabel

/** The shift arrow of a theme that draws one: filled while shift or caps lock is on, its outline at rest. */
internal fun shiftGlyphIcon(isShifted: Boolean): Int =
    if (isShifted) R.drawable.ic_shift_filled else R.drawable.ic_shift_outline

/** The glyph for each return key role, iOS `ReturnKeyStyle.symbol` in Material icons. */
internal fun returnKeyIcon(role: ReturnKeyRole): Int = when (role) {
    ReturnKeyRole.NEWLINE -> R.drawable.ic_keyboard_return
    ReturnKeyRole.SEND -> R.drawable.ic_return_send
    ReturnKeyRole.GO -> R.drawable.ic_return_go
    ReturnKeyRole.SEARCH -> R.drawable.ic_search
    ReturnKeyRole.DONE -> R.drawable.ic_check
    ReturnKeyRole.NEXT -> R.drawable.ic_return_next
}

/**
 * The font of a key's glyph, on the key, in its preview bubble and in the accent strip: the system
 * font (Roboto) for a digit, else null, which leaves the theme's DM Sans. DM Sans draws a 0 that
 * reads as an O and has no alternate zero (#501). Pierre chose the digits only (08/12 for the
 * number row, #135; every page since #501); iOS draws every key in the system font
 * (Theme.swift:318-324, KeyView.swift:119-133), so letters and symbols in DM Sans are a deliberate
 * difference. A page key such as 123 is a name, not a digit, and keeps DM Sans.
 */
internal fun keyLabelFontFamily(label: String): FontFamily? =
    if (label.length == 1 && label[0] in '0'..'9') FontFamily.Default else null
