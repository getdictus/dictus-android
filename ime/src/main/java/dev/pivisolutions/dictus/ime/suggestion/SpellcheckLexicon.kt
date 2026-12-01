package dev.pivisolutions.dictus.ime.suggestion

import android.content.Context
import dev.pivisolutions.dictus.ime.language.SupportedLanguage
import dev.pivisolutions.dictus.trie.NativeTrie
import dev.pivisolutions.dictus.trie.TrieKeyboardLayout
import timber.log.Timber
import java.io.Closeable

/**
 * Whether a word is in the keyboard's spellcheck dictionary of any of several languages: the
 * « known word » test of the vocabulary suggestions (#211), where iOS asks `UITextChecker`.
 *
 * WHY the keyboard's tries: they are the dictionaries Dictus ships for every keyboard language,
 * and the app process can open them (same APK). Read-only lookups; the layout only feeds the
 * correction scorer, which this never calls.
 */
class SpellcheckLexicon private constructor(private val tries: List<NativeTrie>) : Closeable {

    fun isKnown(word: String): Boolean = tries.any { it.wordExists(word) }

    override fun close() = tries.forEach(NativeTrie::close)

    companion object {
        /** Blocking: copies and maps one dictionary per language. A language that fails to open is skipped. */
        fun open(context: Context, languages: Set<SupportedLanguage>): SpellcheckLexicon =
            SpellcheckLexicon(
                languages.sortedBy { it.ordinal }.mapNotNull { language ->
                    runCatching {
                        NativeTrie.open(context, language.profile.nativeDictionaryAssetName, TrieKeyboardLayout.QWERTY)
                    }.onFailure { Timber.w(it, "Spellcheck lexicon: %s failed to open", language.code) }.getOrNull()
                },
            )
    }
}
