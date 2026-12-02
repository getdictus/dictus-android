package dev.pivisolutions.dictus.vocabulary

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import dev.pivisolutions.dictus.core.vocabulary.VocabularyEntry
import dev.pivisolutions.dictus.core.vocabulary.VocabularyStore
import dev.pivisolutions.dictus.core.vocabulary.VocabularySuggestion
import dev.pivisolutions.dictus.core.vocabulary.VocabularySuggestionIgnoreList
import dev.pivisolutions.dictus.core.vocabulary.VocabularySuggestionMiner
import dev.pivisolutions.dictus.history.TranscriptionHistoryEntry
import dev.pivisolutions.dictus.history.TranscriptionHistoryRepository
import dev.pivisolutions.dictus.ime.language.KeyboardPreferenceResolver
import dev.pivisolutions.dictus.ime.language.SupportedLanguage
import dev.pivisolutions.dictus.ime.suggestion.SpellcheckLexicon
import dev.pivisolutions.dictus.service.DictationLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject

/**
 * The state behind « Suggestions depuis l’historique » (#211), iOS `VocabularySuggestionsView`.
 *
 * The miner runs again whenever one of its inputs changes: the History, the vocabulary (which is
 * how an added word leaves the list), the keyboard's learned words, the ignore list (« Ignorer »)
 * or the languages. Off the main thread: iOS froze for 0.5 to 2 s at 50 to 80 dictations before
 * moving it. On IO, since each run first copies and maps the dictionaries. A newer run cancels
 * the one in flight, and the list on screen stays until it lands.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class VocabularySuggestionsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    dataStore: DataStore<Preferences>,
    history: TranscriptionHistoryRepository,
    private val store: VocabularyStore,
) : ViewModel() {

    private val ignoreList = VocabularySuggestionIgnoreList(dataStore)

    private data class Settings(val learnedWords: Set<String>, val ignored: Set<String>, val activeLanguage: SupportedLanguage)

    private val settings = dataStore.data
        .map { prefs ->
            Settings(
                learnedWords = prefs[PreferenceKeys.PERSONAL_DICTIONARY] ?: emptySet(),
                ignored = prefs[PreferenceKeys.VOCABULARY_SUGGESTIONS_IGNORED] ?: emptySet(),
                activeLanguage = activeLanguage(prefs),
            )
        }
        .distinctUntilChanged()

    /** The stored terms, for the editor's duplicate and merge checks. */
    val entries: StateFlow<List<VocabularyEntry>> = store.entries
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Null until the first run has finished, so the first frame shows a spinner and not "no suggestions". */
    val suggestions: StateFlow<List<VocabularySuggestion>?> =
        combine(history.observeAll(), store.entries, settings, ::Triple)
            .mapLatest { (records, vocabulary, settings) -> withContext(Dispatchers.IO) { mine(records, vocabulary, settings) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun ignore(suggestion: VocabularySuggestion) {
        viewModelScope.launch { ignoreList.ignore(suggestion) }
    }

    /** Stores the editor's entry, as [VocabularyViewModel.save]: [onResult] gets whether it was written. */
    fun save(entry: VocabularyEntry, isNew: Boolean, onResult: (Boolean) -> Unit) {
        viewModelScope.launch { onResult(if (isNew) store.add(entry) else store.update(entry)) }
    }

    /**
     * One run. The dictionaries are opened for it and closed after it: a run that was superseded
     * still finishes its pure loop, and must never read a trie a newer run has closed.
     */
    private fun mine(
        records: List<TranscriptionHistoryEntry>,
        vocabulary: List<VocabularyEntry>,
        settings: Settings,
    ): List<VocabularySuggestion> {
        val start = System.currentTimeMillis()
        val languages = VocabularySuggestionLanguages.of(records.map { it.requestedLanguage }.toSet(), settings.activeLanguage)
        val result = SpellcheckLexicon.open(context, languages).use { dictionary ->
            // A word the keyboard learned is one the user wrote twice: never an unknown word.
            val miner = VocabularySuggestionMiner { word -> word.lowercase() in settings.learnedWords || dictionary.isKnown(word) }
            miner.suggestions(
                dictations = records.map { VocabularySuggestionMiner.Dictation(it.id, it.text, it.createdAtEpochMillis) },
                learnedWords = settings.learnedWords,
                vocabulary = vocabulary,
                ignored = settings.ignored,
            )
        }
        // Counts only: no word leaves this screen.
        Timber.i(
            "Vocabulary suggestions mined: records=%d learned=%d languages=%d shown=%d paired=%d ms=%d",
            records.size, settings.learnedWords.size, languages.size, result.size, result.count { it.isPaired },
            System.currentTimeMillis() - start,
        )
        return result
    }

    private companion object {
        /** The dictation language now; under auto-detect, the keyboard's, as the one most likely spoken. */
        fun activeLanguage(prefs: Preferences): SupportedLanguage {
            val code = DictationLanguage.engineLanguage(prefs)
            return SupportedLanguage.entries.firstOrNull { it.code == code }
                ?: KeyboardPreferenceResolver.language(prefs[PreferenceKeys.KEYBOARD_LANGUAGE])
        }
    }
}
