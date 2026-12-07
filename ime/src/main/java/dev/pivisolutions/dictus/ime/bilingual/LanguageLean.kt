package dev.pivisolutions.dictus.ime.bilingual

/**
 * Which language the last few words are in, to tell a word of the other language from a typo (#433).
 *
 * Port of iOS `LanguageLean` (dictus-ios #1020, #1116,
 * `DictusCore/Sources/DictusCore/LanguageDetection/LanguageLean.swift`), itself Hex's `languageLean`
 * (github.com/anomalyco/hex, branch `dev`, `ios/HEXShared/FullKeyboard/AutocorrectEngine.swift`, MIT,
 * Copyright (c) 2026 Christopher Langton) on Dictus's tries, with Hex #2186's count of the words both
 * languages know.
 *
 * Counts the last four words of the sentence before the cursor that only one language of the pair
 * knows: +1 for each the other language alone knows, −1 for each the active language alone knows.
 * Words both know count for the one that has them far more often; words neither knows, and
 * one-letter words, count for nothing.
 */
object LanguageLean {

    /** How many words before the cursor are read. Hex's value. */
    private const val WORDS = 4

    /**
     * How many nats likelier one language must find a word both have, for it to count.
     *
     * WHY a gap in nats and not Hex's "among the commonest 2,000": both tries carry frequencies on
     * one scale ([TrieFrequencyScale]), and the English one, built from books, has French function
     * words a little (`le`, `est`), far below French.
     */
    private const val COMMON_GAP = 3.0

    private val sentenceEnds = ".!?\n\r…"
    private val notAWord = Regex("[^\\p{L}'’]+")

    /**
     * Above zero the words before lean [other], below zero [active]. [before] is the document before
     * the word being decided; the word itself, if it ends [before], is left out, and so is everything
     * before the sentence it is in ([sentence]).
     */
    fun lean(before: String, word: String, active: LanguageEvidenceSource, other: LanguageEvidenceSource): Int {
        val recent = sentence(withoutWord(before, word)).split(notAWord).filter { it.isNotEmpty() }.takeLast(WORDS)
        var lean = 0
        for (token in recent) {
            if (token.length < 2) continue
            val mine = BilingualCheck.knows(token, active)
            val theirs = BilingualCheck.knows(token, other)
            lean += when {
                theirs && !mine -> 1
                mine && !theirs -> -1
                mine -> commonSide(token, active, other)
                else -> 0
            }
        }
        return lean
    }

    /**
     * Whether [word] is the first word of its sentence: nothing with a letter comes before it since
     * the sentence began, the same text [lean] reads (iOS #1116).
     */
    fun startsSentence(word: String, before: String): Boolean =
        sentence(withoutWord(before, word)).none(Char::isLetter)

    /** A word both languages have counts for the one that has it far more often: +1 other, −1 active. */
    private fun commonSide(word: String, active: LanguageEvidenceSource, other: LanguageEvidenceSource): Int {
        val typed = lastSegment(word)
        val inActive = active.logFrequency(typed) ?: return 0
        val inOther = other.logFrequency(typed) ?: return 0
        return when {
            inOther >= inActive + COMMON_GAP -> 1
            inActive >= inOther + COMMON_GAP -> -1
            else -> 0
        }
    }

    private fun withoutWord(before: String, word: String) =
        if (before.endsWith(word)) before.dropLast(word.length) else before

    /**
     * The part of [text] after its last full stop, question or exclamation mark, or line break: the
     * sentence being typed. WHY (unlike Hex, which reads the last 120 characters): the words of
     * another sentence say what language that one was in (iOS: `Oji` starting a paragraph became
     * English's `Oki` because `Navigate`, two lines above, leaned English).
     */
    private fun sentence(text: String): String {
        val end = text.indexOfLast { it in sentenceEnds }
        return if (end < 0) text else text.substring(end + 1)
    }
}
