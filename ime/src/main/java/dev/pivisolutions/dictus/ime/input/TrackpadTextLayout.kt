package dev.pivisolutions.dictus.ime.input

import android.icu.text.BreakIterator
import java.util.Locale

/*
 * The space-bar trackpad's text layout, for moving the cursor up and down by rows (#567).
 *
 * Ported from Dictus iOS `DictusCore/Sources/DictusCore/TrackpadCursor.swift` (develop), itself
 * ported from Hex (https://github.com/anomalyco/hex, branch dev,
 * ios/HEXShared/FullKeyboard/TrackpadCursor.swift as of 50e3464), MIT License,
 * Copyright (c) 2026 Christopher Langton, credited in Settings > Licences. Ported: `Layout`,
 * `Row`, `nearest`, the wrap rule and `wrapWidth`. Not ported: the speed gain and the
 * host-context bookkeeping (`State`, `catchUp`), which iOS needs because its keyboard never learns
 * the cursor's absolute offset; Android's `InputConnection` gives it.
 */

/**
 * The width of a field's text: the keyboard's width less [marginsPx], at least [minimumPx], as
 * iOS (`TrackpadCursor.wrapWidth(forWidth:)`: 40 pt less, at least 120 pt).
 */
internal fun trackpadWrapWidth(keyboardWidthPx: Float, marginsPx: Float, minimumPx: Float): Float =
    maxOf(minimumPx, keyboardWidthPx - marginsPx)

/** Whether a user-perceived character ends a line. */
private fun CharSequence.isLineBreak(): Boolean = any { it == '\n' || it == '\r' || it == ' ' || it == ' ' }

/**
 * [text] laid out in rows as a text field most likely shows it: lines wrapped at [wrapWidth]
 * after the last space that fits (mid-word only for a word wider than a row), each character as
 * wide as [width] says. Positions are indexes of user-perceived characters (graphemes), from 0
 * to [count]; [utf16] turns one into the UTF-16 offset an editor speaks.
 */
internal class TrackpadTextLayout(
    text: CharSequence,
    val wrapWidth: Float,
    width: (CharSequence) -> Float,
) {
    /** One row: a line, or the part of one the field wraps onto a row. */
    class Row(
        /** The row's first character and the one after its last (a line break isn't in it). */
        val start: Int,
        val end: Int,
        /** The line goes on in the next row: the field wraps it here. */
        val wraps: Boolean,
        /** Where the cursor sits before each character from [start] through [end]. */
        val x: FloatArray,
    ) {
        val width: Float get() = x.last()

        /**
         * The cursor position in this row nearest [point]. A row that wraps stops before its
         * last character (the space it wraps at): its end is where the next row starts, which
         * a field shows on that next row.
         */
        fun nearest(point: Float): Int {
            val last = if (wraps && x.size > 1) x.size - 2 else x.size - 1
            var low = 0
            var high = last
            while (low < high) {
                val mid = (low + high) / 2
                if (x[mid] < point) low = mid + 1 else high = mid
            }
            if (low > 0 && point - x[low - 1] <= x[low] - point) low -= 1
            return start + low
        }
    }

    /** The UTF-16 offset of each character boundary, [count] + 1 of them. */
    val utf16: IntArray

    val rows: List<Row>

    val count: Int get() = utf16.size - 1

    init {
        val string = text.toString()
        val iterator = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(string) }
        val boundaries = ArrayList<Int>(string.length + 1)
        var boundary = iterator.first()
        while (boundary != BreakIterator.DONE) {
            boundaries += boundary
            boundary = iterator.next()
        }
        if (boundaries.isEmpty()) boundaries += 0
        utf16 = boundaries.toIntArray()
        val characters = List(utf16.size - 1) { string.subSequence(utf16[it], utf16[it + 1]) }

        val laidOut = ArrayList<Row>()
        var lineStart = 0
        while (lineStart <= characters.size) {
            var lineEnd = lineStart
            while (lineEnd < characters.size && !characters[lineEnd].isLineBreak()) lineEnd++
            wrap(characters, lineStart, lineEnd, width, laidOut)
            lineStart = lineEnd + 1
        }
        rows = laidOut
    }

    /** A line broken into rows as a text view breaks it, with spaces hanging past the edge. */
    private fun wrap(
        characters: List<CharSequence>,
        start: Int,
        end: Int,
        width: (CharSequence) -> Float,
        into: MutableList<Row>,
    ) {
        var rowStart = start
        val x = ArrayList<Float>().apply { add(0f) }
        var lastBreak: Int? = null
        for (i in start until end) {
            val character = characters[i]
            val advance = width(character)
            val isSpace = character.all { it.isWhitespace() }
            if (!isSpace && x.last() + advance > wrapWidth && i > rowStart) {
                val cut = lastBreak?.takeIf { it > rowStart } ?: i
                val kept = cut - rowStart
                into += Row(rowStart, cut, wraps = true, x = x.subList(0, kept + 1).toFloatArray())
                val offset = x[kept]
                val carried = x.subList(kept, x.size).map { it - offset }
                x.clear()
                x.addAll(carried)
                rowStart = cut
                lastBreak = null
            }
            x += x.last() + advance
            if (isSpace) lastBreak = i + 1
        }
        into += Row(rowStart, end, wraps = false, x = x.toFloatArray())
    }

    /** The row a cursor position is in: at a wrap, the row after (where a field shows it). */
    fun rowOf(position: Int): Int {
        var low = 0
        var high = rows.size - 1
        while (low < high) {
            val mid = (low + high + 1) / 2
            if (rows[mid].start <= position) low = mid else high = mid - 1
        }
        return low
    }

    /** The character position at UTF-16 [offset], or null when it falls inside a character. */
    fun positionOf(offset: Int): Int? = utf16.binarySearch(offset).takeIf { it >= 0 }

    /** Where the cursor at [position] sits along its row. */
    fun xOf(position: Int): Float {
        val row = rows[rowOf(position)]
        return row.x[position - row.start]
    }
}

/** The outcome of moving the cursor by rows in a window of text. */
internal sealed interface RowMove {
    /**
     * The cursor goes to UTF-16 [offset] of the window; [goalX] is the place it aims to keep.
     * [lastRow]: the target is on the window's last row, complete only if the window ends the text.
     */
    data class Target(val offset: Int, val goalX: Float, val lastRow: Boolean = false) : RowMove

    /** Already on the window's first row (or last): nothing above (or below) in the window. */
    data object PastStart : RowMove
    data object PastEnd : RowMove

    /** The window does not show enough of the text around the cursor to lay its rows out. */
    data object Unresolved : RowMove
}

/**
 * Moves the cursor at UTF-16 [cursor] of [text] by [delta] rows (negative: up), keeping its place
 * along the row at [goalX] (its own when null) as closely as the target row allows: at that row's
 * end when the row is shorter, as iOS and Apple's trackpad keep their x across short lines. A move
 * past the first or last row stops at it.
 *
 * [atTextStart] / [atTextEnd]: the window starts (ends) where the text does. Otherwise its first
 * (last) line may be cut, so its rows are unknown: the window is cut at the first line break
 * before the cursor (the last one after it), and a move into what was cut is [RowMove.Unresolved].
 */
internal fun moveByRows(
    text: CharSequence,
    cursor: Int,
    delta: Int,
    goalX: Float?,
    atTextStart: Boolean,
    atTextEnd: Boolean,
    wrapWidth: Float,
    width: (CharSequence) -> Float,
): RowMove {
    if (cursor !in 0..text.length || delta == 0) return RowMove.Unresolved
    // Cut on the raw text: a line break always ends a character, whatever comes before it.
    val start = if (atTextStart) {
        0
    } else {
        (0 until cursor).firstOrNull { text[it] == '\n' }?.plus(1) ?: return RowMove.Unresolved
    }
    val lineBreakAfter = if (atTextEnd) null else (cursor until text.length).lastOrNull { text[it] == '\n' }
    // A CRLF break is cut before its CR, so the last line keeps no half of it.
    val end = lineBreakAfter?.let { if (it > cursor && text[it - 1] == '\r') it - 1 else it } ?: text.length
    // No line break after the cursor in a window cut short: its last row may wrap differently.
    val lastRowCut = !atTextEnd && lineBreakAfter == null

    val layout = TrackpadTextLayout(text.subSequence(start, end), wrapWidth, width)
    val position = layout.positionOf(cursor - start) ?: return RowMove.Unresolved
    val row = layout.rowOf(position)
    val lastRow = layout.rows.size - 1
    if (lastRowCut && row == lastRow) return RowMove.Unresolved

    var target = row + delta
    if (target < 0) {
        if (!atTextStart) return RowMove.Unresolved
        if (row == 0) return RowMove.PastStart
        target = 0
    } else if (target > lastRow) {
        if (!atTextEnd) return RowMove.Unresolved
        if (row == lastRow) return RowMove.PastEnd
        target = lastRow
    }
    if (lastRowCut && target == lastRow) return RowMove.Unresolved

    val x = goalX ?: layout.xOf(position)
    val targetPosition = layout.rows[target].nearest(x)
    return RowMove.Target(start + layout.utf16[targetPosition], x, lastRow = target == lastRow)
}
