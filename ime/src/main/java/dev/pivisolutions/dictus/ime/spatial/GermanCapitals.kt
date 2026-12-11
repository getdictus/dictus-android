// Ported from iOS `GermanCapitals` (getdictus/dictus-ios develop 48acfa2c,
// DictusCore/Sources/DictusCore/SpatialDecoder/GermanCapitals.swift, #948), itself ported from Hex
// (anomalyco/hex@4f3a45e0, ios/HEXShared/FullKeyboard/GermanCapitals.swift; MIT, Copyright (c) 2026
// Christopher Langton) (#432). Kept as iOS keeps it: one byte per word of the German model, the
// shares, the two thresholds and Hex's determiner list.
package dev.pivisolutions.dictus.ime.spatial

import android.content.res.AssetManager

/**
 * German nouns' share of capitalised uses, read from `spatial/de.capitals` beside the German model.
 * German writes every noun with a capital and the model is lowercase, so this table is what knows
 * that "haus" is "Haus" and "gehen" stays "gehen".
 *
 * Each line is `word<TAB>percent`: how often the word is written with a capital in the books the
 * model was counted from (100 for a word the word list has only with a capital), capped at 94 for a
 * word that is also a common verb form or stem ("frage", "kauf").
 */
internal class GermanCapitals private constructor(private val model: TypingModel, private val shares: ByteArray) {

    /** The share of the word's uses written with a capital (50-100), or null when the table leaves it out. */
    fun percent(word: String): Int? {
        val index = model.index(word.lowercase())
        if (index < 0) return null
        return shares[index].toInt().takeIf { it > 0 }
    }

    /**
     * Whether [word], all lowercase, is a noun here: written with a capital at least [ALWAYS_SHARE]
     * percent of the time, or [SOMETIMES_SHARE] percent after an article or a determiner ([previous],
     * lowercase).
     */
    fun capitalises(word: String, previous: String?): Boolean {
        if (word.length < 2 || word != word.lowercase()) return false
        val share = percent(word) ?: return false
        if (share >= ALWAYS_SHARE) return true
        return previous?.lowercase() in DETERMINERS
    }

    /** [reading] as German writes it after [previous]: "haus" is "Haus", "gehen" stays. */
    fun written(reading: String, previous: String?): String =
        if (capitalises(reading, previous)) reading.replaceFirstChar { it.uppercaseChar() } else reading

    /** A swipe's readings as German writes them, after the text before the cursor. */
    fun written(readings: List<String>, before: String?): List<String> {
        val previous = SwipeTypingText.previousWord(before)
        return readings.map { written(it, previous) }
    }

    companion object {
        /** A word written with a capital this often is a noun wherever it stands. */
        const val ALWAYS_SHARE = 95

        /** From this share it is a noun after an article or determiner ("das leben"). */
        const val SOMETIMES_SHARE = 50

        /**
         * Articles, determiners, their contractions and possessives, after which German writes the
         * noun with a capital ("das haus", "im haus", "mein haus"). Hex's list: "in" is in ("in
         * Ruhe"); "ihr" is out, being the pronoun before a verb more often ("wollt ihr essen");
         * "ohne" is out ("ohne essen").
         */
        val DETERMINERS = setOf(
            "der", "die", "das", "den", "dem", "des",
            "ein", "eine", "einen", "einem", "einer", "eines",
            "kein", "keine", "keinen", "keinem", "keiner", "keines",
            "mein", "meine", "meinen", "meinem", "meiner", "meines",
            "dein", "deine", "deinen", "deinem", "deiner", "deines",
            "sein", "seine", "seinen", "seinem", "seiner", "seines",
            "ihre", "ihren", "ihrem", "ihrer", "ihres",
            "unser", "unsere", "unseren", "unserem", "unserer", "unseres",
            "euer", "eure", "euren", "eurem", "eurer", "eures",
            "dies", "dieser", "diese", "dieses", "diesem", "diesen",
            "jeder", "jede", "jedes", "jedem", "jeden",
            "im", "in", "am", "zum", "zur", "vom", "beim", "ins", "ans",
        )

        /** The table in [text] for [model] (the German model it was built from); null when it holds no word of the model. */
        fun parse(text: String, model: TypingModel): GermanCapitals? {
            val shares = ByteArray(model.words)
            var found = false
            for (line in text.lineSequence()) {
                val tab = line.indexOf('\t')
                if (tab <= 0 || line.indexOf('\t', tab + 1) >= 0) continue
                val percent = line.substring(tab + 1).toIntOrNull() ?: continue
                if (percent !in SOMETIMES_SHARE..100) continue
                val index = model.index(line.substring(0, tab))
                if (index < 0) continue
                shares[index] = percent.toByte()
                found = true
            }
            return if (found) GermanCapitals(model, shares) else null
        }

        /** `spatial/de.capitals` for the German [model]; null when the asset is missing or unreadable. */
        fun asset(assets: AssetManager, model: TypingModel): GermanCapitals? =
            runCatching { assets.open("spatial/de.capitals").bufferedReader().use { parse(it.readText(), model) } }.getOrNull()
    }
}
