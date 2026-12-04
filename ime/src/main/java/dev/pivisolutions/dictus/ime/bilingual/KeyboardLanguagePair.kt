package dev.pivisolutions.dictus.ime.bilingual

import dev.pivisolutions.dictus.ime.language.SupportedLanguage

/**
 * A keyboard language and the second language typed alongside it (#433).
 *
 * Port of iOS `KeyboardLanguagePair` (dictus-ios #1010, #1123,
 * `DictusCore/Sources/DictusCore/LanguageDetection/KeyboardLanguagePair.swift`). The primary keeps
 * every meaning the keyboard language has: the layout, the space bar label. The second language
 * only adds a dictionary the bilingual check asks.
 */
data class KeyboardLanguagePair(val primary: SupportedLanguage, val secondary: SupportedLanguage) {

    /** The pair's other language. [language] must be one of the two. */
    fun other(than: SupportedLanguage): SupportedLanguage = if (than == primary) secondary else primary

    companion object {
        /**
         * The pair a [primary] keyboard types, or null when it has none: French with English,
         * English with French.
         *
         * WHY French and English only: they are the only pair iOS measured (#1007) and offers
         * (#1123). Spanish and German stay monolingual until a pair of theirs has a bench run.
         */
        fun of(primary: SupportedLanguage): KeyboardLanguagePair? = when (primary) {
            SupportedLanguage.FRENCH -> KeyboardLanguagePair(primary, SupportedLanguage.ENGLISH)
            SupportedLanguage.ENGLISH -> KeyboardLanguagePair(primary, SupportedLanguage.FRENCH)
            SupportedLanguage.SPANISH, SupportedLanguage.GERMAN -> null
        }
    }
}
