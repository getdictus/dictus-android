package dev.pivisolutions.dictus.ime.suggestion

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import dev.pivisolutions.dictus.ime.language.SupportedLanguage
import dev.pivisolutions.dictus.ime.spatial.TypingModel
import dev.pivisolutions.dictus.trie.TrieCorrection
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The English rules of #437 inside the suggestion engine: what Space writes and the bar shows. */
@OptIn(ExperimentalCoroutinesApi::class)
class NativeTrieEnglishRulesTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val dispatcher = UnconfinedTestDispatcher()
    private lateinit var scope: TestScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var engine: NativeTrieSuggestionEngine

    private val pairs = TypingModel.file(File("src/main/assets/spatial/en.hextm"), "en")
    private val on = NativeTrieSuggestionEngine.EnglishRules(hostAddsCapitals = true, pairs = pairs)

    @Before
    fun setUp() {
        scope = TestScope(dispatcher)
        dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { tempFolder.newFile("english_rules.preferences_pb") },
        )
    }

    @After
    fun tearDown() {
        engine.close()
        scope.cancel()
    }

    private suspend fun start(language: String, handle: NativeTrieHandle = EnglishHandle()) {
        dataStore.edit { it[PreferenceKeys.KEYBOARD_LANGUAGE] = language }
        engine = NativeTrieSuggestionEngine(dataStore, scope, { _, _ -> handle }, dispatcher)
    }

    private fun result(
        input: String,
        textBeforeCursor: String? = input,
        rules: NativeTrieSuggestionEngine.EnglishRules? = on,
    ): NativeTrieSuggestionEngine.SuggestionResult {
        requireNotNull(engine.requestSuggestions(input, textBeforeCursor = textBeforeCursor, englishRules = rules))
        dispatcher.scheduler.advanceUntilIdle()
        return engine.suggestionResults.value
    }

    @Test
    fun `the pronoun takes its capital mid-sentence, as Space writes and the bar shows it`() = runTest(dispatcher) {
        start("en")
        advanceUntilIdle()
        val i = result("i", "so i")
        assertEquals("I", i.primaryCorrection)
        assertTrue(i.knownInputDominance)
        assertTrue(i.ruleCorrection)
        assertEquals("I", i.suggestions.first())
        assertEquals("I'm", result("im", "so im").primaryCorrection)
        assertEquals("I'll", result("i'll", "so i'll").primaryCorrection)
    }

    @Test
    fun `on by default on an English keyboard, with no switch written`() = runTest(dispatcher) {
        start("en")
        advanceUntilIdle()
        // The keyboard's language is the only preference written: nothing turns the rules on.
        assertEquals(setOf(PreferenceKeys.KEYBOARD_LANGUAGE), dataStore.data.first().asMap().keys)
        val rules = requireNotNull(
            NativeTrieSuggestionEngine.EnglishRules.forKeyboard(SupportedLanguage.ENGLISH, hostAddsCapitals = true, { pairs }),
        )
        assertEquals("I", result("i", "i", rules).primaryCorrection)
        // `Its` starting a sentence, revised once the next word is kept (the service's contextRevision).
        val revision = requireNotNull(
            EnglishContextChoice.revision("Its raining", "raining", "Its ", requireNotNull(rules.pairs), rules.hostAddsCapitals) { true },
        )
        assertEquals("It's raining", "Its raining".dropLast(revision.span.length) + revision.replacement)
        // Another keyboard gets no rules, and never maps the English model.
        for (language in listOf(SupportedLanguage.FRENCH, SupportedLanguage.SPANISH, SupportedLanguage.GERMAN)) {
            val rules = NativeTrieSuggestionEngine.EnglishRules.forKeyboard(language, hostAddsCapitals = true, {
                throw AssertionError("English model read on a $language keyboard")
            })
            assertNull(rules)
        }
    }

    @Test
    fun `wont and the context choice act on a word the engine keeps`() = runTest(dispatcher) {
        start("en")
        advanceUntilIdle()
        assertEquals("won't", result("wont", "I wont").primaryCorrection)
        val its = result("its", "I think its")
        assertEquals("it's", its.primaryCorrection)
        assertEquals("it's", its.suggestions.first())
        assertNull(result("its", "the dog hurt its").primaryCorrection)
        assertEquals("I'd", result("id", "id").primaryCorrection)
    }

    @Test
    fun `switch off, nothing changes`() = runTest(dispatcher) {
        start("en")
        advanceUntilIdle()
        for ((input, context) in listOf("i" to "so i", "wont" to "I wont", "its" to "I think its")) {
            val kept = result(input, context, rules = null)
            assertNull(input, kept.primaryCorrection)
            assertFalse(input, kept.knownInputDominance)
        }
        // `im` is in the profile's overrides, read with the rules off (#509): no capital without them.
        assertEquals("i'm", result("im", "so im", rules = null).primaryCorrection)
    }

    @Test
    fun `a contraction typed without its apostrophe takes it, with or without the rules (#509)`() = runTest(dispatcher) {
        start("en")
        advanceUntilIdle()
        // `dont` is a word of the English list, as in the shipped trie: only the override changes it.
        for (rules in listOf(null, on)) {
            val dont = result("dont", "I dont", rules)
            assertEquals("don't", dont.primaryCorrection)
            assertTrue(dont.knownInputDominance)
            assertTrue(dont.ruleCorrection)
            assertEquals("don't", dont.suggestions.first())
            assertEquals("Don't", result("Dont", "Dont", rules).primaryCorrection)
            // iOS capitalises the first letter only (`OverrideLookupTests.swift:138-140`).
            assertEquals("Don't", result("DONT", "DONT", rules).primaryCorrection)
        }
        // A contraction that is also a word stays out of the table (iOS `English.swift:15-18`).
        for (word in listOf("well", "were", "hell", "shell")) {
            assertNull(word, result(word, "we $word", rules = null).primaryCorrection)
        }
    }

    @Test
    fun `the override outranks a learned word, as on iOS`() = runTest(dispatcher) {
        start("en")
        advanceUntilIdle()
        engine.personalDictionary.learnWord("dont")
        advanceUntilIdle()
        val dont = result("dont", "I dont", rules = null)
        assertEquals("don't", dont.primaryCorrection)
        // The marker the Space path reads to let the override past the learned-word veto.
        assertTrue(dont.languageOverride)
        assertFalse(result("well", "we well", rules = null).languageOverride)
    }

    @Test
    fun `a field without capitals gets none`() = runTest(dispatcher) {
        start("en")
        advanceUntilIdle()
        val noCapitals = on.copy(hostAddsCapitals = false)
        assertNull(result("i", "so i", noCapitals).primaryCorrection)
        assertEquals("i'd", result("id", "id", noCapitals).primaryCorrection)
    }

    @Test
    fun `a learned word stays`() = runTest(dispatcher) {
        start("en")
        advanceUntilIdle()
        engine.personalDictionary.learnWord("i")
        engine.personalDictionary.learnWord("its")
        advanceUntilIdle()
        assertNull(result("i", "so i").primaryCorrection)
        assertNull(result("its", "I think its").primaryCorrection)
    }

    @Test
    fun `French is untouched`() = runTest(dispatcher) {
        start("fr")
        advanceUntilIdle()
        assertNull(result("i", "so i").primaryCorrection)
        assertNull(result("wont", "I wont").primaryCorrection)
        assertNull(result("dont", "je dont", rules = null).primaryCorrection)
    }

    @Test
    fun `a known word the trie reads as a contraction is left to the context choice`() = runTest(dispatcher) {
        // The trie's reading of a known word never reaches Space; the English rules must not
        // make it (CodeRabbit on #454).
        start("en", EnglishHandle(corrections = mapOf("ill" to "i'll", "id" to "i'd")))
        advanceUntilIdle()
        // Space writes a known word's correction only when the input yields to it.
        for ((input, context) in listOf("ill" to "she is very ill", "id" to "my id")) {
            val kept = result(input, context)
            assertFalse(context, kept.knownInputDominance)
            assertFalse(context, kept.ruleCorrection)
        }
        assertEquals("I'll", result("ill", "I think ill").primaryCorrection)
    }

    @Test
    fun `learned completions stay in the bar beside the English spelling`() = runTest(dispatcher) {
        start("en")
        advanceUntilIdle()
        engine.personalDictionary.learnWord("iseldra")
        advanceUntilIdle()
        val i = result("i", "so i")
        assertEquals("I", i.primaryCorrection)
        assertEquals(listOf("I", "iseldra"), i.suggestions)
    }

    /**
     * `i`, `its`, `id`, `ill` and `wont` are words the trie keeps; `im` has no candidate.
     * [corrections] are the trie's one reading of a word, at a cheap cost.
     */
    private class EnglishHandle(private val corrections: Map<String, String> = emptyMap()) : NativeTrieHandle {
        private val known = setOf("i", "its", "id", "ill", "wont", "i'll", "i'd", "well", "dont")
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
