package dev.pivisolutions.dictus.ime.spatial

/**
 * iOS's letter pages for the swipe tests (getdictus/dictus-ios develop 48acfa2c,
 * DictusCore/Tests/DictusCoreTests/SwipeDecoderTests.swift:281-330, `SwipeKeys`): Dictus's QWERTY
 * and AZERTY on an iPhone 17 held upright (a 402 x 216 pt grid), laid out as
 * `KeyPlaneGeometry.apple(.standard, .portrait).layout` lays them out
 * (DictusCore/Sources/DictusCore/KeyPlaneGeometry.swift:86-87, :132-163), each letter at its touch
 * target's centre, the key unit by the row's height. The same keys iOS's decoder tests read, so a
 * case ported from them is drawn on the same page.
 */
internal object SwipeKeys {
    private const val KEY_HEIGHT = 43.0
    private const val ROW_PITCH = 54.0
    private const val BOTTOM_INSET = 3.0
    private const val SIDE_INSET = 6.5
    private const val KEY_GAP = 6.0

    /** Each row's keys: a letter, or null for another key (shift, delete, spacer, the bottom row's), with its width in key units. */
    private fun rows(language: String): List<List<Pair<Char?, Double>>> {
        val bottom = listOf<Pair<Char?, Double>>(null to 1.25, null to 1.25, ' ' to 5.5, null to 2.0)
        fun letters(s: String) = s.map { it to 1.0 }
        if (language == "fr") {
            return listOf(
                letters("azertyuiop"), letters("qsdfghjklm"),
                listOf<Pair<Char?, Double>>(null to 1.5) + letters("wxcvbn") + listOf(null to 1.0, null to 1.5), bottom,
            )
        }
        return listOf(
            letters("qwertyuiop"), listOf<Pair<Char?, Double>>(null to 0.5) + letters("asdfghjkl") + listOf(null to 0.5),
            listOf<Pair<Char?, Double>>(null to 1.5) + letters("zxcvbnm") + listOf(null to 1.5), bottom,
        )
    }

    fun letterPage(language: String, width: Double = 402.0, height: Double = 216.0): KeyGrid {
        val page = rows(language)
        val rowGap = ROW_PITCH - KEY_HEIGHT
        val last = page.size - 1
        val centres = HashMap<Char, KeyPoint>()
        var pitchX = 0.0
        var pitchY = 0.0
        for ((r, row) in page.withIndex()) {
            val capBottom = height - BOTTOM_INSET - (last - r) * ROW_PITCH
            val capTop = capBottom - KEY_HEIGHT
            val hitTop = if (r == 0) 0.0 else capTop - rowGap / 2
            val hitBottom = if (r == last) height else capBottom + rowGap / 2
            val units = row.sumOf { it.second }
            val slotsStart = SIDE_INSET - KEY_GAP / 2
            val slotUnit = (width - 2 * slotsStart) / units
            // iOS `SwipeKeys`: the pitch's width from the row's units between the insets.
            val unitWidth = (width - 2 * SIDE_INSET + KEY_GAP) / units
            var x = slotsStart
            for ((i, key) in row.withIndex()) {
                val slotWidth = key.second * slotUnit
                val hitLeft = if (i == 0) 0.0 else x
                val hitRight = if (i == row.size - 1) width else x + slotWidth
                x += slotWidth
                val letter = key.first ?: continue
                if (letter == ' ') continue
                centres[letter] = KeyPoint((hitLeft + hitRight) / 2, (hitTop + hitBottom) / 2)
                if (pitchX == 0.0) {
                    pitchX = unitWidth
                    pitchY = hitBottom - hitTop
                }
            }
        }
        return KeyGrid(centres, pitchX, pitchY)
    }
}
