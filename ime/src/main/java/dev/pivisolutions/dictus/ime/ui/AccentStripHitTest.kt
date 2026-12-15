package dev.pivisolutions.dictus.ime.ui

import androidx.compose.runtime.staticCompositionLocalOf
import kotlin.math.floor

/**
 * The accent strip reads the finger against the strip as laid out (#311), on while its debug
 * switch is on. Off, it reads it against geometry the key computed at its first composition,
 * before the keyboard window had its width: on the Pixel 4 screen the picked cell moved every 74 px
 * while the cells are drawn 121 px wide, and past the right end nothing was picked.
 */
val LocalAccentStripHitTest = staticCompositionLocalOf { false }

/**
 * Where the accent strip of a held key is on screen, written by the strip's layout and read by the
 * key's gesture. The strip is a popup, another window, so both sides use screen coordinates.
 * Plain fields: the gesture reads them per pointer event and nothing redraws when they change.
 */
internal class AccentStripBounds {
    /** The held key's drawn left edge. */
    var keyLeft = 0f

    /** The strip's left edge; 0 width while no strip is laid out. */
    var left = 0f
    var width = 0f

    /** The strip is laid out right to left (an RTL system locale): its first accent is drawn rightmost. */
    var rtl = false
}

/**
 * The index of the accent under a finger at [x] on a strip of [count] equal cells spanning [left]
 * to [left] + [width], or null for none. With [rtl] the strip draws its first accent at the right
 * end, so the index counts from there: the accent picked is always the one drawn under the finger.
 *
 * Up to one cell past either end keeps the end accent, and further out picks none, as iOS: its
 * selection box is the strip grown by one cell on each side, and a point inside it is clamped to
 * the first or last cell (`LongPressController.longPressTouchPoint`, getdictus/dictus-ios
 * develop, `DictusKeyboard/Vendored/Controllers/LongPressController.swift:352-393`). iOS then
 * hit-tests the strip as laid out (`indexPathForItem(at:)`, line 429), whatever its direction.
 */
internal fun accentIndexAt(x: Float, left: Float, width: Float, count: Int, rtl: Boolean = false): Int? {
    if (count <= 0 || width <= 0f) return null
    val cell = when (val drawn = floor((x - left) / (width / count)).toInt()) {
        in 0 until count -> drawn
        -1 -> 0
        count -> count - 1
        else -> return null
    }
    return if (rtl) count - 1 - cell else cell
}
