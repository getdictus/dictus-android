package dev.pivisolutions.dictus.ime.suggestion

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import dev.pivisolutions.dictus.ime.bilingual.BilingualCheck
import dev.pivisolutions.dictus.ime.language.SupportedLanguage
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
        "juste" to -4.07, "demain" to -4.46, "matin" to -4.59, "oui" to -2.49, "toi" to -2.74,
    )
    private val english = mapOf(
        "call" to -4.75, "its" to -3.78, "telephone" to -5.91, "camp" to -6.49, "on" to -1.82,
        "the" to 0.0, "judge" to -6.62, "see" to -3.52, "you" to -2.04, "tomorrow" to -7.01, "oki" to -9.47,
    )
    private val frenchFixes = mapOf(
        "call" to "camp", "its" to "ils", "telephone" to "téléphone", "jusge" to "juste", "oji" to "oui",
        "you" to "toi",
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

    private suspend fun start(language: String, bilingual: Boolean?) {
        dataStore.edit { it[PreferenceKeys.KEYBOARD_LANGUAGE] = language }
        bilingual?.let { setBilingual(it) }
        engine = NativeTrieSuggestionEngine(dataStore, scope, { asset, _ ->
            opened += asset
            when (asset) {
                "fr_spellcheck.dict" -> TableHandle(french, frenchFixes, predictions = listOf("demain"))
                "en_spellcheck.dict" -> TableHandle(english, englishFixes, predictions = listOf("soon"))
                else -> TableHandle(emptyMap())
            }.also(handles::add)
        }, dispatcher)
    }

    private suspend fun setBilingual(on: Boolean) {
        dataStore.edit { it[PreferenceKeys.KEYBOARD_BILINGUAL_AUTOCORRECT] = on }
    }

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

    /** Each keyboard start opens the two dictionaries once, not the keyboard's alone first. */
    @Test
    fun `setting never touched, the French keyboard opens English with it, once each`() = runTest(dispatcher) {
        start("fr", bilingual = null)
        advanceUntilIdle()
        assertEquals(listOf("fr_spellcheck.dict", "en_spellcheck.dict"), opened)
        assertNull(result("call", "on se fait un call").primaryCorrection)
    }

    @Test
    fun `switch on, a word English likes better stays and the bar offers French's reading`() = runTest(dispatcher) {
        start("fr", bilingual = true)
        advanceUntilIdle()
        assertEquals(listOf("fr_spellcheck.dict", "en_spellcheck.dict"), opened)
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

    // PR 3/5: the language window (iOS `LanguageWindow`, `WordLanguageVote`)

    private fun commit(vararg words: String) {
        var previous: String? = null
        for (word in words) {
            engine.wordCommitted(word, previous)
            previous = word
        }
    }

    private fun predictions(after: String): List<String> {
        requireNotNull(engine.requestPredictions(listOf(after)))
        dispatcher.scheduler.advanceUntilIdle()
        return engine.suggestionResults.value.suggestions
    }

    @Test
    fun `switch on, two English words flip the window, then English corrects and predicts`() = runTest(dispatcher) {
        start("fr", bilingual = true)
        advanceUntilIdle()
        assertEquals(listOf("demain"), predictions("you"))
        commit("see", "you")
        assertEquals(listOf("soon"), predictions("you"))
        // A typo both languages fix, no English word before it in its sentence: English's, now.
        assertEquals("judge", result("jusge", "jusge").primaryCorrection)
    }

    @Test
    fun `switch on, one English word does not flip the window`() = runTest(dispatcher) {
        start("fr", bilingual = true)
        advanceUntilIdle()
        commit("see")
        assertEquals(listOf("demain"), predictions("see"))
        assertEquals("juste", result("jusge", "jusge").primaryCorrection)
    }

    /** iOS decides a word in the window it flips (`BilingualAutocorrect.swift:209-214`): the bar shows that. */
    @Test
    fun `switch on, the word that flips the window is read in the new language`() = runTest(dispatcher) {
        start("fr", bilingual = true)
        advanceUntilIdle()
        commit("see")
        // `you` votes English and flips the window: English reads it, so French's `toi` is not offered.
        val you = result("you", "see you")
        assertNull(you.primaryCorrection)
        assertTrue(you.isKnownWord)
    }

    /** The debug log's path: the English window corrects as English's own, not as the partner's fix (PR 2). */
    @Test
    fun `the trace tells the English window from the partner's fix`() = runTest(dispatcher) {
        start("fr", bilingual = true)
        advanceUntilIdle()
        assertEquals(
            NativeTrieSuggestionEngine.BilingualTrace(SupportedLanguage.FRENCH, BilingualCheck.Rule.OTHER_FIXES),
            result("teh", "teh").bilingual,
        )
        commit("see", "you")
        assertEquals(
            NativeTrieSuggestionEngine.BilingualTrace(SupportedLanguage.ENGLISH, BilingualCheck.Rule.ACTIVE),
            result("jusge", "jusge").bilingual,
        )
    }

    /** PR 4/5: the spatial decoder reads whether the other language has the word (iOS `otherLanguageKnowsWord`). */
    @Test
    fun `the trace says whether the other language has the word`() = runTest(dispatcher) {
        start("fr", bilingual = true)
        advanceUntilIdle()
        assertTrue(result("call", "on se fait un call").bilingual!!.otherKnowsWord)
        assertFalse(result("teh", "teh").bilingual!!.otherKnowsWord)
    }

    /**
     * #471's bench, `mixed-1071` sentence 0: `It's raining franchement its a good idea` gave `ils` for
     * the second `its`. The tries' own numbers (Android's `fr_spellcheck.dict` and `en_spellcheck.dict`,
     * read on 2026-12-04) and the scorer's order (its native `correct`, run on the host): French reaches
     * `its` as `lits`, `dits` then `ils`, and `raining` as `raisin`, `raisins`, `running`. iOS's vote
     * reads the scorer's first (`TrieLanguageEvidence.swift:32`): `Its` then votes English at the clip,
     * `raining` flips the window, and English keeps the second `its`.
     */
    @Test
    fun `after It's raining franchement, its stays English`() = runTest(dispatcher) {
        val frenchTrie = TableHandle(
            mapOf(
                "ils" to -2.28, "lits" to -7.76, "dits" to -9.41, "raisin" to -8.57, "raisins" to -8.93,
                "running" to -11.04, "franchement" to -6.79,
            ),
            scored = mapOf("its" to listOf("lits", "dits", "ils"), "raining" to listOf("raisin", "raisins", "running")),
        )
        val englishTrie = TableHandle(mapOf("its" to -3.52, "raining" to -9.03))
        dataStore.edit { it[PreferenceKeys.KEYBOARD_LANGUAGE] = "fr" }
        engine = NativeTrieSuggestionEngine(dataStore, scope, { asset, _ ->
            if (asset == "en_spellcheck.dict") englishTrie else frenchTrie
        }, dispatcher)
        advanceUntilIdle()
        engine.wordCommitted("Its", null)
        engine.wordCommitted("raining", "it's")
        engine.wordCommitted("franchement", "raining")
        val its = result("its", "It's raining franchement its")
        assertNull(its.primaryCorrection)
        assertEquals(SupportedLanguage.ENGLISH, its.bilingual?.language)
    }

    @Test
    fun `switch off, no trace`() = runTest(dispatcher) {
        start("fr", bilingual = false)
        advanceUntilIdle()
        assertNull(result("teh", "teh").bilingual)
    }

    /**
     * CodeRabbit on #468: words ended before the dictionary is opened again (language, layout or
     * switch change) do not vote in the new activation's window, which starts in the keyboard's language.
     */
    @Test
    fun `words ended before a new activation do not flip its fresh window`() = runTest(dispatcher) {
        start("fr", bilingual = true)
        advanceUntilIdle()
        commit("see", "you")
        setBilingual(false)
        advanceUntilIdle()
        setBilingual(true)
        advanceUntilIdle()
        assertEquals(listOf("demain"), predictions("you"))
        assertEquals("juste", result("jusge", "jusge").primaryCorrection)
    }

    @Test
    fun `switch off, committed words move nothing`() = runTest(dispatcher) {
        start("fr", bilingual = false)
        advanceUntilIdle()
        commit("see", "you")
        assertEquals(listOf("demain"), predictions("you"))
        assertEquals("juste", result("jusge", "jusge").primaryCorrection)
    }

    /** Words ended while no lookup reads them: the oldest go, the newest still turn the window. */
    @Test
    fun `pending words are capped, the last ones vote`() = runTest(dispatcher) {
        start("fr", bilingual = true)
        advanceUntilIdle()
        val typed = (1..1000).map { "mot$it" }
        commit(*typed.toTypedArray(), "see", "you", "see", "you")
        assertEquals("judge", result("jusge", "jusge").primaryCorrection)
        val voted = handles.flatMap { it.read }.toSet() intersect typed.toSet()
        assertTrue("${voted.size} words voted", voted.size < 100)
        assertTrue("mot1000" in voted)
    }

    @Test
    fun `the English keyboard pairs with French once the user chose it`() = runTest(dispatcher) {
        dataStore.edit { it[PreferenceKeys.KEYBOARD_PARTNER_LANGUAGE] = "fr" }
        start("en", bilingual = true)
        advanceUntilIdle()
        assertEquals(listOf("en_spellcheck.dict", "fr_spellcheck.dict"), opened)
    }

    /** iOS #1144: `tbh` → `Tu`, `idk` → `Ici` on an English keyboard with French behind it. */
    @Test
    fun `the English keyboard with no sign of French stays monolingual`() = runTest(dispatcher) {
        start("en", bilingual = true)
        advanceUntilIdle()
        assertEquals(listOf("en_spellcheck.dict"), opened)
        dataStore.edit { it[PreferenceKeys.TRANSCRIPTION_LANGUAGE] = "fr" }
        advanceUntilIdle()
        assertEquals(listOf("en_spellcheck.dict", "fr_spellcheck.dict"), opened.drop(1))
    }

    @Test
    fun `Spanish has no partner, and its dictionary is not opened again`() = runTest(dispatcher) {
        start("es", bilingual = true)
        advanceUntilIdle()
        assertEquals(listOf("es_spellcheck.dict"), opened)
    }

    @Test
    fun `turning the switch off releases the partner, closing releases both`() = runTest(dispatcher) {
        start("fr", bilingual = true)
        advanceUntilIdle()
        setBilingual(false)
        advanceUntilIdle()
        assertEquals(listOf("fr_spellcheck.dict", "en_spellcheck.dict", "fr_spellcheck.dict"), opened)
        assertEquals(listOf(1, 1, 0), handles.map { it.closeCount })
        assertEquals("camp", result("call", "on se fait un call").primaryCorrection)
        engine.close()
        assertEquals(listOf(1, 1, 1), handles.map { it.closeCount })
    }

    /** A trie answering from a table of nats, stored as the asset builders store frequencies. */
    private class TableHandle(
        private val words: Map<String, Double>,
        private val fixes: Map<String, String> = emptyMap(),
        private val predictions: List<String> = emptyList(),
        /** Every reading the trie's scorer lists for a word, in its order, each one edit away. */
        private val scored: Map<String, List<String>> = emptyMap(),
    ) : NativeTrieHandle {
        override val hasNgram = predictions.isNotEmpty()
        override fun predictAfterWord(word: String, maxResults: Int) = predictions.take(maxResults)

        var closeCount = 0
        private val top = 1_000_000L

        private fun stored(word: String) =
            words[word]?.let { ((1 + it / ln(1.0 + top)) * 65535).roundToInt().coerceIn(0, 65535) } ?: 0

        override fun wordExists(word: String) = word in words
        override fun frequency(word: String) = stored(word)
        override fun maxFrequency() = top
        override fun complete(prefix: String, maxResults: Int): List<String> = emptyList()
        /** The words whose corrections were asked for: a vote asks for those of an unknown word. */
        val read = mutableListOf<String>()
        override fun correctionCandidates(word: String, maxEditDistance: Float, maxResults: Int): List<TrieCorrection> {
            read += word
            return scored[word.lowercase()]?.map { TrieCorrection(it, 1f, stored(it)) }?.take(maxResults)
                ?: listOfNotNull(fixes[word.lowercase()]?.let { TrieCorrection(it, 0.4f, stored(it)) })
        }
        override fun close() {
            closeCount++
        }
    }
}
