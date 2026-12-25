package dev.pivisolutions.dictus.core.whisper

/**
 * The language a transcript is written in, for an engine that chose it from the audio (Parakeet, or
 * Whisper on Automatic) and does not say which.
 *
 * iOS asks Apple's language recognizer (`PolishLanguageMix`). Android has none on every phone, so
 * this counts common words, as [SpokenPunctuation] does. German and Portuguese are counted because
 * "um" is a word there: without them a German dictation on an English keyboard would lose it (#582).
 */
object TranscriptLanguage {

    private val GERMAN_MARKERS = setOf(
        "der", "die", "das", "den", "dem", "und", "ist", "nicht", "ich", "wir", "ihr", "sie",
        "ein", "eine", "einen", "einem", "mit", "von", "für", "auf", "zu", "zum", "zur", "im",
        "bei", "uns", "mich", "wie", "auch", "aber", "noch", "habe", "haben", "sind", "wird", "uhr",
    )

    private val PORTUGUESE_MARKERS = setOf(
        "o", "os", "ao", "não", "uma", "é", "para", "por", "em", "eu", "ele", "ela", "você", "está",
        "mas", "isso", "são", "seu", "sua", "meu", "minha", "muito", "vou", "tem", "tenho", "quero",
    )

    /** The code of the language with the most common words in [text]; null when none leads. */
    fun of(text: String): String? {
        val words = SpokenPunctuation.words(text)
        val counts = mapOf(
            "fr" to words.count { it in SpokenPunctuation.FRENCH_MARKERS || SpokenPunctuation.isElided(it) },
            "en" to words.count { it in SpokenPunctuation.ENGLISH_MARKERS },
            "de" to words.count { it in GERMAN_MARKERS },
            "pt" to words.count { it in PORTUGUESE_MARKERS },
        )
        val most = counts.values.max()
        return counts.filterValues { it == most }.keys.singleOrNull()
    }
}
