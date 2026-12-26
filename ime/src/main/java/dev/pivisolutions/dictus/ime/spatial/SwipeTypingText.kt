// Ported from iOS `SwipeTypingText` (getdictus/dictus-ios develop 48acfa2c,
// DictusCore/Sources/DictusCore/SpatialDecoder/SwipeTypingText.swift, #948), itself after Hex
// (github.com/anomalyco/hex@b3a95517b7039e53591d640b5b461c2a62e35348, `SwipeTyping.needsSpace`,
// `slidTapReach`, `word(_:startsAndEndsWith:)`), MIT, Copyright (c) 2026 Christopher Langton
// (#432).
//
// The rules the first part of #432 needs: when a touch is a swipe, when it is a tap that slid,
// the space and the capital a swiped word goes in with. The capital after the swipe's own space
// follows Dictus's autocapitalization (`AutoCapitalization`), as iOS follows its own. What goes
// against a swiped word (`startsNextWord`) came with the third part, the bar's order (`barOrder`)
// with the fourth.
package dev.pivisolutions.dictus.ime.spatial

import dev.pivisolutions.dictus.ime.input.AutoCapMode
import dev.pivisolutions.dictus.ime.input.AutoCapitalization
import java.text.Normalizer
import kotlin.math.hypot

/** The text rules of swipe typing: when a swipe begins, and the space and capital of a swiped word. */
internal object SwipeTypingText {

    /**
     * The keyboard languages with a swipe model: Android ships `en.hextm`, `fr.hextm`, `es.hextm` and
     * `de.hextm` (iOS `SwipeTypingText.languages`, SwipeTypingText.swift:58-63).
     */
    val LANGUAGES = setOf("fr", "en", "es", "de")

    /**
     * How far (key units) a letter touch goes before it is a swipe.
     *
     * WHY in key units on each axis: a row is taller than a key is wide, so a slide to the key just
     * below would pass a width-only threshold. In key units the next key is 1 away straight across
     * or down and 1.12 on the staggered row's diagonal; 1.2 clears both.
     */
    const val SWIPE_REACH = 1.2

    /** How far (key units) a swipe may go from where it went down and still be a tap that slid, when it lifts on its key. */
    const val SLID_TAP_REACH = 1.6

    /** Whether a letter touch that went down at [start] and is now at [point] is a swipe. */
    fun isSwipe(start: KeyPoint, point: KeyPoint, pitchX: Double, pitchY: Double): Boolean =
        keyDistance(start, point, pitchX, pitchY)?.let { it > SWIPE_REACH } ?: false

    /** The distance between two points in key units; null without a geometry. */
    private fun keyDistance(start: KeyPoint, point: KeyPoint, pitchX: Double, pitchY: Double): Double? {
        if (pitchX <= 0 || pitchY <= 0) return null
        return hypot((point.x - start.x) / pitchX, (point.y - start.y) / pitchY)
    }

    /** Whether every point stays within [SLID_TAP_REACH] key units of the first: with a lift on its key, a tap dragged too far and back. */
    fun staysNearStart(points: List<KeyPoint>, pitchX: Double, pitchY: Double): Boolean {
        val first = points.firstOrNull() ?: return false
        return points.all { point -> keyDistance(first, point, pitchX, pitchY)?.let { it <= SLID_TAP_REACH } ?: false }
    }

    /** Whether [word] begins and ends on [letter]'s key ("pop" on p): an accented letter is on its base letter's key, ß on s. */
    fun startsAndEndsWith(word: String, letter: String): Boolean {
        fun base(character: Char): String {
            val lower = character.lowercase()
            if (lower == "ß") return "s"
            return Normalizer.normalize(lower, Normalizer.Form.NFD).take(1)
        }
        return word.length > 1 && base(word.first()) == letter.lowercase() && base(word.last()) == letter.lowercase()
    }

    /**
     * Whether a swiped word needs a space before it: unless the text before the cursor is empty or
     * ends in a space, a line break, an attachment (U+FFFC) or opening punctuation. A straight
     * quote opens when nothing or a space comes before it.
     */
    fun needsSpace(before: String?): Boolean {
        val last = before?.lastOrNull() ?: return false
        if (last.isWhitespace() || last == '￼' || last in OPENING) return false
        if (last == '"' || last == '\'') {
            val previous = before.dropLast(1).lastOrNull() ?: return false
            return !(previous.isWhitespace() || previous in OPENING)
        }
        return true
    }

    private val OPENING = setOf('(', '[', '{', '<', '«', '‹', '“', '‘', '„', '¿', '¡', '@', '#', '/')

    /**
     * What goes against a swiped word, as on Apple's keyboard: closing punctuation and brackets,
     * an apostrophe, a hyphen and a slash. Anything else tapped right after a swipe starts the next
     * word, after a space.
     */
    private val JOINERS = setOf(',', '.', '!', '?', ';', ':', ')', ']', '}', '\'', '’', '-', '/')

    /**
     * Whether [typed], tapped right after a swiped word, goes in after a space ("hello" then "w"
     * types "hello w") rather than against the word ("hello,").
     */
    fun startsNextWord(typed: String): Boolean {
        val first = typed.firstOrNull() ?: return false
        return first !in JOINERS && !first.isWhitespace()
    }

    /**
     * The word before a swipe's, lowercased as the model spells it, when only spaces come between
     * them: what the decoder weighs its pairs on. Null after punctuation or a line break.
     */
    fun previousWord(before: String?): String? {
        val text = before?.trimEnd(' ') ?: return null
        fun inWord(character: Char) = character.isLetter() || character == '\'' || character == '’'
        val last = text.lastOrNull() ?: return null
        if (!inWord(last)) return null
        return text.takeLastWhile(::inWord).lowercase().replace('’', '\'')
    }

    /**
     * Whether the swiped word starts with a capital: [shifted] is the keyboard's shift as the finger
     * lifts (manual, or the one the text before already armed). Without it, the space the swipe adds
     * may bring one: "Hi." then a swipe types " There", as the keyboard capitalizes after "Hi. ".
     */
    fun startsWithCapital(shifted: Boolean, before: String?, addsSpace: Boolean, mode: AutoCapMode): Boolean {
        if (shifted) return true
        if (!addsSpace) return false
        return AutoCapitalization.shouldCapitalize(mode, (before ?: "") + " ")
    }

    /** A reading as it goes in: all capitals with caps lock, a capital first letter with [capital], else as the model spells it. */
    fun cased(word: String, capital: Boolean, capsLock: Boolean): String {
        if (capsLock) return word.uppercase()
        // A capital past the first letter ("iPhone") is the word's own casing.
        if (!capital || word.isEmpty() || word.drop(1).any(Char::isUpperCase)) return word
        return word.take(1).uppercase() + word.drop(1)
    }

    /**
     * The bar after a swipe: up to three of its other readings, the likeliest in the centre slot,
     * where the bar puts its bold word (iOS `barOrder`).
     */
    fun barOrder(alternatives: List<String>): List<String> {
        val items = alternatives.take(3)
        return if (items.size >= 2) listOf(items[1], items[0]) + items.drop(2) else items
    }

    /** [readings] once each, ignoring case, the first kept. */
    fun unique(readings: List<String>): List<String> {
        val seen = HashSet<String>()
        return readings.filter { seen.add(it.lowercase()) }
    }
}
