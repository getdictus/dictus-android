package dev.pivisolutions.dictus.ime.suggestion

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import dev.pivisolutions.dictus.trie.TrieCorrection
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The system dictionary of #456 inside the suggestion engine: what Space writes and the bar shows. */
@OptIn(ExperimentalCoroutinesApi::class)
class NativeTrieSystemDictionaryTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val dispatcher = UnconfinedTestDispatcher()
    private lateinit var scope: TestScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var engine: NativeTrieSuggestionEngine

    /** The system dictionary: `texted`, `Venmo` and `im` are words, every other word a typo. */
    private val asked = mutableListOf<String>()
    private val dictionary = SystemSpelling { word ->
        asked += word
        word in setOf("texted", "Venmo", "im")
    }
    private val on = NativeTrieSuggestionEngine.EnglishRules(hostAddsCapitals = true, pairs = null, systemSpelling = dictionary)

    @Before
    fun setUp() {
        scope = TestScope(dispatcher)
        dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { tempFolder.newFile("system_dictionary.preferences_pb") },
        )
    }

    @After
    fun tearDown() {
        engine.close()
        scope.cancel()
    }

    private suspend fun start(language: String = "en") {
        dataStore.edit { it[PreferenceKeys.KEYBOARD_LANGUAGE] = language }
        engine = NativeTrieSuggestionEngine(dataStore, scope, { _, _ -> TypoHandle() }, dispatcher)
    }

    private fun result(
        input: String,
        rules: NativeTrieSuggestionEngine.EnglishRules? = on,
    ): NativeTrieSuggestionEngine.SuggestionResult {
        requireNotNull(engine.requestSuggestions(input, textBeforeCursor = input, englishRules = rules))
        dispatcher.scheduler.advanceUntilIdle()
        return engine.suggestionResults.value
    }

    @Test
    fun `a word the system dictionary holds is kept, not corrected by the trie`() = runTest(dispatcher) {
        start()
        advanceUntilIdle()
        val texted = result("texted")
        assertEquals(null, texted.primaryCorrection)
        assertTrue(texted.isKnownWord)
        // The spatial decoder leaves the rule's answer alone.
        assertTrue(texted.ruleCorrection)
    }

    @Test
    fun `a name takes the capital the system dictionary gives it`() = runTest(dispatcher) {
        start()
        advanceUntilIdle()
        val venmo = result("venmo")
        assertEquals("Venmo", venmo.primaryCorrection)
        assertEquals("Venmo", venmo.suggestions.first())
        assertTrue(venmo.ruleCorrection)
        assertEquals(null, result("venmo", on.copy(hostAddsCapitals = false)).primaryCorrection)
    }

    @Test
    fun `switch off or no answer yet, the trie decides as on develop`() = runTest(dispatcher) {
        start()
        advanceUntilIdle()
        val notAnswered = on.copy(systemSpelling = { null })
        for (rules in listOf(null, notAnswered, on.copy(systemSpelling = null))) {
            assertEquals("tested", result("texted", rules).primaryCorrection)
            assertEquals("venom", result("venmo", rules).primaryCorrection)
        }
        // A typo the system dictionary does not hold either.
        assertEquals("the", result("teh").primaryCorrection)
    }

    @Test
    fun `a word the list holds or a learned word is never asked`() = runTest(dispatcher) {
        start()
        advanceUntilIdle()
        result("tested")
        engine.personalDictionary.learnWord("venmo")
        advanceUntilIdle()
        // Space keeps a learned word itself (AutocorrectInputCoordinator); the engine's answer is develop's.
        assertEquals("venom", result("venmo").primaryCorrection)
        assertTrue(asked.isEmpty())
    }

    @Test
    fun `French is untouched`() = runTest(dispatcher) {
        start("fr")
        advanceUntilIdle()
        assertEquals("venom", result("venmo").primaryCorrection)
        assertTrue(asked.isEmpty())
    }

    @Test
    fun `the pronoun's capital still wins over a word the system dictionary holds`() = runTest(dispatcher) {
        start()
        advanceUntilIdle()
        val im = result("im")
        assertEquals("I'm", im.primaryCorrection)
        assertFalse(im.isKnownWord)
    }

    /** The trie knows `tested`, `venom`, `the`, and reads `texted`, `venmo`, `teh` as their typos. */
    private class TypoHandle : NativeTrieHandle {
        private val corrections = mapOf("texted" to "tested", "venmo" to "venom", "teh" to "the")
        private val known = corrections.values.toSet()
        override val hasNgram = false
        override fun wordExists(word: String) = word in known
        override fun frequency(word: String) = if (word in known) 100 else 0
        override fun maxFrequency() = 1_000L
        override fun complete(prefix: String, maxResults: Int): List<String> = emptyList()
        override fun correctionCandidates(word: String, maxEditDistance: Float, maxResults: Int) =
            listOfNotNull(corrections[word]?.let { TrieCorrection(it, 0.4f, 1_000) })
        override fun close() = Unit
    }
}
