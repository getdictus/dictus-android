package dev.pivisolutions.dictus.learnedwords

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.pivisolutions.dictus.ime.language.SupportedLanguage
import dev.pivisolutions.dictus.ime.suggestion.LearnedWordReview
import dev.pivisolutions.dictus.ime.suggestion.LearnedWordsLexicon
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject

/**
 * Feeds the « Mots appris » screen (#564). The keyboard runs in this process and writes to the same
 * DataStore, so the list follows what it learns without being reopened.
 */
@HiltViewModel
class LearnedWordsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    dataStore: DataStore<Preferences>,
) : ViewModel() {

    /**
     * The word lists of the last language asked for. Kept as long as the screen and no longer: they
     * hold about 100,000 words, in the process the keyboard runs in.
     */
    private var lexicon: Pair<SupportedLanguage, LearnedWordReview.Lexicon?>? = null
    private val lexiconLock = Mutex()

    private val list = LearnedWordsList(dataStore, ::sort)

    /** Null until the first list is ready. */
    val entries: StateFlow<List<LearnedWordReview.Entry>?> = list.entries

    init {
        viewModelScope.launch { list.changes.collectLatest { list.refresh() } }
    }

    fun delete(word: String) {
        viewModelScope.launch { list.delete(word) }
    }

    private suspend fun sort(words: Set<String>, language: SupportedLanguage): List<LearnedWordReview.Entry> =
        withContext(Dispatchers.Default) {
            val start = System.currentTimeMillis()
            val lists = lexiconLock.withLock {
                lexicon?.takeIf { it.first == language }
                    ?: (language to LearnedWordsLexicon.load(context, language)).also { lexicon = it }
            }.second
            val loaded = System.currentTimeMillis()
            LearnedWordReview.entries(words, lists).also { entries ->
                // Counts only: no learned word reaches the log.
                Timber.i(
                    "Learned words listed: words=%d doubtful=%d lists=%d ms, sort=%d ms",
                    entries.size, entries.count { it.isDoubtful }, loaded - start, System.currentTimeMillis() - loaded,
                )
            }
        }
}
