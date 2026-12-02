package dev.pivisolutions.dictus.core.vocabulary

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** iOS `VocabularySuggestionMinerTests`, case for case (#211). */
class VocabularySuggestionMinerTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val scopes = mutableListOf<CoroutineScope>()

    @After
    fun tearDown() = runBlocking { scopes.forEach { it.coroutineContext.job.cancelAndJoin() } }

    private fun dataStore(): DataStore<Preferences> {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob()).also { scopes += it }
        return PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "prefs.preferences_pb") }
    }

    private val miner = VocabularySuggestionMiner { word -> word.lowercase() in DICTIONARY }

    private fun record(text: String, offset: Int = 0) =
        VocabularySuggestionMiner.Dictation(offset.toLong(), text, 1_000_000_000L - offset * 60_000L)

    private fun mine(
        texts: List<String>,
        vocabulary: List<VocabularyEntry> = emptyList(),
        ignored: Set<String> = emptySet(),
        limit: Int = 10,
    ): List<VocabularySuggestion> = miner.suggestions(
        dictations = texts.mapIndexed { offset, text -> record(text, offset) },
        vocabulary = vocabulary,
        ignored = ignored,
        limit = limit,
    )

    private fun entry(term: String, variants: List<String> = emptyList(), isEnabled: Boolean = true) =
        requireNotNull(VocabularyEntry.create(term, variants, isEnabled))

    // What is dropped

    @Test
    fun dictionaryWordsAreDropped() {
        val result = mine(listOf("Je teste avec le modèle parakit", "On a parlé de parakit"))
        assertEquals(listOf(listOf("parakit")), result.map { it.forms })
    }

    @Test
    fun urlsAndEmailAddressesAreDropped() {
        val result = mine(
            listOf(
                "voir https://zorgblat.example.com/page et zorgblat@mail.fr",
                "voir www.zorgblat.io et dictus.app",
            ),
        )
        assertEquals("a word that only ever appears inside a link is not a suggestion", emptyList<VocabularySuggestion>(), result)
    }

    @Test
    fun tokensWithDigitsAreDropped() {
        assertEquals(emptyList<VocabularySuggestion>(), mine(listOf("le gpt4 et 2026 et v3", "le gpt4 et 2026 et v3")))
    }

    @Test
    fun shortTokensAreDropped() {
        assertEquals(emptyList<VocabularySuggestion>(), mine(listOf("hm zz", "hm zz")))
    }

    @Test
    fun ordinaryWordsWithApostrophesAndHyphensAreDropped() {
        assertEquals(emptyList<VocabularySuggestion>(), mine(listOf("aujourd'hui peut-être", "aujourd’hui Jean-Pierre")))
    }

    @Test
    fun anElidedArticleIsStrippedBeforeChecking() {
        val result = mine(listOf("le modèle d'parakit", "l’parakit écrit"))
        assertEquals(listOf(listOf("parakit")), result.map { it.forms })
        assertEquals(2, result.first().dictationCount)
    }

    // Existing vocabulary and ignored spellings

    @Test
    fun termsAndVariantsAlreadyStoredAreExcluded() {
        val result = mine(
            listOf("Parakeet est écrit parakit et zorgblat", "Parakeet et parakit et zorgblat"),
            vocabulary = listOf(entry("Parakeet v3", listOf("parakit"))),
        )
        assertEquals(
            "each word of a multi-word term, and every variant, is already the user's",
            listOf(listOf("zorgblat")),
            result.map { it.forms },
        )
    }

    @Test
    fun aSwitchedOffEntryIsExcludedToo() {
        assertEquals(
            emptyList<VocabularySuggestion>(),
            mine(listOf("zorgblat", "zorgblat"), vocabulary = listOf(entry("Zorgblat", isEnabled = false))),
        )
    }

    @Test
    fun ignoredSpellingsAreExcludedWhateverTheirCaseOrAccents() {
        val ignored = setOf(VocabularySuggestionMiner.fold("parakit"))
        val result = mine(listOf("Parakít zorgblat", "parakit zorgblat"), ignored = ignored)
        assertEquals(listOf(listOf("zorgblat")), result.map { it.forms })
    }

    @Test
    fun ignoreListRemembersEveryFormOfASuggestion() = runBlocking {
        val store = dataStore()
        val list = VocabularySuggestionIgnoreList(store)

        list.ignore(mine(listOf("parakit", "Parakeat", "parakit")).first())

        val reread = VocabularySuggestionIgnoreList(store).keys.first()
        assertTrue(reread.containsAll(setOf("parakit", "parakeat")))
        assertEquals(emptyList<VocabularySuggestion>(), mine(listOf("parakit", "parakeat", "Parakit"), ignored = reread))
    }

    // Grouping and counting

    @Test
    fun nearSpellingsAreGroupedBehindTheMostFrequent() {
        val result = mine(listOf("parakit", "parakit", "parakeet", "Parakit"))
        val group = result.first()
        assertEquals(1, result.size)
        assertEquals(listOf("parakit", "parakeet"), group.forms)
        assertEquals(4, group.occurrences)
        assertEquals(4, group.dictationCount)
    }

    @Test
    fun distantSpellingsAreNotGrouped() {
        val result = mine(listOf("zorgblat kwimbo", "zorgblat kwimbo"))
        assertEquals(setOf(listOf("zorgblat"), listOf("kwimbo")), result.map { it.forms }.toSet())
    }

    @Test
    fun groupingDoesNotChainThroughAMiddleSpelling() {
        // `kwab` is one edit from `kwob` and from `kwac`, which is two from `kwob`.
        val result = mine(listOf("kwob kwab kwac", "kwob kwab kwac", "kwob"))
        assertEquals(listOf(listOf("kwob", "kwab"), listOf("kwac")), result.map { it.forms })
    }

    @Test
    fun countsDictationsAndOccurrencesSeparately() {
        val group = mine(listOf("zorgblat zorgblat zorgblat", "zorgblat")).first()
        assertEquals(4, group.occurrences)
        assertEquals(2, group.dictationCount)
    }

    @Test
    fun aWordFromASingleDictationIsNotSuggested() {
        assertEquals(emptyList<VocabularySuggestion>(), mine(listOf("zorgblat zorgblat zorgblat", "rien")))
    }

    // French diacritics

    @Test
    fun diacriticsAreKeptInTheFormsAndFoldedForGrouping() {
        val result = mine(listOf("Airmès est là", "airmes demain", "airmès encore"))
        val group = result.first()
        assertEquals(1, result.size)
        assertEquals(setOf("airmès", "airmes"), group.forms.toSet())
        assertEquals(3, group.dictationCount)
    }

    @Test
    fun decomposedAccentsCountAsTheSameWord() {
        val group = mine(listOf("airmès", "airmès")).first()
        assertEquals(listOf("airmès"), group.forms)
        assertEquals(2, group.dictationCount)
    }

    @Test
    fun anAccentedDictionaryWordIsDroppedWhateverItsForm() {
        assertEquals(emptyList<VocabularySuggestion>(), mine(listOf("réunion café", "réunion café")))
    }

    // Ranking

    @Test
    fun moreDictationsRankFirst() {
        val result = mine(listOf("zorgblat kwimbo", "zorgblat kwimbo", "zorgblat"))
        assertEquals(listOf("zorgblat", "kwimbo"), result.map { it.forms.first() })
    }

    @Test
    fun wordsThatLookLikeCorrectNamesRankLast() {
        val result = mine(listOf("avec Zorgblat et kwimbo", "pour Zorgblat", "chez Zorgblat et kwimbo"))
        assertEquals(listOf("kwimbo", "Zorgblat"), result.map { it.forms.first() })
        assertTrue(result.last().looksLikeName)
        assertFalse(result.first().looksLikeName)
    }

    @Test
    fun aCapitalAtTheStartOfASentenceDoesNotMakeAName() {
        assertFalse(mine(listOf("Zorgblat est là", "Bien. Zorgblat encore")).first().looksLikeName)
    }

    @Test
    fun theLimitCapsTheList() {
        val texts = List(2) { listOf("zorgblat", "kwimbo", "flurtax", "brompel").joinToString(" ") }
        assertEquals(3, mine(texts, limit = 3).size)
        assertEquals(4, mine(texts).size)
    }

    @Test
    fun theResultIsDeterministic() {
        val texts = listOf("zorgblat kwimbo flurtax", "kwimbo flurtax zorgblat", "flurtax")
        assertEquals(mine(texts), mine(texts))
    }

    // Tokenising

    @Test
    fun tokensMarkTheStartOfEachSentence() {
        val tokens = VocabularySuggestionMiner.tokens("Un deux. Trois\nquatre")
        assertEquals(listOf(true, false, true, true), tokens.map { it.isSentenceInitial })
    }

    @Test
    fun theDictionaryIsAskedOncePerSpelling() {
        var calls = 0
        val counting = VocabularySuggestionMiner { word ->
            calls += 1
            word.lowercase() in DICTIONARY
        }
        counting.suggestions(
            dictations = List(5) { record("zorgblat teste zorgblat teste") },
            vocabulary = emptyList(),
            ignored = emptySet(),
        )
        assertEquals("one call for `zorgblat`, one for `teste`", 2, calls)
    }

    private companion object {
        /** A small stand-in for the dictionaries, compared ignoring case like the app's. */
        val DICTIONARY = setOf(
            "je", "teste", "avec", "le", "modèle", "on", "a", "parlé", "de", "aujourd'hui",
            "peut-être", "et", "sur", "voir", "écrit", "the", "meeting", "about", "is", "en",
            "pierre", "jean", "café", "réunion", "demain", "nouveau", "projet", "chez", "pour",
        )
    }
}
