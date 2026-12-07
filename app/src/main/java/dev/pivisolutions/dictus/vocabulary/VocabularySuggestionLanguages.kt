package dev.pivisolutions.dictus.vocabulary

import dev.pivisolutions.dictus.core.preferences.TranscriptionLanguage
import dev.pivisolutions.dictus.ime.language.SupportedLanguage

/**
 * Which dictionaries decide that a word is ordinary, iOS `VocabularySuggestionDictionary` (#211):
 * the languages the History was dictated in, the active one, and English always.
 *
 * English because a French or German speaker dictates English technical words (`meeting`,
 * `build`) that are not misrecognitions. Not every language Dictus ships: a German dictionary
 * would accept a garbled French word that happens to be German, and every word it accepts is a
 * suggestion lost. A dictation in auto-detect may have been in any language, so it opens them all.
 */
internal object VocabularySuggestionLanguages {

    fun of(historyLanguages: Collection<String>, activeLanguage: SupportedLanguage): Set<SupportedLanguage> {
        if (TranscriptionLanguage.AUTO in historyLanguages) return SupportedLanguage.entries.toSet()
        val fromHistory = historyLanguages.mapNotNull { code -> SupportedLanguage.entries.firstOrNull { it.code == code } }
        return fromHistory.toSet() + activeLanguage + SupportedLanguage.ENGLISH
    }
}
