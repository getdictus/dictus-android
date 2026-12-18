package dev.pivisolutions.dictus.ime.input

import android.icu.text.BreakIterator
import android.view.KeyEvent
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import java.util.Locale
import kotlin.math.abs

/** Converts cumulative horizontal pointer travel into discrete cursor steps. */
class TrackpadMotionAccumulator(
    private val characterDistancePx: Float,
) {
    init {
        require(characterDistancePx > 0f) { "characterDistancePx must be positive" }
    }

    private var consumedPositionPx = 0f

    fun start(positionPx: Float) {
        consumedPositionPx = positionPx
    }

    fun moveTo(positionPx: Float): Int {
        val steps = ((positionPx - consumedPositionPx) / characterDistancePx).toInt()
        if (steps != 0) consumedPositionPx += steps * characterDistancePx
        return steps
    }
}

/** Returns a UTF-16 offset moved by whole user-perceived characters, or null at a window edge. */
internal fun cursorOffsetByGraphemes(text: CharSequence, start: Int, delta: Int): Int? {
    if (start !in 0..text.length) return null
    val iterator = BreakIterator.getCharacterInstance(Locale.ROOT).apply {
        setText(text.toString())
    }
    var offset = start
    repeat(abs(delta)) {
        offset = if (delta > 0) iterator.following(offset) else iterator.preceding(offset)
        if (offset == BreakIterator.DONE) return null
    }
    return offset
}

/**
 * Moves the editor cursor by whole characters for the space-bar trackpad, reading only a bounded
 * window of text around it, as iOS reads only `documentContextBeforeInput` / `AfterInput`
 * (dictus-ios `DictusKeyboardBridge.swift:442-445`).
 *
 * WHY state: `getTextBeforeCursor` / `getTextAfterCursor` are bounded but carry no absolute offset,
 * which `setSelection` needs. The offset is this trackpad's own last target, kept within one gesture
 * (the service calls [forget] when the space bar arms) while the editor echoes it back through
 * [onSelectionChanged]. Any other selection report, or a failed move, drops it, and the next move
 * reads it again with `getExtractedText`, the whole text (#547: a 25k-char
 * field cost twice as much per move as a 3k one). The same expected-selection bookkeeping as AOSP
 * LatinIME's `RichInputConnection`.
 *
 * Up and down ([moveByRows], #567), the text around the cursor is laid out in rows as the field
 * most likely shows it ([TrackpadTextLayout], ported from iOS) and the cursor goes to the row above
 * or below, keeping its place along the row.
 *
 * Editors that decline extraction or selection updates receive directional key events as a
 * compatibility fallback.
 */
class TrackpadCursor {
    /** Absolute collapsed cursor after this trackpad's last move, or -1 when unknown. */
    private var cursor = -1

    /** Targets set by this trackpad that the editor has not reported yet, oldest first. */
    private val pending = ArrayDeque<Int>()

    /** Mirrors `onUpdateSelection`: keeps the cursor only while the editor echoes our moves. */
    fun onSelectionChanged(selStart: Int, selEnd: Int) {
        val echoed = if (selStart == selEnd) pending.indexOf(selEnd) else -1
        when {
            // Editors may report late or skip intermediate targets: drop every older one too.
            echoed >= 0 -> repeat(echoed + 1) { pending.removeFirst() }
            pending.isEmpty() && selStart == selEnd && selEnd == cursor -> Unit
            else -> forget()
        }
    }

    /**
     * Where along its row the cursor aims to stay while it moves up and down, or null: set by the
     * first move by rows, kept across rows shorter than it, dropped by a move along a row.
     */
    private var goalX: Float? = null

    /** Forgets the cursor, for a new editor or a selection this trackpad did not make. */
    fun forget() {
        cursor = -1
        pending.clear()
        goalX = null
    }

    /** Moves the cursor by [delta] characters; true when the editor accepted the move. */
    fun moveBy(inputConnection: InputConnection, delta: Int): Boolean {
        if (delta == 0) return false
        goalX = null
        // An editor that never reports selections: start again from a full read.
        if (pending.size >= MAX_PENDING) forget()

        val target = runCatching {
            val window = (if (cursor >= 0) boundedWindow(inputConnection, cursor) else null)
                ?: extractedWindow(inputConnection)
                ?: return@runCatching null
            window.target(delta)
        }.getOrNull()
        if (target != null) {
            // Recorded before the call: an in-process editor can report the move from inside it.
            cursor = target
            pending.addLast(target)
            if (runCatching { inputConnection.setSelection(target, target) }.getOrDefault(false)) {
                return true
            }
        }
        forget()

        val keyCode = if (delta < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
        var handled = true
        repeat(abs(delta)) {
            handled = inputConnection.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode)) && handled
            handled = inputConnection.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode)) && handled
        }
        return handled
    }

    /**
     * Moves the cursor by [delta] rows (negative: up), as iOS's trackpad moves its point up and
     * down: to the nearest place in the row above or below, at the row's end when that row is
     * shorter, and not past the text's first or last row. True when the move was handled (also
     * when the cursor was already on the first or last row).
     *
     * [beforeMove] runs once, right before the editor is asked to move the cursor (a selection or
     * DPAD keys), and not when the cursor is already on the first or last row: a move that
     * changes nothing keeps the undo offers the service would otherwise withdraw.
     */
    fun moveByRows(
        inputConnection: InputConnection,
        delta: Int,
        metrics: TrackpadTextMetrics,
        beforeMove: () -> Unit = {},
    ): Boolean {
        if (delta == 0) return false
        if (pending.size >= MAX_PENDING) forget()

        val resolved = runCatching {
            // The bounded window first; when it cuts the lines it needs, the whole text.
            (if (cursor >= 0) boundedRowWindow(inputConnection, cursor) else null)
                ?.let { it to it.move(delta, goalX, metrics) }
                ?.takeIf { it.second != RowMove.Unresolved }
                ?: extractedRowWindow(inputConnection)?.let { it to it.move(delta, goalX, metrics) }
        }.getOrNull()
        val window = resolved?.first
        when (val move = resolved?.second) {
            is RowMove.Target -> if (
                // The last row of an extraction that may stop mid-line: only if the text ends there.
                !move.lastRow || window!!.endsText || !window.endAssumed ||
                runCatching { window.reachesEnd(inputConnection) }.getOrDefault(false)
            ) {
                val target = (window!!.start + move.offset).toInt()
                cursor = target
                pending.addLast(target)
                beforeMove()
                if (runCatching { inputConnection.setSelection(target, target) }.getOrDefault(false)) {
                    goalX = move.goalX
                    return true
                }
                forget()
                return sendDpadRows(inputConnection, delta)
            }
            // On the first row: nothing above, the cursor stays (a DPAD up would take it to the
            // text's start in a framework EditText).
            RowMove.PastStart -> return true
            // On the last row of a window that may not hold the text's end: ask the editor.
            RowMove.PastEnd -> if (window!!.endsText || runCatching { window.reachesEnd(inputConnection) }.getOrDefault(false)) {
                return true
            }
            RowMove.Unresolved, null -> Unit
        }
        forget()
        beforeMove()
        return sendDpadRows(inputConnection, delta)
    }

    private fun sendDpadRows(inputConnection: InputConnection, delta: Int): Boolean {
        val keyCode = if (delta < 0) KeyEvent.KEYCODE_DPAD_UP else KeyEvent.KEYCODE_DPAD_DOWN
        var handled = true
        repeat(abs(delta)) {
            handled = inputConnection.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode)) && handled
            handled = inputConnection.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode)) && handled
        }
        return handled
    }

    /**
     * Text around the cursor for a move by rows: [start] its absolute offset, [cursor] the cursor
     * within it, [startsText] / [endsText] whether it reaches the text's start or end for sure.
     * [endAssumed]: laid out as if it ended the text (an extraction, which framework editors give
     * whole); a move past its last row is checked with the editor before it is refused.
     */
    private class RowWindow(
        val text: CharSequence,
        val start: Long,
        val cursor: Int,
        val startsText: Boolean,
        val endsText: Boolean,
        val endAssumed: Boolean = false,
    ) {
        fun move(delta: Int, goalX: Float?, metrics: TrackpadTextMetrics): RowMove = moveByRows(
            text = text,
            cursor = cursor,
            delta = delta,
            goalX = goalX,
            atTextStart = startsText,
            atTextEnd = endsText || endAssumed,
            wrapWidth = metrics.wrapWidth,
            width = metrics.width,
        )

        /** Nothing follows the window: the editor has no more text after it. */
        fun reachesEnd(inputConnection: InputConnection): Boolean {
            val after = text.length - cursor
            val read = inputConnection.getTextAfterCursor(after + 1, 0) ?: return false
            return read.length <= after
        }
    }

    private fun boundedRowWindow(inputConnection: InputConnection, cursor: Int): RowWindow? {
        val before = inputConnection.getTextBeforeCursor(WINDOW_UTF16_UNITS, 0) ?: return null
        val after = inputConnection.getTextAfterCursor(WINDOW_UTF16_UNITS, 0) ?: return null
        if (before.length > cursor) return null
        return RowWindow(
            text = StringBuilder(before.length + after.length).append(before).append(after),
            start = (cursor - before.length).toLong(),
            cursor = before.length,
            startsText = before.length == cursor,
            endsText = after.length < WINDOW_UTF16_UNITS,
        )
    }

    private fun extractedRowWindow(inputConnection: InputConnection): RowWindow? {
        val extracted = inputConnection.getExtractedText(ExtractedTextRequest(), 0) ?: return null
        val text = extracted.text ?: return null
        if (extracted.selectionEnd !in 0..text.length) return null
        return RowWindow(
            text = text,
            start = extracted.startOffset.coerceAtLeast(0).toLong(),
            cursor = extracted.selectionEnd,
            // A partial extraction (startOffset > 0) may start mid-line: its first line is cut.
            startsText = extracted.startOffset <= 0,
            endsText = false,
            endAssumed = true,
        )
    }

    /** Text around the cursor, [start] its absolute offset, [cursor] the cursor within it. */
    private class TextWindow(val text: CharSequence, val start: Long, val cursor: Int) {
        /** The absolute target, or null when the editor has to resolve the move itself. */
        fun target(delta: Int): Int? {
            val relativeTarget = cursorOffsetByGraphemes(text, cursor, delta) ?: return null
            // A window edge may cut through a grapheme in the complete document. DPAD events
            // let the editor resolve that boundary safely (and are harmless at true document ends).
            if (relativeTarget == 0 || relativeTarget == text.length) return null
            return (start + relativeTarget).toInt()
        }
    }

    private fun boundedWindow(inputConnection: InputConnection, cursor: Int): TextWindow? {
        val before = inputConnection.getTextBeforeCursor(WINDOW_UTF16_UNITS, 0) ?: return null
        val after = inputConnection.getTextAfterCursor(WINDOW_UTF16_UNITS, 0) ?: return null
        if (before.length > cursor) return null
        // A window that starts mid-text can change how its first characters group (a cut through
        // a run of flags pairs the wrong regional indicators). Segment from just after its first
        // whitespace: from there on, character boundaries no longer depend on the text before.
        val safeStart = if (before.length == cursor) {
            0
        } else {
            before.indexOfFirst { it.isWhitespace() }.takeIf { it >= 0 }?.plus(1) ?: return null
        }
        return TextWindow(
            text = StringBuilder(before.length - safeStart + after.length)
                .append(before, safeStart, before.length)
                .append(after),
            start = (cursor - before.length + safeStart).toLong(),
            cursor = before.length - safeStart,
        )
    }

    private fun extractedWindow(inputConnection: InputConnection): TextWindow? {
        val extracted = inputConnection.getExtractedText(ExtractedTextRequest(), 0) ?: return null
        val text = extracted.text ?: return null
        if (extracted.selectionEnd !in 0..text.length) return null
        return TextWindow(text, extracted.startOffset.coerceAtLeast(0).toLong(), extracted.selectionEnd)
    }

    companion object {
        /** Up or down travel, in dp, for one row: about a 16 sp line, as iOS moves at the text's scale. */
        const val ROW_DISTANCE_DP = 20f

        /** The field's margins left and right, iOS's `lineMargins` (40 pt). */
        const val LINE_MARGINS_DP = 40f

        /** The narrowest field the layout assumes, iOS's 120 pt. */
        const val MIN_WRAP_WIDTH_DP = 120f

        /** The text size the layout measures with: a body text field's (Material bodyLarge). */
        const val TEXT_SIZE_SP = 16f

        /**
         * UTF-16 units read on each side of the cursor. A pointer event moves a few characters
         * (one per 8 dp of travel, one event per frame), far under this even for long emoji
         * sequences; a move past the window takes the DPAD fallback.
         */
        const val WINDOW_UTF16_UNITS = 256

        /** Unechoed targets kept before the cursor is read again in full. */
        private const val MAX_PENDING = 32
    }
}

/**
 * How the trackpad lays out a field's text for moves by rows: [wrapWidth] the width a line wraps
 * at, [width] the advance of one user-perceived character, both in the same unit (px).
 */
class TrackpadTextMetrics(
    val wrapWidth: Float,
    val width: (CharSequence) -> Float,
)
