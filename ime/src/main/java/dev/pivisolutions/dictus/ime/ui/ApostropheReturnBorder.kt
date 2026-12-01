package dev.pivisolutions.dictus.ime.ui

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import dev.pivisolutions.dictus.ime.spatial.KeyPlacement

/**
 * Who takes a tap at the border between the AZERTY apostrophe key and Return (#443), ported from
 * getdictus/dictus-ios#1099 (`DictusCore/ApostropheReturnBorder.swift`).
 *
 * On the French AZERTY page the apostrophe key sits right above the left end of Return. A thumb
 * aiming at the apostrophe after « c » lands a little low and types a newline: « C⏎Est ».
 *
 * The rule: a touch Return's touch area took goes to the apostrophe when
 * - it lies under the apostrophe key's column (its touch area, gaps included),
 * - in the top [REACH] row pitches of Return's touch area (its half of the gap between the rows
 *   and the top of its key),
 * - and the word just before the cursor is one French elides before a vowel (`c`, `d`, `j`, `l`,
 *   `m`, `n`, `s`, `t`, `qu` and the words ending in it: `jusqu`, `lorsqu`, `puisqu`), in any case.
 *
 * WHY a rule that reads the text, and not a smaller Return: iOS measured that Apple's AZERTY types
 * Return at those points after « Bonjour », so moving the border for every word would swallow
 * Returns. After a lone « c » or « l », a newline is almost never what was meant.
 */
internal object ApostropheReturnBorder {
    /** How far down Return's touch area the apostrophe reaches, in row pitches from its top. */
    const val REACH = 0.25f

    /** The words French writes with an elided vowel, lowercased. */
    private val elidingWords = setOf("c", "d", "j", "l", "m", "n", "s", "t", "qu")

    /**
     * Whether the word right before the cursor is one French elides (`c`, `qu`, `jusqu`...), so an
     * apostrophe is what comes next. The word is the run of letters ending at the cursor.
     */
    fun expectsApostrophe(textBeforeCursor: CharSequence): Boolean {
        val word = textBeforeCursor.takeLastWhile { it.isLetter() }
        if (word.isEmpty() || word.length > 7) return false
        val lowered = word.toString().lowercase()
        return lowered in elidingWords || lowered.endsWith("qu")
    }

    /**
     * Whether a touch at [point] that Return took is the apostrophe's. [apostrophe] and
     * [returnKey] are the two keys' touch areas, all in the same coordinates. [textBeforeCursor]
     * is read only when the point is in the band, so a tap anywhere else costs no text read.
     */
    fun takesApostrophe(
        point: Offset,
        apostrophe: Rect,
        returnKey: Rect,
        rowPitch: Float,
        textBeforeCursor: () -> CharSequence,
    ): Boolean {
        if (rowPitch <= 0f || !returnKey.contains(point)) return false
        if (point.x < apostrophe.left || point.x >= apostrophe.right) return false
        if (point.y >= returnKey.top + REACH * rowPitch) return false
        return expectsApostrophe(textBeforeCursor())
    }
}

/**
 * The apostrophe key on screen, for Return's taps at their border (#443). The adaptive key
 * registers itself while it shows the apostrophe; Return asks [redirect] on each tap.
 *
 * WHY through a composition local: Return's gesture only knows its own key, and the text before
 * the cursor lives in the service. Null when the switch is off: Return then types Return.
 */
class ApostropheReturnTaps(private val textBeforeCursor: () -> CharSequence) {
    private var apostrophe: Registered? = null

    private class Registered(val placement: KeyPlacement, val area: KeyTouchArea, val press: () -> Unit)

    fun register(placement: KeyPlacement, area: KeyTouchArea, press: () -> Unit) {
        apostrophe = Registered(placement, area, press)
    }

    fun unregister(placement: KeyPlacement) {
        if (apostrophe?.placement === placement) apostrophe = null
    }

    /**
     * The apostrophe's press when Return's tap at [local] (in Return's touch area) is the
     * apostrophe's, else null.
     */
    internal fun redirect(returnPlacement: KeyPlacement, returnArea: KeyTouchArea, local: Offset, rowPitch: Float): (() -> Unit)? {
        val registered = apostrophe ?: return null
        val returnTarget = returnPlacement.target(returnArea) ?: return null
        val apostropheTarget = registered.placement.target(registered.area) ?: return null
        val moved = ApostropheReturnBorder.takesApostrophe(
            returnTarget.topLeft + local,
            apostropheTarget,
            returnTarget,
            rowPitch,
            textBeforeCursor,
        )
        return registered.press.takeIf { moved }
    }

    /** The key's touch area in window pixels: its drawn bounds grown by [area]. */
    private fun KeyPlacement.target(area: KeyTouchArea): Rect? = bounds()?.let {
        Rect(it.left - area.left, it.top - area.top, it.right + area.right, it.bottom + area.bottom)
    }
}

/** Null outside the keyboard and while the #443 switch is off. */
val LocalApostropheReturnTaps = staticCompositionLocalOf<ApostropheReturnTaps?> { null }
