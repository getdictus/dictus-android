package dev.pivisolutions.dictus.ime.spatial.bench

import dev.pivisolutions.dictus.ime.spatial.KeyGrid
import dev.pivisolutions.dictus.ime.spatial.KeyPoint

/**
 * Dictus's iOS letter page, as iOS's swipe bench lays it out (getdictus/dictus-ios develop
 * 48acfa2c, tools/swipe-bench/Sources/swipe-bench/LetterPage.swift): QWERTY for en and es (no ñ
 * key), AZERTY for fr, QWERTZ for de, an iPhone 17 held upright (402 x 216 pt), laid out as
 * `KeyPlaneGeometry.apple(.standard, .portrait).layout` lays it out (DictusCore/Sources/DictusCore/KeyPlaneGeometry.swift:86-87,
 * :132-163). The finger aims at the keycaps; the decoder gets the keys as iOS's `targets` source
 * gives them: each letter at its touch target's centre, one key unit across by the first letter
 * row's target height.
 *
 * WHY iOS's page and not an Android one: the bench compares Android's decoder with iOS's figures,
 * so it draws the same swipes on the same keys and only the decoder differs.
 */
internal class LetterPage(language: String, val width: Double = 402.0, height: Double = 216.0) {
    /** Where the finger aims: each letter's keycap centre, in points. */
    val caps = HashMap<Char, KeyPoint>()

    /** The letter keys' touch targets (left, top, right, bottom): a swipe starts on one. */
    private val letterHits = ArrayList<DoubleArray>()

    /** What the decoder is given. */
    val keys: KeyGrid

    /** One key unit across and the row pitch down: the generator's unit, as Hex's bench draws in key pitches. */
    val pitchX: Double
    val pitchY: Double = ROW_PITCH

    init {
        val page = rows(language)
        val rowGap = ROW_PITCH - KEY_HEIGHT
        val last = page.size - 1
        val centres = HashMap<Char, KeyPoint>()
        var keyPitchX = 0.0
        var keyPitchY = 0.0
        var unit = 0.0
        for ((r, row) in page.withIndex()) {
            val capBottom = height - BOTTOM_INSET - (last - r) * ROW_PITCH
            val capTop = capBottom - KEY_HEIGHT
            val hitTop = if (r == 0) 0.0 else capTop - rowGap / 2
            val hitBottom = if (r == last) height else capBottom + rowGap / 2
            val units = row.sumOf { it.second }
            val slotsStart = SIDE_INSET - KEY_GAP / 2
            val slotUnit = (width - 2 * slotsStart) / units
            val unitWidth = (width - 2 * SIDE_INSET + KEY_GAP) / units
            var x = slotsStart
            for ((i, key) in row.withIndex()) {
                val slotWidth = key.second * slotUnit
                val capLeft = x + KEY_GAP / 2
                val hitLeft = if (i == 0) 0.0 else x
                val hitRight = if (i == row.size - 1) width else x + slotWidth
                x += slotWidth
                val letter = key.first ?: continue
                if (letter == ' ') continue
                caps[letter] = KeyPoint(capLeft + (slotWidth - KEY_GAP) / 2, capTop + KEY_HEIGHT / 2)
                centres[letter] = KeyPoint((hitLeft + hitRight) / 2, (hitTop + hitBottom) / 2)
                letterHits.add(doubleArrayOf(hitLeft, hitTop, hitRight, hitBottom))
                if (keyPitchX == 0.0) {
                    unit = unitWidth
                    keyPitchX = unitWidth
                    keyPitchY = hitBottom - hitTop
                }
            }
        }
        keys = KeyGrid(centres, keyPitchX, keyPitchY)
        pitchX = unit
    }

    /** Whether a point (in key pitches) lands on a letter key. */
    fun onLetter(x: Double, y: Double): Boolean {
        val px = x * pitchX
        val py = y * pitchY
        // CGRect.contains: left and top in, right and bottom out.
        return letterHits.any { px >= it[0] && px < it[2] && py >= it[1] && py < it[3] }
    }

    /** The keycap centres in key pitches, as the generator draws. */
    val capsInPitches: Map<Char, Pair<Double, Double>>
        get() = caps.mapValues { (_, p) -> (p.x / pitchX) to (p.y / pitchY) }

    companion object {
        private const val KEY_HEIGHT = 43.0
        private const val ROW_PITCH = 54.0
        private const val BOTTOM_INSET = 3.0
        private const val SIDE_INSET = 6.5
        private const val KEY_GAP = 6.0

        /** Each row's keys: a letter, a space bar (' '), or null for another key, with its width in key units. */
        fun rows(language: String): List<List<Pair<Char?, Double>>> {
            val bottom = listOf<Pair<Char?, Double>>(null to 1.25, null to 1.25, ' ' to 5.5, null to 2.0)
            fun letters(s: String) = s.map { it to 1.0 }
            if (language == "fr") {
                return listOf(
                    letters("azertyuiop"), letters("qsdfghjklm"),
                    listOf<Pair<Char?, Double>>(null to 1.5) + letters("wxcvbn") + listOf(null to 1.0, null to 1.5), bottom,
                )
            }
            if (language == "de") {
                // iOS `QWERTZLayout.lowercasedLettersRows` (DictusCore/Sources/DictusCore/KeyboardLayoutData.swift:90-94):
                // eleven keys on the first two rows, with ü, ö and ä.
                return listOf(
                    letters("qwertzuiopü"), letters("asdfghjklöä"),
                    listOf<Pair<Char?, Double>>(null to 1.5) + letters("yxcvbnm") + listOf(null to 1.5), bottom,
                )
            }
            return listOf(
                letters("qwertyuiop"), listOf<Pair<Char?, Double>>(null to 0.5) + letters("asdfghjkl") + listOf(null to 0.5),
                listOf<Pair<Char?, Double>>(null to 1.5) + letters("zxcvbnm") + listOf(null to 1.5), bottom,
            )
        }
    }
}
