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
            // Again after a carry: the word carried past the last space may still not fit with
            // this character, which then starts a row of its own.
            while (!isSpace && x.last() + advance > wrapWidth && i > rowStart) {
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

/** The outcome of moving the cursor by rows. */
internal sealed interface RowMove {
    /** The cursor goes to UTF-16 [offset] of the text; [goalX] is the place it aims to keep. */
    data class Target(val offset: Int, val goalX: Float) : RowMove

    /** Already on the text's first row going up, or its last going down: the cursor stays. */
    data object Edge : RowMove

    /**
     * The rows needed are not known for sure: a line cut by the edge of a partial extraction, or
     * longer than the layout budget. The editor resolves the move (DPAD).
     */
    data object Unresolved : RowMove
}

/**
 * The field's text for moves by rows within one trackpad gesture: read once, then each hard line
 * (paragraph) the cursor passes through is laid out once and kept, so a row step costs a lookup
 * (#567 review). Only complete hard lines are laid out: one cut by the edge of a partial
 * extraction ([knowsStart] / [knowsEnd] false), or longer than [maxParagraphUtf16], is
 * [RowMove.Unresolved], never guessed.
 *
 * [knowsStart] / [knowsEnd]: the text starts (ends) where the document does, so a move past its
 * first (last) row is an [RowMove.Edge].
 */
internal class TrackpadRowText(
    private val text: CharSequence,
    private val knowsStart: Boolean,
    private val knowsEnd: Boolean,
    private val maxParagraphUtf16: Int = MAX_PARAGRAPH_UTF16,
) {
    /** A complete hard line, [start] to [end] (its line break excluded); [nextStart] after it. */
    private class Paragraph(val start: Int, val end: Int, val nextStart: Int?)

    private var wrapWidth = Float.NaN
    private val layouts = HashMap<Int, TrackpadTextLayout>()

    /** Hard lines laid out so far in this gesture (for the tests: each only once). */
    val layoutCount: Int get() = layouts.size

    val length: Int get() = text.length

    /**
     * The complete hard line holding UTF-16 [offset], or null when it is cut by the text's edge
     * without that edge being the document's, or is longer than the budget. The scan for its
     * breaks stops at the budget too.
     */
    private fun paragraphAt(offset: Int): Paragraph? {
        // Inside a CRLF break: no character boundary there.
        if (offset in 1 until text.length && text[offset - 1] == '\r' && text[offset] == '\n') return null
        var start = offset
        while (start > 0 && !isBreak(text[start - 1])) {
            if (offset - start >= maxParagraphUtf16) return null
            start--
        }
        if (start == 0 && !knowsStart) return null
        var lineBreak = offset
        while (lineBreak < text.length && !isBreak(text[lineBreak])) {
            if (lineBreak - start >= maxParagraphUtf16) return null
            lineBreak++
        }
        if (lineBreak == text.length && !knowsEnd) return null
        val nextStart = when {
            lineBreak == text.length -> null
            text[lineBreak] == '\r' && lineBreak + 1 < text.length && text[lineBreak + 1] == '\n' -> lineBreak + 2
            else -> lineBreak + 1
        }
        return Paragraph(start, lineBreak, nextStart)
    }

    /** Where the hard line before the one starting at [start] ends: before its CRLF, CR or LF. */
    private fun previousLineEnd(start: Int): Int =
        if (start >= 2 && text[start - 1] == '\n' && text[start - 2] == '\r') start - 2 else start - 1

    /** A hard line break, as the row layout reads one: LF, CR, or the two as CRLF. */
    private fun isBreak(c: Char) = c == '\n' || c == '\r'

    private fun layoutOf(paragraph: Paragraph, width: (CharSequence) -> Float): TrackpadTextLayout =
        layouts.getOrPut(paragraph.start) {
            TrackpadTextLayout(text.subSequence(paragraph.start, paragraph.end), wrapWidth, width)
        }

    /**
     * Moves the cursor at UTF-16 [cursor] by [delta] rows (negative: up), keeping its place along
     * the row at [goalX] (its own when null) as closely as the target row allows: at that row's
     * end when the row is shorter, as iOS and Apple's trackpad keep their x across short lines. A
     * move past the first or last row stops at it.
     */
    fun move(cursor: Int, delta: Int, goalX: Float?, wrapWidth: Float, width: (CharSequence) -> Float): RowMove {
        if (cursor !in 0..text.length || delta == 0) return RowMove.Unresolved
        if (wrapWidth != this.wrapWidth) {
            layouts.clear()
            this.wrapWidth = wrapWidth
        }
        var paragraph = paragraphAt(cursor) ?: return RowMove.Unresolved
        var layout = layoutOf(paragraph, width)
        val position = layout.positionOf(cursor - paragraph.start) ?: return RowMove.Unresolved
        val sourceRow = layout.rowOf(position)
        val x = goalX ?: layout.xOf(position)

        var row = sourceRow
        var remaining = delta
        var moved = false
        while (remaining != 0) {
            val target = row + remaining
            if (target in layout.rows.indices) {
                row = target
                moved = true
                break
            }
            if (target < 0) {
                if (paragraph.start == 0) { // the document's first line (knowsStart)
                    moved = moved || row != 0
                    row = 0
                    break
                }
                remaining += row + 1
                paragraph = paragraphAt(previousLineEnd(paragraph.start)) ?: return RowMove.Unresolved
                layout = layoutOf(paragraph, width)
                row = layout.rows.size - 1
            } else {
                val next = paragraph.nextStart
                if (next == null) { // the document's last line (knowsEnd)
                    moved = moved || row != layout.rows.size - 1
                    row = layout.rows.size - 1
                    break
                }
                remaining -= layout.rows.size - row
                paragraph = paragraphAt(next) ?: return RowMove.Unresolved
                layout = layoutOf(paragraph, width)
                row = 0
            }
            moved = true
        }
        if (!moved) return RowMove.Edge
        val targetPosition = layout.rows[row].nearest(x)
        return RowMove.Target(paragraph.start + layout.utf16[targetPosition], x)
    }

    companion object {
        /**
         * The longest hard line laid out, in UTF-16 units: one layout measures each of its
         * characters once (a few ms on a Pixel 4 at this size); a longer paragraph takes DPAD.
         */
        const val MAX_PARAGRAPH_UTF16 = 4096
    }
}
