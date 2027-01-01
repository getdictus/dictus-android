package dev.pivisolutions.dictus.learnedwords

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import dev.pivisolutions.dictus.ime.language.KeyboardPreferenceResolver
import dev.pivisolutions.dictus.ime.language.SupportedLanguage
import dev.pivisolutions.dictus.ime.suggestion.LearnedWordReview
import dev.pivisolutions.dictus.ime.suggestion.PersonalDictionary
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.IOException

/**
 * What the « Mots appris » screen shows (#564, port of iOS `LearnedWordsList`): read from the
 * store, sorted by [LearnedWordReview], shortened when the user deletes a word.
 *
 * A refresh reads the store, then sorts off the main thread, so refreshes and deletions overlap.
 * Which one may publish is the part that can go wrong, and here it is tested without a screen.
 * Every call comes from the main thread.
 *
 * @param sort [LearnedWordReview.entries] with the language's word lists, off the main thread.
 */
class LearnedWordsList(
    private val dataStore: DataStore<Preferences>,
    private val sort: suspend (Set<String>, SupportedLanguage) -> List<LearnedWordReview.Entry>,
) {
    private data class Source(val words: Set<String>, val language: SupportedLanguage)

    private val _entries = MutableStateFlow<List<LearnedWordReview.Entry>?>(null)

    /** Null until the first refresh publishes, so the empty state never shows before the list. */
    val entries: StateFlow<List<LearnedWordReview.Entry>?> = _entries.asStateFlow()

    /**
     * Which refresh may publish: each takes the next number, a deletion moves past every number
     * taken, and a refresh publishes only if its number is still the last. One that read the store
     * before a deletion would otherwise show the deleted word again.
     */
    private var generation = 0

    /** Words whose deletion has not reached the store yet: a refresh that still reads them hides them. */
    private val deleting = mutableSetOf<String>()

    /** Emits at once, then each time the learned words or the keyboard language change. */
    val changes: Flow<Unit> = dataStore.data.map(::source).distinctUntilChanged().map { }

    suspend fun refresh() {
        val mine = ++generation
        val source = source(dataStore.data.first())
        val sorted = sort(source.words, source.language)
        currentCoroutineContext().ensureActive()
        if (mine == generation) _entries.value = sorted.filterNot { it.word in deleting }
    }

    /**
     * Drops the row, forgets the word, then reads the store again: a failed write brings the row
     * back. Not cancellable, so leaving the screen right after the gesture still deletes the word.
     */
    suspend fun delete(word: String) {
        generation++
        deleting += word
        _entries.update { entries -> entries?.filterNot { it.word == word } }
        withContext(NonCancellable) {
            try {
                PersonalDictionary.forget(dataStore, word)
            } catch (error: IOException) {
                // Never the word itself.
                Timber.w(error, "Learned word not deleted")
            } finally {
                deleting -= word
            }
        }
        refresh()
    }

    private fun source(prefs: Preferences) = Source(
        words = PersonalDictionary.storedWords(prefs),
        language = KeyboardPreferenceResolver.language(prefs[PreferenceKeys.KEYBOARD_LANGUAGE]),
    )
}
