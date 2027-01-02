package dev.pivisolutions.dictus.ime.suggestion

import android.content.Context
import dev.pivisolutions.dictus.ime.language.SupportedLanguage
import dev.pivisolutions.dictus.trie.SpellWordList
import timber.log.Timber

/**
 * The [LearnedWordReview.Lexicon] of a keyboard language, from the dictionaries the keyboard
 * corrects with (`*_spellcheck.dict`): the language's own for what is common, all four for what is
 * known, plus the French slang the keyboard keeps ([FrenchEverydayWords.slang]).
 *
 * WHY these files: they are in the APK already and hold the frequency iOS's lists rank by, for
 * every keyboard language. The French and English ones come from iOS's own lists, so the answers
 * are iOS's. The Spanish and German ones have 10,000 words where iOS has 40,000 or more: a correct
 * but rarer word of these two languages can be shown as doubtful here and not on iOS.
 */
object LearnedWordsLexicon {

    /** Blocking: about 100,000 words are read. Null when the language's dictionary cannot be read. */
    fun load(context: Context, language: SupportedLanguage): LearnedWordReview.Lexicon? =
        load(language) { name -> context.assets.open(name).use { it.readBytes() } }

    internal fun load(language: SupportedLanguage, readAsset: (String) -> ByteArray): LearnedWordReview.Lexicon? {
        val lists = SupportedLanguage.entries.associateWith { entry ->
            runCatching { SpellWordList.read(readAsset(entry.profile.nativeDictionaryAssetName)) }
                .onFailure { Timber.w(it, "Learned words: %s dictionary not read", entry.code) }
                .getOrNull()
        }
        val common = lists[language] ?: return null
        return LearnedWordReview.Lexicon(
            commonWords = common,
            knownWords = lists.values.filterNotNull().flatMap { it.keys } + FrenchEverydayWords.slang,
        )
    }
}
