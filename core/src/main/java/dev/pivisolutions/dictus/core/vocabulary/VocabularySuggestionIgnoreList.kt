package dev.pivisolutions.dictus.core.vocabulary

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

/**
 * What « Ignorer » remembers, so a dismissed word does not come back. Port of iOS
 * `VocabularySuggestionIgnoreList` (#211).
 *
 * Stored as folded spellings, every form of the suggestion at once, plus its id: ignoring
 * `parakit` also ignores `Parakít`, and a paired suggestion's `learned:` id stops that learned word
 * from being offered again. A new spelling near an ignored one is a new word and can still appear:
 * the ignore is per spelling, not per neighbourhood, which keeps it predictable.
 *
 * WHY a string set in the shared DataStore, next to [VocabularyStore]'s key: it is one more
 * vocabulary setting, and at worst a corrupted value hides a suggestion.
 */
class VocabularySuggestionIgnoreList(private val dataStore: DataStore<Preferences>) {

    /** Every ignored key. */
    val keys: Flow<Set<String>> = dataStore.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { it[PreferenceKeys.VOCABULARY_SUGGESTIONS_IGNORED] ?: emptySet() }

    /** Remember every form of [suggestion] as ignored. */
    suspend fun ignore(suggestion: VocabularySuggestion) {
        val added = suggestion.forms.map(VocabularySuggestionMiner::fold) + suggestion.id
        dataStore.edit { prefs ->
            prefs[PreferenceKeys.VOCABULARY_SUGGESTIONS_IGNORED] =
                (prefs[PreferenceKeys.VOCABULARY_SUGGESTIONS_IGNORED] ?: emptySet()) + added
        }
    }
}
