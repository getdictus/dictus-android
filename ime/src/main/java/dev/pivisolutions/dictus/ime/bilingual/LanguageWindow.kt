package dev.pivisolutions.dictus.ime.bilingual

import dev.pivisolutions.dictus.ime.language.SupportedLanguage

/**
 * The language a bilingual keyboard is typing in, decided over the last few words (#433).
 *
 * Port of iOS `LanguageWindow` (dictus-ios #1010,
 * `DictusCore/Sources/DictusCore/LanguageDetection/LanguageWindow.swift`). Each word's
 * [WordLanguageVote] is folded into a decaying score, and the language changes only when the score
 * crosses a threshold toward the other one. A word both languages have votes near zero and moves
 * nothing. One clearly English word votes about −4, which does not flip a French window: an English
 * insert in a French sentence (`on se fait un call demain`) is still corrected by French, and the keep
 * rules ([BilingualCheck]) leave it as typed. Two English words in a row from a fresh window flip it.
 *
 * The window carries over from one message to the next, as in a conversation, and a new activation
 * of the keyboard's dictionary starts it in the primary language.
 */
class LanguageWindow(val pair: KeyboardLanguagePair) {

    /** The language that corrects the word just pushed and serves the suggestions for the next one. */
    var language: SupportedLanguage = pair.primary
        private set

    /** Positive leans primary. */
    private var score = THRESHOLD

    /** Folds in the vote of the word just typed. iOS `LanguageWindow.swift:37-44`. */
    fun push(vote: Double) {
        val (score, language) = after(vote)
        this.score = score
        this.language = language
    }

    /** The language once [vote] is pushed, without pushing it. */
    fun languageAfter(vote: Double): SupportedLanguage = after(vote).second

    /**
     * Whether some vote could change the language: the vote is clipped to ±4, so a window far
     * enough on its side stays there whatever the next word is. Spares the vote's dictionary reads.
     */
    fun mayFlip(): Boolean =
        if (language == pair.primary) DECAY * score - MAX_VOTE < -THRESHOLD else DECAY * score + MAX_VOTE > THRESHOLD

    private fun after(vote: Double): Pair<Double, SupportedLanguage> {
        val next = DECAY * score + vote
        val nextLanguage = when {
            language == pair.primary && next < -THRESHOLD -> pair.secondary
            language == pair.secondary && next > THRESHOLD -> pair.primary
            else -> language
        }
        return next to nextLanguage
    }

    private companion object {
        /** Share of the score kept from one word to the next. */
        const val DECAY = 0.6

        /** How far past zero the score must go, toward the other language, to flip. */
        const val THRESHOLD = 3.0

        /** The largest vote [WordLanguageVote] gives. */
        const val MAX_VOTE = 4.0
    }
}
