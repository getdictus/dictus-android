package dev.pivisolutions.dictus.ime.suggestion

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Tracks how often the user types each word and persists a "learned" set via DataStore.
 *
 * WHY two-layer design:
 * - typeCount (in-memory): Updated on every word type. Reset on IME process restart.
 *   We never write this to disk because DataStore writes are async I/O — doing so on
 *   every keystroke would cause lag.
 * - learnedWords (DataStore-backed): Only written when a word crosses the 2-tap threshold.
 *   Collected reactively via a Flow collector in init so it's always up-to-date without
 *   blocking reads inside getSuggestions().
 *
 * WHY 2-tap threshold (LEARN_THRESHOLD = 2): Avoids learning typos from a single mistype
 * while being responsive enough for frequent words the user actually wants suggested.
 */
class PersonalDictionary(
    private val dataStore: DataStore<Preferences>,
    private val scope: CoroutineScope,
) {
    companion object {
        /**
         * Number of times a word must be typed before it is considered "learned"
         * and boosted to the front of suggestions.
         */
        const val LEARN_THRESHOLD = 2

        private fun canonicalWord(word: String): String =
            Normalizer.normalize(word.trim(), Normalizer.Form.NFC).lowercase(Locale.ROOT)

        /**
         * Forgets every learned word (Settings → « Réinitialiser les mots appris »).
         *
         * A keyboard already loaded in the same process sees the emptied set through its
         * DataStore collector, so its suggestions drop the learned words at once.
         */
        suspend fun clear(dataStore: DataStore<Preferences>) {
            resets.incrementAndGet()
            dataStore.edit { it.remove(PreferenceKeys.PERSONAL_DICTIONARY) }
        }

        /**
         * Forgets [word] alone (Settings → « Voir les mots appris », #564), under every spelling an
         * older version may have stored it in. The other entries stay exactly as stored.
         *
         * A loaded keyboard drops it the same way as in [clear]; a write of the same word still in
         * flight, from any dictionary of the process, is cancelled ([Stamp]).
         */
        suspend fun forget(dataStore: DataStore<Preferences>, word: String) {
            val canonical = canonicalWord(word)
            deletions.merge(canonical, 1, Int::plus)
            dataStore.edit { prefs ->
                val stored = prefs[PreferenceKeys.PERSONAL_DICTIONARY] ?: return@edit
                // An emptied set is kept, not removed: no entry at all is what a reset leaves.
                prefs[PreferenceKeys.PERSONAL_DICTIONARY] = stored.filterNotTo(mutableSetOf()) { canonicalWord(it) == canonical }
            }
        }

        /** The learned words on disk, in the form the keyboard compares them in. */
        fun storedWords(prefs: Preferences): Set<String> =
            prefs[PreferenceKeys.PERSONAL_DICTIONARY]?.mapTo(mutableSetOf(), ::canonicalWord).orEmpty()

        /**
         * How many times a word had been deleted, and the dictionary reset, when it was typed or
         * kept. A count or a write whose stamp has changed since is older than a deletion: the count
         * starts over, and the write must not bring the word back.
         *
         * WHY shared by the process: the deletion comes from Settings, which holds no
         * [PersonalDictionary], and the keyboard may hold more than one. Both run in one process.
         */
        private data class Stamp(val deletions: Int, val resets: Int)

        /** The stamp of a word nothing has touched in this process. */
        private val UNTOUCHED = Stamp(deletions = 0, resets = 0)

        private val deletions = ConcurrentHashMap<String, Int>()
        private val resets = AtomicInteger()

        private fun stamp(canonical: String) = Stamp(deletions[canonical] ?: 0, resets.get())
    }

    // In-memory counter — reset on IME process restart (acceptable per spec).
    // Key is lowercased word to normalize casing.
    private val typeCount = mutableMapOf<String, Count>()

    /** [times] typed since [stamp]. */
    private data class Count(val times: Int, val stamp: Stamp)

    /**
     * Set of words the user has typed at least [LEARN_THRESHOLD] times.
     * Observed by suggestion engines for learned-word ranking.
     * Updated reactively when DataStore emits new values.
     */
    private val _learnedWords = MutableStateFlow<Set<String>>(emptySet())

    // Words this dictionary was asked to keep, with the stamp of that moment. All callers and the
    // collector run on the IME main scope, so a plain map is enough.
    private val kept = mutableMapOf<String, Stamp>()

    // The learned words the store last emitted.
    private var persisted = emptySet<String>()

    /** Thread-safe snapshot stream; StateFlow safely publishes collector updates to IO readers. */
    val learnedWords: StateFlow<Set<String>> = _learnedWords.asStateFlow()

    init {
        // Collect DataStore changes reactively — no blocking reads needed in getSuggestions().
        // WHY scope.launch (not runBlocking): DataStore flows are cold flows on coroutines.
        // Blocking here would cause IME freeze. The reactive collect keeps learnedWords
        // current without blocking the main thread.
        scope.launch {
            dataStore.data.collect { prefs ->
                // DataStore is the source of truth, so a deletion or a reset from Settings shows here.
                persisted = storedWords(prefs)
                publish()
            }
        }
    }

    /**
     * The learned words: those on disk, plus those kept here and not deleted since, so that an
     * explicit rejection is not corrected again before it reaches disk.
     */
    private fun publish() {
        _learnedWords.value = persisted + kept.filter { (word, stamp) -> stamp == stamp(word) }.keys
    }

    /**
     * Record that the user typed [word]. If this is the [LEARN_THRESHOLD]-th time,
     * persist it to DataStore so it appears in future sessions and gets a suggestion boost.
     *
     * @param word The word that was committed. Blank/empty inputs are ignored.
     */
    fun recordWordTyped(word: String) {
        val canonical = canonicalWord(word)
        if (canonical.isEmpty()) return
        // A count from before a deletion of the word, or a reset, starts over. Checked here and not
        // when the store changes: that comes later, or never when the reset had nothing to remove.
        val stamp = stamp(canonical)
        val before = typeCount[canonical]?.takeIf { it.stamp == stamp }?.times ?: 0
        typeCount[canonical] = Count(before + 1, stamp)
        if (before + 1 >= LEARN_THRESHOLD) learnWord(canonical)
    }

    /**
     * Immediately and idempotently protects [word] from correction, then persists it.
     *
     * Rejection learning runs directly on the Backspace path. Updating StateFlow before the
     * asynchronous DataStore edit closes the window where the same rejected word could be
     * corrected again.
     */
    fun learnWord(word: String) {
        val canonical = canonicalWord(word)
        if (canonical.isEmpty()) return
        val stamp = stamp(canonical)
        // Learned already, and not deleted since: until a deletion reaches the store, the word still
        // shows as learned, and keeping it then must be written again after the deletion.
        if (canonical in _learnedWords.value && (kept[canonical] ?: UNTOUCHED) == stamp) return
        kept[canonical] = stamp
        publish()
        scope.launch {
            dataStore.edit { prefs ->
                if (stamp == stamp(canonical)) {
                    prefs[PreferenceKeys.PERSONAL_DICTIONARY] =
                        (prefs[PreferenceKeys.PERSONAL_DICTIONARY] ?: emptySet()) + canonical
                }
            }
            // Deleted before the write ran: the store may not have changed, and will not say so.
            if (stamp != stamp(canonical)) publish()
        }
    }

    fun isLearned(word: String): Boolean = canonicalWord(word) in learnedWords.value
}
