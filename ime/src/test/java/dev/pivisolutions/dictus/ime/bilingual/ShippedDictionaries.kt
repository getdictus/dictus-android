package dev.pivisolutions.dictus.ime.bilingual

import dev.pivisolutions.dictus.ime.language.SupportedLanguage

/** A dictionary that answers from tables: word → nats below the language's top word. iOS `StubEvidence`. */
data class StubEvidence(
    override val language: SupportedLanguage,
    val words: Map<String, Double>,
    val accents: Map<String, String> = emptyMap(),
    val contractions: Map<String, String> = emptyMap(),
    val corrections: Map<String, String> = emptyMap(),
    /** Keyed by "previous word". */
    val bigrams: Map<String, Double> = emptyMap(),
) : LanguageEvidenceSource {
    override fun logFrequency(word: String): Double? = words[word]

    override fun accentExpansion(word: String): String? = accents[word]

    override fun contractionExpansion(word: String): String? = contractions[word]

    override fun correction(word: String): String? = corrections[word]

    override fun bigram(word: String, previous: String): Double = bigrams["$previous $word"] ?: 0.0

    fun with(vararg added: Pair<String, Double>) = copy(words = words + added)

    fun without(word: String) = copy(words = words - word)
}

/**
 * The French and English answers of iOS `ShippedDictionaries` (dictus-ios
 * `DictusCore/Tests/DictusCoreTests/LanguageDetectionStubs.swift`, develop `48acfa2c`), read off
 * the iOS tries with the iOS bench's `--probe`. The tests below are iOS's cases on iOS's numbers:
 * they check the port of the rules, not Android's tries, which the keyboard bench measures.
 */
object ShippedDictionaries {
    val french = StubEvidence(
        SupportedLanguage.FRENCH,
        mapOf(
            "est" to -0.64, "trop" to -3.55, "cool" to -6.47, "on" to -1.37, "se" to -2.01, "fait" to -2.52,
            "un" to -0.85, "demain" to -4.46, "matin" to -4.59, "le" to -0.67, "meeting" to -8.93,
            "décalé" to -11.15, "oui" to -2.49, "je" to -0.31, "regarde" to -4.09, "ça" to -1.43, "ce" to -1.87,
            "soir" to -3.98, "camp" to -5.71, "thé" to -6.18, "téléphone" to -5.37, "juste" to -4.07,
            "projet" to -6.53, "client" to -6.45, "table" to -5.09, "ses" to -3.00, "toi" to -2.74, "fois" to -3.41,
            "test" to -7.06, "bug" to -11.09, "lainage" to -10.56, "us" to -8.36,
        ),
        accents = mapOf("the" to "thé", "telephone" to "téléphone"),
        contractions = mapOf("cest" to "c'est"),
        corrections = mapOf(
            "call" to "camp", "sounds" to "rounds", "good" to "fois", "see" to "ses", "you" to "toi",
            "oji" to "oui", "jusge" to "juste", "jaihate" to "lainage",
        ),
        bigrams = mapOf(
            "trop cool" to 0.39, "on se" to 0.78, "se fait" to 0.76, "fait un" to 0.74, "demain matin" to 0.40,
            "oui je" to 0.54, "regarde ça" to 0.50, "ce soir" to 0.76,
        ),
    )

    val english = StubEvidence(
        SupportedLanguage.ENGLISH,
        mapOf(
            "est" to -5.99, "trop" to -10.59, "cool" to -6.02, "on" to -1.82, "se" to -6.37, "fait" to -10.00,
            "un" to -6.16, "call" to -4.75, "le" to -6.13, "meeting" to -5.26, "oui" to -10.42, "je" to -7.80,
            "ce" to -6.84, "sounds" to -6.62, "good" to -4.15, "see" to -3.52, "you" to -2.04, "tomorrow" to -7.01,
            "camp" to -6.49, "the" to 0.00, "telephone" to -5.91, "judge" to -6.62, "oki" to -9.47,
            "projet" to -10.44, "client" to -5.81, "table" to -4.94, "remain" to -6.63, "latin" to -6.45,
            "decals" to -8.94, "regards" to -7.49, "ca" to -5.18, "sour" to -8.73, "trip" to -6.17,
            "fair" to -6.15, "in" to -1.01, "he" to -3.31, "test" to -5.01, "bug" to -6.37, "navigate" to -7.30,
            "us" to -2.94,
        ),
        corrections = mapOf(
            "trop" to "trip", "fait" to "fair", "un" to "in", "demain" to "remain", "matin" to "latin",
            "décalé" to "decals", "regarde" to "regards", "ça" to "ca", "soir" to "sour", "thé" to "the",
            "téléphone" to "telephone", "oji" to "oki", "jusge" to "judge", "jaihate" to "navigate",
        ),
        bigrams = mapOf("se fait" to 0.12, "fait un" to 0.11, "oui je" to 0.07, "sounds good" to 0.46, "see you" to 0.75),
    )
}
