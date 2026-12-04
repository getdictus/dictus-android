package dev.pivisolutions.dictus.ime.suggestion

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import dev.pivisolutions.dictus.trie.TrieCorrection
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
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

/** The bilingual check of #433 inside the suggestion engine: what Space writes, switch on and off. */
@OptIn(ExperimentalCoroutinesApi::class)
class NativeTrieBilingualTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val dispatcher = UnconfinedTestDispatcher()
    private lateinit var scope: TestScope
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var engine: NativeTrieSuggestionEngine
    private val opened = mutableListOf<String>()
    private val handles = mutableListOf<TableHandle>()

    // iOS's numbers (dictus-ios `LanguageDetectionStubs.swift`, `BilingualCheckSentenceStartTests.swift`),
    // in nats below each language's top word, with the corrections iOS's engines made.
    private val french = mapOf(
        "camp" to -5.71, "ils" to -2.28, "téléphone" to -5.37, "je" to -0.31, "pense" to -3.0, "que" to -1.0,
        "on" to -1.37, "se" to -2.01, "fait" to -2.52, "un" to -0.85,
        "juste" to -4.07, "demain" to -4.46, "matin" to -4.59, "oui" to -2.49,
    )
    private val english = mapOf(
        "call" to -4.75, "its" to -3.78, "telephone" to -5.91, "camp" to -6.49, "on" to -1.82,
        "the" to 0.0, "judge" to -6.62, "see" to -3.52, "you" to -2.04, "tomorrow" to -7.01, "oki" to -9.47,
    )
    private val frenchFixes = mapOf(
        "call" to "camp", "its" to "ils", "telephone" to "téléphone", "jusge" to "juste", "oji" to "oui",
    )
    private val englishFixes = mapOf("teh" to "the", "jusge" to "judge", "oji" to "oki")

    @Before
    fun setUp() {
        scope = TestScope(dispatcher)
        dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { tempFolder.newFile("bilingual.preferences_pb") },
        )
    }

    @After
    fun tearDown() {
        engine.close()
        scope.cancel()
    }

    private suspend fun start(language: String, bilingual: Boolean) {
        dataStore.edit { it[PreferenceKeys.KEYBOARD_LANGUAGE] = language }
        engine = NativeTrieSuggestionEngine(dataStore, scope, { asset, _ ->
            opened += asset
            when (asset) {
                "fr_spellcheck.dict" -> TableHandle(french, frenchFixes)
                "en_spellcheck.dict" -> TableHandle(english, englishFixes)
                else -> TableHandle(emptyMap())
            }.also(handles::add)
        }, dispatcher)
        engine.setBilingualAutocorrect(bilingual)
    }

    /** The assets of the activation in force: the switch lands after the first one, which opens the keyboard language alone. */
    private fun lastActivation(): List<String> = opened.drop(1)

    private fun result(input: String, textBeforeCursor: String): NativeTrieSuggestionEngine.SuggestionResult {
        requireNotNull(engine.requestSuggestions(input, textBeforeCursor = textBeforeCursor))
        dispatcher.scheduler.advanceUntilIdle()
        return engine.suggestionResults.value
    }

    @Test
    fun `switch off, the French keyboard corrects English words as develop does`() = runTest(dispatcher) {
        start("fr", bilingual = false)
        advanceUntilIdle()
        assertEquals(listOf("fr_spellcheck.dict"), opened)
        assertEquals("camp", result("call", "on se fait un call").primaryCorrection)
        assertEquals("Ils", result("Its", "Its").primaryCorrection)
    }

    @Test
    fun `switch on, a word English likes better stays and the bar offers French's reading`() = runTest(dispatcher) {
        start("fr", bilingual = true)
        advanceUntilIdle()
        assertEquals(listOf("fr_spellcheck.dict", "en_spellcheck.dict"), lastActivation())
        val call = result("call", "on se fait un call")
        assertNull(call.primaryCorrection)
        assertTrue(call.keepsTypedWord)
        assertTrue(call.ruleCorrection)
        assertFalse(call.correctsTypedWord)
        assertEquals("camp", call.suggestions.first())
    }

    @Test
    fun `switch on, an English word starting a sentence stays, not inside a French one`() = runTest(dispatcher) {
        start("fr", bilingual = true)
        advanceUntilIdle()
        assertNull(result("Its", "Its").primaryCorrection)
        assertNull(result("Its", "Bonjour. Its").primaryCorrection)
        assertEquals("ils", result("its", "je pense que its").primaryCorrection)
    }

    @Test
    fun `switch on, accents are still put back`() = runTest(dispatcher) {
        start("fr", bilingual = true)
        advanceUntilIdle()
        assertEquals("téléphone", result("telephone", "mon telephone").primaryCorrection)
    }

    // PR 2/5: the partner's own corrections (iOS `otherFixes`, `otherByLean`)

    @Test
    fun `switch off, a typo only English fixes stays as typed`() = runTest(dispatcher) {
        start("fr", bilingual = false)
        advanceUntilIdle()
        assertNull(result("teh", "teh").primaryCorrection)
        assertEquals("juste", result("jusge", "see you tomorrow jusge").primaryCorrection)
    }

    @Test
    fun `switch on, a typo only English fixes takes English's fix, bold in the bar`() = runTest(dispatcher) {
        start("fr", bilingual = true)
        advanceUntilIdle()
        val teh = result("teh", "teh")
        assertEquals("the", teh.primaryCorrection)
        assertTrue(teh.correctsTypedWord)
        assertTrue(teh.ruleCorrection)
        assertEquals("the", teh.suggestions.first())
        assertEquals("The", result("Teh", "Teh").primaryCorrection)
    }

    /** iOS `testTheWordsBeforeChooseTheOtherLanguagesFix` and its counterparts, through the engine. */
    @Test
    fun `switch on, the words before choose between the two fixes`() = runTest(dispatcher) {
        start("fr", bilingual = true)
        advanceUntilIdle()
        assertEquals("judge", result("jusge", "see you tomorrow jusge").primaryCorrection)
        assertEquals("juste", result("jusge", "demain matin jusge").primaryCorrection)
        // A new paragraph leaves the English line above out of the lean.
        assertEquals("Oui", result("Oji", "see you tomorrow \n\nOji").primaryCorrection)
    }

    @Test
    fun `the English keyboard pairs with French`() = runTest(dispatcher) {
        start("en", bilingual = true)
        advanceUntilIdle()
        assertEquals(listOf("en_spellcheck.dict", "fr_spellcheck.dict"), lastActivation())
    }

    @Test
    fun `Spanish has no partner`() = runTest(dispatcher) {
        start("es", bilingual = true)
        advanceUntilIdle()
        assertEquals(listOf("es_spellcheck.dict"), lastActivation())
    }

    @Test
    fun `turning the switch off releases the partner, closing releases both`() = runTest(dispatcher) {
        start("fr", bilingual = true)
        advanceUntilIdle()
        engine.setBilingualAutocorrect(false)
        advanceUntilIdle()
        assertEquals(listOf("fr_spellcheck.dict", "en_spellcheck.dict", "fr_spellcheck.dict"), lastActivation())
        assertEquals(listOf(1, 1, 1, 0), handles.map { it.closeCount })
        assertEquals("camp", result("call", "on se fait un call").primaryCorrection)
        engine.close()
        assertEquals(listOf(1, 1, 1, 1), handles.map { it.closeCount })
    }

    /** A trie answering from a table of nats, stored as the asset builders store frequencies. */
    private class TableHandle(
        private val words: Map<String, Double>,
        private val fixes: Map<String, String> = emptyMap(),
    ) : NativeTrieHandle {
        var closeCount = 0
        private val top = 1_000_000L

        private fun stored(word: String) =
            words[word]?.let { ((1 + it / ln(1.0 + top)) * 65535).roundToInt().coerceIn(0, 65535) } ?: 0

        override fun wordExists(word: String) = word in words
        override fun frequency(word: String) = stored(word)
        override fun maxFrequency() = top
        override fun complete(prefix: String, maxResults: Int): List<String> = emptyList()
        override fun correctionCandidates(word: String, maxEditDistance: Float, maxResults: Int) =
            listOfNotNull(fixes[word.lowercase()]?.let { TrieCorrection(it, 0.4f, stored(it)) })
        override fun close() {
            closeCount++
        }
    }
}
