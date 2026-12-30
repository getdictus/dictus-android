package dev.pivisolutions.dictus.ime.suggestion

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import dev.pivisolutions.dictus.ime.input.AutoCapMode
import dev.pivisolutions.dictus.ime.input.AutoCapitalization
import dev.pivisolutions.dictus.ime.input.AutocorrectEditorSnapshot
import dev.pivisolutions.dictus.ime.input.CorrectionContext
import dev.pivisolutions.dictus.ime.input.CorrectionContextExtractor
import dev.pivisolutions.dictus.ime.input.CorrectionLanguageIdentity
import dev.pivisolutions.dictus.ime.language.KeyboardLayout
import dev.pivisolutions.dictus.ime.language.SupportedLanguage
import dev.pivisolutions.dictus.ime.language.cycleKeyboardLanguage
import dev.pivisolutions.dictus.ime.model.ShiftState
import dev.pivisolutions.dictus.trie.TrieCorrection
import dev.pivisolutions.dictus.trie.TrieKeyboardLayout
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.CountDownLatch
import java.util.Collections
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@OptIn(ExperimentalCoroutinesApi::class)
class NativeTrieSuggestionEngineTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val dispatcher = UnconfinedTestDispatcher()
    private lateinit var scope: TestScope
    private lateinit var dataStore: DataStore<Preferences>
    private val engines = mutableListOf<NativeTrieSuggestionEngine>()

    @Before
    fun setUp() {
        scope = TestScope(dispatcher)
        dataStore = PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = { tempFolder.newFile("native_trie.preferences_pb") },
        )
        // One dictionary per activation here; NativeTrieBilingualTest covers the pair, on by default (#433).
        runTest(dispatcher) { dataStore.edit { it[PreferenceKeys.KEYBOARD_BILINGUAL_AUTOCORRECT] = false } }
    }

    @After
    fun tearDown() {
        engines.forEach(NativeTrieSuggestionEngine::close)
        scope.cancel()
    }

    @Test
    fun `activation atomically publishes language resolved layout and native metadata`() =
        runTest(dispatcher) {
            dataStore.edit {
                it[PreferenceKeys.KEYBOARD_LANGUAGE] = "en"
                it[PreferenceKeys.KEYBOARD_LAYOUT] = "azerty"
            }
            val opener = FakeOpener(mutableListOf(Result.success(FakeHandle(hasNgram = true))))
            val engine = createEngine(opener)
            advanceUntilIdle()

            val activation = requireNotNull(engine.activation.value)
            assertEquals(SupportedLanguage.ENGLISH, activation.language)
            assertEquals(KeyboardLayout.AZERTY, activation.layout)
            assertEquals("en_spellcheck.dict", activation.profile.nativeDictionaryAssetName)
            assertTrue(activation.hasNgram)
            assertEquals(
                OpenRequest("en_spellcheck.dict", TrieKeyboardLayout.AZERTY),
                opener.requests.single(),
            )
        }

    /** #134: the bar's language switch must bring that language's own layout, not the last one. */
    @Test
    fun `cycling from French to English opens English on its own layout`() = runTest(dispatcher) {
        dataStore.edit {
            it[PreferenceKeys.KEYBOARD_LANGUAGE] = "fr"
            it[PreferenceKeys.KEYBOARD_LAYOUT] = "azerty"
            it[PreferenceKeys.HAS_COMPLETED_ONBOARDING] = true
        }
        val opener = FakeOpener(
            mutableListOf(Result.success(FakeHandle()), Result.success(FakeHandle())),
        )
        val engine = createEngine(opener)
        advanceUntilIdle()

        cycleKeyboardLanguage(dataStore)
        advanceUntilIdle()

        assertEquals(SupportedLanguage.ENGLISH, engine.activation.value?.language)
        assertEquals(KeyboardLayout.QWERTY, engine.activation.value?.layout)
        assertEquals(
            listOf(
                OpenRequest("fr_spellcheck.dict", TrieKeyboardLayout.AZERTY),
                OpenRequest("en_spellcheck.dict", TrieKeyboardLayout.QWERTY),
            ),
            opener.requests,
        )
    }

    @Test
    fun `Spanish activation publishes matching profile assets and QWERTY default atomically`() =
        runTest(dispatcher) {
            dataStore.edit { it[PreferenceKeys.KEYBOARD_LANGUAGE] = "es" }
            val opener = FakeOpener(mutableListOf(Result.success(FakeHandle(hasNgram = true))))
            val engine = createEngine(opener)
            advanceUntilIdle()

            val activation = requireNotNull(engine.activation.value)
            assertEquals(SupportedLanguage.SPANISH, activation.language)
            assertEquals(KeyboardLayout.QWERTY, activation.layout)
            assertEquals("es_spellcheck.dict", activation.profile.nativeDictionaryAssetName)
            assertTrue(activation.hasNgram)
            assertEquals(
                OpenRequest("es_spellcheck.dict", TrieKeyboardLayout.QWERTY),
                opener.requests.single(),
            )
        }

    @Test
    fun `German activation publishes matching profile assets and QWERTZ default atomically`() =
        runTest(dispatcher) {
            dataStore.edit { it[PreferenceKeys.KEYBOARD_LANGUAGE] = "de" }
            val opener = FakeOpener(mutableListOf(Result.success(FakeHandle(hasNgram = true))))
            val engine = createEngine(opener)
            advanceUntilIdle()

            val activation = requireNotNull(engine.activation.value)
            assertEquals(SupportedLanguage.GERMAN, activation.language)
            assertEquals(KeyboardLayout.QWERTZ, activation.layout)
            assertEquals("de_spellcheck.dict", activation.profile.nativeDictionaryAssetName)
            assertTrue(activation.hasNgram)
            assertEquals(
                OpenRequest("de_spellcheck.dict", TrieKeyboardLayout.QWERTZ),
                opener.requests.single(),
            )
        }

    @Test
    fun `failed switch retains the previous complete activation and handle`() = runTest(dispatcher) {
        val french = FakeHandle(prefix = listOf("bonjour"))
        val opener = FakeOpener(mutableListOf(Result.success(french), Result.failure(Error("no en"))))
        val engine = createEngine(opener)
        advanceUntilIdle()
        val initial = requireNotNull(engine.activation.value)

        dataStore.edit { it[PreferenceKeys.KEYBOARD_LANGUAGE] = "en" }
        advanceUntilIdle()

        assertSame(initial, engine.activation.value)
        assertEquals(SupportedLanguage.FRENCH, engine.activation.value?.language)
        assertEquals(listOf("bonjour"), engine.getSuggestions("bo"))
        assertEquals(0, french.closeCount)
    }

    @Test
    fun `stale rapid switch cannot replace newer activation and stale handle closes once`() =
        runTest(dispatcher) {
            val french = FakeHandle(prefix = listOf("bonjour"))
            val stale = FakeHandle(prefix = listOf("hello"))
            val newest = FakeHandle(prefix = listOf("bonne"))
            val staleStarted = CountDownLatch(1)
            val releaseStale = CountDownLatch(1)
            val allOpened = CountDownLatch(3)
            val calls = AtomicInteger()
            val opener = object : NativeTrieOpener {
                override fun open(assetName: String, layout: TrieKeyboardLayout): NativeTrieHandle {
                    return when (calls.incrementAndGet()) {
                        1 -> french
                        2 -> {
                            staleStarted.countDown()
                            check(releaseStale.await(5, TimeUnit.SECONDS))
                            stale
                        }
                        else -> newest
                    }.also {
                        allOpened.countDown()
                    }
                }
            }
            val executor = Executors.newSingleThreadExecutor()
            val blockingDispatcher = executor.asCoroutineDispatcher()
            try {
                val engine = NativeTrieSuggestionEngine(dataStore, scope, opener, blockingDispatcher)
                    .also(engines::add)
                runCurrent()
                while (engine.activation.value == null) Thread.yield()

                dataStore.edit { it[PreferenceKeys.KEYBOARD_LANGUAGE] = "en" }
                runCurrent()
                assertTrue(staleStarted.await(5, TimeUnit.SECONDS))
                dataStore.edit { it[PreferenceKeys.KEYBOARD_LANGUAGE] = "fr" }
                runCurrent()
                releaseStale.countDown()
                assertTrue(allOpened.await(5, TimeUnit.SECONDS))
                // allOpened fires inside open(), before the engine publishes or closes the handle
                // it returned. Each activation is one non-suspending task on this single thread,
                // so a task queued now runs only after the newest one has been published.
                executor.submit {}.get(5, TimeUnit.SECONDS)

                assertEquals(SupportedLanguage.FRENCH, engine.activation.value?.language)
                assertEquals(listOf("bonne"), engine.getSuggestions("bo"))
                assertEquals(1, stale.closeCount)
            } finally {
                releaseStale.countDown()
                blockingDispatcher.close()
                executor.shutdownNow()
            }
        }

    @Test
    fun `query merging ranking exact filtering and limits preserve learned OOV prefixes`() =
        runTest(dispatcher) {
            val handle = FakeHandle(
                prefix = listOf("Bon", "bonjour", "bonsoir", "bonus"),
                fuzzy = listOf("BON", "bonne", "bond"),
            )
            val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
            advanceUntilIdle()
            engine.personalDictionary.recordWordTyped("bond")
            engine.personalDictionary.recordWordTyped("bond")
            engine.personalDictionary.recordWordTyped("bonzai")
            engine.personalDictionary.recordWordTyped("bonzai")
            advanceUntilIdle()

            assertEquals(listOf("bond", "bonzai", "bonjour"), engine.getSuggestions("bOn", 3))
            assertEquals(listOf(6, 10), handle.requestedLimits)
            assertTrue(engine.getSuggestions("bon", 0).isEmpty())
        }

    @Test
    fun `learned suggestion disappears after the dictionary is cleared`() = runTest(dispatcher) {
        val handle = FakeHandle(prefix = listOf("bonjour"))
        val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
        advanceUntilIdle()
        engine.personalDictionary.recordWordTyped("bonzai")
        engine.personalDictionary.recordWordTyped("bonzai")
        advanceUntilIdle()
        assertEquals(listOf("bonzai", "bonjour"), engine.getSuggestions("bon"))

        PersonalDictionary.clear(dataStore)
        advanceUntilIdle()

        assertEquals(listOf("bonjour"), engine.getSuggestions("bon"))
    }

    @Test
    fun `canonical equivalent native exact result is filtered`() = runTest(dispatcher) {
        val handle = FakeHandle(prefix = listOf("CA\u0301FE"))
        val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
        advanceUntilIdle()

        assertTrue(engine.getSuggestions("CÁFE").isEmpty())
    }

    @Test
    fun `canonical equivalent learned and native results are deduplicated`() = runTest(dispatcher) {
        val handle = FakeHandle(prefix = listOf("CÁFE"))
        val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
        advanceUntilIdle()
        engine.personalDictionary.recordWordTyped("CA\u0301FE")
        engine.personalDictionary.recordWordTyped("CA\u0301FE")
        advanceUntilIdle()

        assertEquals(listOf("cáfe"), engine.getSuggestions("ca"))
    }

    @Test
    fun `request identity advances even when text returns to the same value`() = runTest(dispatcher) {
        val engine = createEngine(FakeOpener())
        advanceUntilIdle()

        val firstA = requireNotNull(engine.requestSuggestions("a"))
        val b = requireNotNull(engine.requestSuggestions("b"))
        val secondA = requireNotNull(engine.requestSuggestions("a"))
        advanceUntilIdle()

        assertTrue(firstA < b)
        assertTrue(b < secondA)
        assertEquals(secondA, engine.suggestionResults.value.requestId)
        assertEquals("a", engine.suggestionResults.value.input)
    }

    @Test
    fun `structured result separates known words corrections and completions`() = runTest(dispatcher) {
        val handle = FakeHandle(
            knownWords = setOf("hello"),
            prefix = listOf("hello", "help"),
            // `hullo` first, at 0.4: a 5-letter word is not replaced at 1.4 on a French keyboard (#435).
            fuzzy = listOf("hullo", "hello"),
        )
        val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
        advanceUntilIdle()

        val knownRequest = requireNotNull(engine.requestSuggestions("hello"))
        advanceUntilIdle()
        assertEquals(knownRequest, engine.suggestionResults.value.requestId)
        assertTrue(engine.suggestionResults.value.isKnownWord)
        assertEquals("hullo", engine.suggestionResults.value.primaryCorrection)

        handle.fuzzyOverride = emptyList()
        val completionRequest = requireNotNull(engine.requestSuggestions("hel"))
        advanceUntilIdle()
        assertEquals(completionRequest, engine.suggestionResults.value.requestId)
        assertTrue(!engine.suggestionResults.value.isKnownWord)
        assertEquals(null, engine.suggestionResults.value.primaryCorrection)
        assertEquals(listOf("hello", "help"), engine.suggestionResults.value.suggestions)
    }

    @Test
    fun `the words before replace a known word with its other spelling`() = runTest(dispatcher) {
        // `a`, `à`, `ma` and `m'a` are all dictionary words (dictus-ios #1017).
        val handle = FakeHandle(knownWords = setOf("a", "à", "ma", "m'a"), prefix = listOf("avec"))
        val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
        advanceUntilIdle()

        fun result(input: String, textBeforeCursor: String?): NativeTrieSuggestionEngine.SuggestionResult {
            requireNotNull(engine.requestSuggestions(input, textBeforeCursor = textBeforeCursor))
            advanceUntilIdle()
            return engine.suggestionResults.value
        }

        val preposition = result("a", "je vais a")
        assertTrue(preposition.isKnownWord)
        assertTrue(preposition.knownInputDominance)
        assertEquals("à", preposition.primaryCorrection)
        assertEquals("à", preposition.suggestions.first())

        assertEquals("À", result("A", "A").primaryCorrection)
        assertEquals("m'a", result("ma", "il ma").primaryCorrection)

        for ((input, text) in listOf("a" to "il a", "ma" to "pour ma", "a" to null)) {
            val kept = result(input, text)
            assertEquals("$text", null, kept.primaryCorrection)
            assertTrue("$text", !kept.knownInputDominance)
        }
    }

    @Test
    fun `correction and suggestions follow the typed word's case`() = runTest(dispatcher) {
        // The dictionary stores lowercase words; the correction must not drop the typed capital.
        val handle = FakeHandle(prefix = listOf("bonjoru"), fuzzy = listOf("bonjour", "bonsoir"))
        val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
        advanceUntilIdle()

        val cases = mapOf(
            "Bonjoru" to listOf("Bonjour", "Bonsoir"),
            "BONJORU" to listOf("BONJOUR", "BONSOIR"),
            "bonjoru" to listOf("bonjour", "bonsoir"),
        )
        cases.forEach { (typed, expected) ->
            requireNotNull(engine.requestSuggestions(typed))
            advanceUntilIdle()
            val result = engine.suggestionResults.value
            assertEquals(typed, expected.first(), result.primaryCorrection)
            assertEquals(typed, expected, result.suggestions.filter { it.lowercase() != "bonjoru" })
        }
    }

    @Test
    fun `autocap and manual shift type the same word and get the same capitalized correction`() =
        runTest(dispatcher) {
            val handle = FakeHandle(fuzzy = listOf("bonjour"))
            val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
            advanceUntilIdle()

            // Autocap: shift armed at the start of the field, as the service decides it.
            val autoShift = ShiftState().afterAutoCapCheck(
                AutoCapitalization.shouldCapitalize(AutoCapMode.SENTENCES, ""),
            )
            // Manual: the user taps shift mid-sentence.
            val manualShift = ShiftState().afterShiftTap(isDoubleTap = false)

            listOf(autoShift, manualShift).forEach { start ->
                val typed = typeLetters(start, "bonjoru")
                assertEquals("Bonjoru", typed)
                requireNotNull(engine.requestSuggestions(typed))
                advanceUntilIdle()
                assertEquals("Bonjour", engine.suggestionResults.value.primaryCorrection)
            }
        }

    /** Types [letters] through the shift logic of KeyboardScreen (one-shot shift, no autocap mid-word). */
    private fun typeLetters(start: ShiftState, letters: String): String {
        var state = start
        return buildString {
            letters.forEach { letter ->
                append(if (state.isShifted) letter.uppercaseChar() else letter)
                state = state.afterLetterTyped().afterAutoCapCheck(
                    AutoCapitalization.shouldCapitalize(AutoCapMode.SENTENCES, this),
                )
            }
        }
    }

    @Test
    fun `German profile corrections cover required collapses and protect absent or non-dominant words`() =
        runTest(dispatcher) {
            dataStore.edit { it[PreferenceKeys.KEYBOARD_LANGUAGE] = "de" }
            val scores = mapOf(
                "tür" to 50_751, "mädchen" to 49_962, "können" to 55_946,
                "straße" to 48_560, "weiss" to 41_500, "weiß" to 52_401,
                "groß" to 48_586,
                "schon" to 56_001, "schön" to 48_916,
                "muss" to 53_572, "muß" to 50_340,
            )
            val handle = FakeHandle(
                knownWords = scores.keys,
                frequencies = scores,
                rawMaxFrequency = 1_382_028_889L,
            )
            val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
            advanceUntilIdle()

            mapOf(
                "tuer" to "tür", "maedchen" to "mädchen", "koennen" to "können",
                "strasse" to "straße", "weiss" to "weiß", "gross" to "groß",
            ).forEach { (input, correction) ->
                engine.requestSuggestions(input)
                advanceUntilIdle()
                assertEquals(correction, engine.suggestionResults.value.primaryCorrection)
                assertEquals(input == "weiss", engine.suggestionResults.value.knownInputDominance)
            }

            listOf("bauer", "schon", "muss").forEach { input ->
                engine.requestSuggestions(input)
                advanceUntilIdle()
                assertEquals(input, null, engine.suggestionResults.value.primaryCorrection)
                assertTrue(!engine.suggestionResults.value.knownInputDominance)
            }
        }

    /**
     * #393: the whole token went to the corrector, so `j'ai` became `jais`. The fuzzy lists are
     * what the native French trie returns for the whole token (host probe, issue #393).
     */
    @Test
    fun `a correct French elision is kept whole`() = runTest(dispatcher) {
        val engine = frenchElisionEngine()

        listOf("j'ai", "J'ai", "c'est", "C'est", "l'homme", "qu'il", "l’homme").forEach { typed ->
            assertEquals(typed, null, engine.correctionOnSpace(typed))
        }
    }

    /** Words the dictionary holds with their apostrophe are looked up whole, never split. */
    @Test
    fun `dictionary words with an apostrophe stay as typed`() = runTest(dispatcher) {
        val engine = frenchElisionEngine()

        listOf("d'abord", "aujourd'hui", "jusqu'à").forEach { typed ->
            assertEquals(typed, null, engine.correctionOnSpace(typed))
        }
    }

    @Test
    fun `a typo after an elision is corrected and the prefix is kept`() = runTest(dispatcher) {
        val engine = frenchElisionEngine()

        mapOf(
            "l'hmome" to "l'homme",
            "L'hmome" to "L'homme",
            "l’hmome" to "l’homme",
            "j'ao" to "j'ai",
            "qu'ik" to "qu'il",
            "s'ik" to "s'il",
            "d'abird" to "d'abord",
            "l'hotrl" to "l'hôtel",
        ).forEach { (typed, expected) ->
            assertEquals(typed, expected, engine.correctionOnSpace(typed))
        }
    }

    /** dictus-ios ElisionOnsetTests: French never elides before a consonant. */
    @Test
    fun `a correction after an elision never starts with a consonant`() = runTest(dispatcher) {
        val engine = frenchElisionEngine()

        listOf("d'cirre", "d'vptre").forEach { typed ->
            assertEquals(typed, null, engine.correctionOnSpace(typed))
            assertTrue(typed, engine.suggestionResults.value.suggestions.none { it.startsWith("d'v") })
        }
    }

    /** Only an elision prefix is split off: an English contraction typo is corrected whole. */
    @Test
    fun `an apostrophe word without an elision prefix is corrected whole`() = runTest(dispatcher) {
        dataStore.edit { it[PreferenceKeys.KEYBOARD_LANGUAGE] = "en" }
        val handle = FakeHandle(
            knownWords = setOf("don't", "t", "s"),
            fuzzyByWord = mapOf("din't" to listOf("don't"), "it'z" to listOf("it's")),
        )
        val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
        advanceUntilIdle()

        assertEquals("don't", engine.correctionOnSpace("din't"))
        assertEquals("it's", engine.correctionOnSpace("it'z"))
    }

    /** #436: the elision rules keep a correct elision and correct a typo after it as before. */
    @Test
    fun `the elision rules keep every correct elision`() = runTest(dispatcher) {
        val engine = frenchElisionEngine()

        listOf("j'ai", "J'ai", "c'est", "l'homme", "qu'il", "l’homme", "d'abord", "aujourd'hui", "jusqu'à")
            .forEach { typed -> assertEquals(typed, null, engine.correctionOnSpace(typed)) }
        mapOf("l'hmome" to "l'homme", "j'ao" to "j'ai", "qu'ik" to "qu'il").forEach { (typed, expected) ->
            assertEquals(typed, expected, engine.correctionOnSpace(typed))
        }
    }

    /**
     * #436, iOS #1079: the letter before the apostrophe. Before #436 the whole word went to the
     * corrector, which dropped the prefix (`k'ai` gave `ai`, `f'accord` gave `accord`) or found
     * nothing (`k'experiece` stayed), as the French trie answers on the host probe of #436.
     */
    @Test
    fun `the letter before the apostrophe is corrected`() = runTest(dispatcher) {
        val engine = elisionLetterEngine()

        mapOf(
            "k'experiece" to "l'expérience",
            "K'experiece" to "L'expérience",
            "k'ai" to "l'ai",
            "f'accord" to "d'accord",
        ).forEach { (typed, expected) ->
            assertEquals(typed, expected, engine.correctionOnSpace(typed))
            assertEquals(typed, true, engine.suggestionResults.value.ruleCorrection)
        }
    }

    /** The words before choose the elision; without them, the more frequent one (l' before j'). */
    @Test
    fun `the previous word picks the letter before the apostrophe, never j after je`() = runTest(dispatcher) {
        val engine = elisionLetterEngine()

        assertEquals("l'ai", engine.correctionOnSpace("k'ai"))
        assertEquals("j'ai", engine.correctionOnSpace("k'ai", previousText = "et "))
        assertEquals("l'ai", engine.correctionOnSpace("k'ai", previousText = "je "))
        // The words before chose the reading: their identity goes with it, so a changed text is caught.
        engine.correctionOnSpace("k'ai", previousText = "et ")
        assertEquals(
            correctionContext("et k'ai", "k'ai").identity,
            engine.suggestionResults.value.contextIdentity,
        )
    }

    /** A name and spoken French's own elisions are left to the trie (guards of #436). */
    @Test
    fun `a name or a spoken elision is not read as a slip`() = runTest(dispatcher) {
        val engine = elisionLetterEngine()

        listOf("O'Neill", "y'en", "p'tite").forEach { typed ->
            assertEquals(typed, null, engine.correctionOnSpace(typed))
        }
    }

    /** iOS #1079: before #436, each piece being valid, `c'c'est` was kept. */
    @Test
    fun `a doubled elision is undone`() = runTest(dispatcher) {
        val engine = elisionLetterEngine()

        mapOf("c'c'est" to "c'est", "C'c'est" to "C'est", "c'c'etait" to "c'était").forEach { (typed, expected) ->
            assertEquals(typed, expected, engine.correctionOnSpace(typed))
        }
        // Undoing the doubled elision never writes one before a consonant.
        assertEquals(null, engine.correctionOnSpace("d'd'vptre"))
    }

    /** iOS #1108: before #436, `L'IA` gave `L'AI` and `d'UX` gave `d'un` here. */
    @Test
    fun `an acronym after an elision is kept`() = runTest(dispatcher) {
        val engine = elisionLetterEngine()

        listOf("L'IA", "d'UX").forEach { typed ->
            assertEquals(typed, null, engine.correctionOnSpace(typed))
            assertEquals(typed, true, engine.suggestionResults.value.ruleCorrection)
        }
        // Not an acronym: still corrected.
        assertEquals("L'ai", engine.correctionOnSpace("L'ia"))
    }

    /** English has no elision: the rules change nothing there. */
    @Test
    fun `the elision rules leave English alone`() = runTest(dispatcher) {
        dataStore.edit { it[PreferenceKeys.KEYBOARD_LANGUAGE] = "en" }
        val handle = FakeHandle(
            knownWords = setOf("don't"),
            fuzzyByWord = mapOf("din't" to listOf("don't"), "k'ai" to listOf("kai")),
        )
        val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
        advanceUntilIdle()

        assertEquals("don't", engine.correctionOnSpace("din't"))
        assertEquals("kai", engine.correctionOnSpace("k'ai"))
    }

    private suspend fun TestScope.elisionLetterEngine(): NativeTrieSuggestionEngine {
        dataStore.edit { it[PreferenceKeys.KEYBOARD_LANGUAGE] = "fr" }
        val handle = FakeHandle(
            // `en`, `otite`, `oeil`: without the guards, `y'en`, `p'tite` and `O'Neill` would read
            // as `t'en`, `l'otite` and `L'oeil`, as they did on the real dictionary (#436).
            knownWords = setOf("ai", "est", "était", "accord", "expérience", "d'accord", "en"),
            hasNgram = true,
            fuzzyByWord = mapOf(
                "experiece" to listOf("expérience"),
                "Experiece" to listOf("expérience"),
                "etait" to listOf("était"),
                "IA" to listOf("ai"),
                "ia" to listOf("ai"),
                "UX" to listOf("un"),
                "k'ai" to listOf("ai"),
                "f'accord" to listOf("accord"),
                "tite" to listOf("otite"),
                "neill" to listOf("oeil"),
            ),
            scores = mapOf("et" to mapOf("j'ai" to 5)),
        )
        val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
        advanceUntilIdle()
        return engine
    }

    private suspend fun TestScope.frenchElisionEngine(): NativeTrieSuggestionEngine {
        dataStore.edit { it[PreferenceKeys.KEYBOARD_LANGUAGE] = "fr" }
        val handle = FakeHandle(
            knownWords = setOf(
                "ai", "est", "homme", "il", "abord", "hôtel", "d'abord", "aujourd'hui", "jusqu'à",
            ),
            fuzzyByWord = mapOf(
                "j'ai" to listOf("jais"),
                "J'ai" to listOf("jais"),
                "c'est" to listOf("brest", "best", "test"),
                "C'est" to listOf("brest", "best", "test"),
                "l'homme" to listOf("homme"),
                "l’homme" to listOf("homme"),
                "qu'il" to listOf("quil"),
                // `homme` first: two swapped letters are a cheap fix, and a French word of 5 letters
                // or more is not replaced at 1.4 (#435). `nomme` is still dropped after `l'`.
                "hmome" to listOf("homme", "nomme", "home"),
                "ao" to listOf("ai", "au", "a", "si"),
                "ik" to listOf("il", "ok", "un", "on", "in"),
                "abird" to listOf("abord", "bord", "abris"),
                "hotrl" to listOf("hôtel", "notre", "hôte"),
                "cirre" to listOf("votre", "vitre", "corde", "cidre", "cire", "dire"),
                "vptre" to listOf("votre", "notre", "vitre", "vôtre", "voter", "cotre"),
            ),
        )
        val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
        advanceUntilIdle()
        return engine
    }

    /** What Space writes, as AutocorrectInputCoordinator decides it: nothing for a known word. */
    private fun NativeTrieSuggestionEngine.correctionOnSpace(typed: String, previousText: String = ""): String? {
        val context = previousText.takeIf(String::isNotEmpty)?.let { correctionContext(it + typed, typed) }
        requireNotNull(requestSuggestions(typed, context = context, textBeforeCursor = previousText.ifEmpty { null }))
        dispatcher.scheduler.advanceUntilIdle()
        val result = suggestionResults.value
        return result.primaryCorrection.takeUnless { result.isKnownWord && !result.knownInputDominance }
    }

    @Test
    fun `context score reranks only existing native candidates with deterministic bounded ties`() =
        runTest(dispatcher) {
            // `bonjor` is within the context window of `bonheur` (iOS #997: 0.5 more at most).
            val handle = FakeHandle(
                prefix = listOf("bonjour", "bonsoir"),
                corrections = listOf(
                    TrieCorrection("bonheur", 0.4f, 40_000),
                    TrieCorrection("bonjor", 0.8f, 40_000),
                ),
                hasNgram = true,
                scores = mapOf("salut" to mapOf("bonjor" to 50_000, "bonsoir" to 50_000)),
            )
            val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
            advanceUntilIdle()
            val context = correctionContext("salut bonjr", "bonjr")

            engine.requestSuggestions("bonjr", context = context, maxResults = 4)
            advanceUntilIdle()

            assertEquals(
                listOf("bonsoir", "bonjour", "bonjor", "bonheur"),
                engine.suggestionResults.value.suggestions,
            )
            assertEquals("bonjor", engine.suggestionResults.value.primaryCorrection)
            assertEquals(context.identity, engine.suggestionResults.value.contextIdentity)
            assertEquals(
                listOf("bonjour", "bonsoir", "bonheur", "bonjor"),
                handle.scoreRequests.map { it.second },
            )
        }

    @Test
    fun `zero scores preserve fallback and known words cannot be context reranked`() = runTest(dispatcher) {
        val handle = FakeHandle(
            knownWords = setOf("bonjour"),
            prefix = listOf("bonjour", "bonsoir"),
            fuzzy = listOf("bonheur"),
            hasNgram = true,
        )
        val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
        advanceUntilIdle()

        engine.requestSuggestions("bonjr", context = correctionContext("salut bonjr", "bonjr"))
        advanceUntilIdle()
        assertEquals(listOf("bonjour", "bonsoir", "bonheur"), engine.suggestionResults.value.suggestions)
        assertEquals("bonheur", engine.suggestionResults.value.primaryCorrection)

        handle.scoreRequests.clear()
        engine.requestSuggestions("bonjour", context = correctionContext("salut bonjour", "bonjour"))
        advanceUntilIdle()
        assertTrue(engine.suggestionResults.value.isKnownWord)
        assertTrue(handle.scoreRequests.isEmpty())
    }

    @Test
    fun `context from another language or handle without ngrams is ignored`() = runTest(dispatcher) {
        val handle = FakeHandle(prefix = listOf("first", "second"), hasNgram = true)
        val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
        advanceUntilIdle()
        val englishContext = correctionContext(
            "hello frst",
            "frst",
            CorrectionLanguageIdentity(SupportedLanguage.ENGLISH, KeyboardLayout.QWERTY),
        )

        engine.requestSuggestions("frst", context = englishContext)
        advanceUntilIdle()

        assertEquals(listOf("first", "second"), engine.suggestionResults.value.suggestions)
        assertTrue(handle.scoreRequests.isEmpty())
        assertEquals(null, engine.suggestionResults.value.contextIdentity)

        engine.close()
        val noNgram = FakeHandle(
            prefix = listOf("first", "second"),
            scores = mapOf("hello" to mapOf("second" to 10_000)),
        )
        val fallbackEngine = createEngine(FakeOpener(mutableListOf(Result.success(noNgram))))
        advanceUntilIdle()
        fallbackEngine.requestSuggestions("frst", context = correctionContext("hello frst", "frst"))
        advanceUntilIdle()
        assertEquals(listOf("first", "second"), fallbackEngine.suggestionResults.value.suggestions)
        assertTrue(noNgram.scoreRequests.isEmpty())
        assertEquals(null, fallbackEngine.suggestionResults.value.contextIdentity)
    }

    @Test
    fun `two word prediction uses trigram then deduplicated bigram backoff`() = runTest(dispatcher) {
        val handle = FakeHandle(
            hasNgram = true,
            bigram = listOf("sûr", "ici", "encore"),
            trigram = listOf("sûr", "un"),
        )
        val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
        advanceUntilIdle()

        val request = requireNotNull(engine.requestPredictions(listOf("je", "suis")))
        advanceUntilIdle()

        val result = engine.suggestionResults.value
        assertEquals(request, result.requestId)
        assertEquals(NativeTrieSuggestionEngine.SuggestionMode.PREDICTION, result.mode)
        assertEquals("je suis", result.input)
        assertEquals(listOf("sûr", "un", "ici"), result.suggestions)
        assertEquals(listOf(listOf("je", "suis")), handle.trigramRequests)
        assertEquals(listOf("suis"), handle.bigramRequests)
    }

    @Test
    fun `one word prediction uses bigram and missing ngram fails closed`() = runTest(dispatcher) {
        val ngram = FakeHandle(hasNgram = true, bigram = listOf("world"))
        val engine = createEngine(FakeOpener(mutableListOf(Result.success(ngram))))
        advanceUntilIdle()
        engine.requestPredictions(listOf("hello"))
        advanceUntilIdle()
        assertEquals(listOf("world"), engine.suggestionResults.value.suggestions)
        assertTrue(ngram.trigramRequests.isEmpty())

        engine.close()
        val noNgram = FakeHandle(hasNgram = false, bigram = listOf("must-not-run"))
        val noNgramEngine = createEngine(FakeOpener(mutableListOf(Result.success(noNgram))))
        advanceUntilIdle()
        noNgramEngine.requestPredictions(listOf("hello"))
        advanceUntilIdle()
        assertTrue(noNgramEngine.suggestionResults.value.suggestions.isEmpty())
        assertTrue(noNgram.bigramRequests.isEmpty())
    }

    @Test
    fun `newer completion identity invalidates blocked prediction publication`() = runTest(dispatcher) {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val executor = Executors.newSingleThreadExecutor()
        val ioDispatcher = executor.asCoroutineDispatcher()
        val handle = object : NativeTrieHandle {
            override val hasNgram = true
            override fun complete(prefix: String, maxResults: Int) = listOf("newest")
            override fun correctionCandidates(word: String, maxEditDistance: Float, maxResults: Int) =
                emptyList<TrieCorrection>()
            override fun predictAfterWord(word: String, maxResults: Int): List<String> {
                entered.countDown()
                check(release.await(5, TimeUnit.SECONDS))
                return listOf("stale")
            }
            override fun close() = Unit
        }
        try {
            val engine = NativeTrieSuggestionEngine(
                dataStore, scope, NativeTrieOpener { _, _ -> handle }, ioDispatcher,
            ).also(engines::add)
            runCurrent()
            while (engine.activation.value == null) Thread.yield()
            engine.requestPredictions(listOf("hello"))
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            val newest = requireNotNull(engine.requestSuggestions("ne"))
            release.countDown()
            while (engine.suggestionResults.value.requestId != newest) Thread.yield()
            assertEquals(
                NativeTrieSuggestionEngine.SuggestionMode.COMPLETION,
                engine.suggestionResults.value.mode,
            )
            assertEquals(listOf("newest"), engine.suggestionResults.value.suggestions)
        } finally {
            release.countDown()
            ioDispatcher.close()
            executor.shutdownNow()
        }
    }

    @Test
    fun `accepted activation prevents blocked old handle query from publishing`() =
        runTest(dispatcher) {
            val oldQueryEntered = CountDownLatch(1)
            val releaseOldQuery = CountDownLatch(1)
            val oldQueryTaskFinished = CountDownLatch(1)
            val queryThread = AtomicReference<Thread?>()
            val oldHandle = object : NativeTrieHandle {
                override fun complete(prefix: String, maxResults: Int): List<String> {
                    queryThread.set(Thread.currentThread())
                    oldQueryEntered.countDown()
                    check(releaseOldQuery.await(5, TimeUnit.SECONDS))
                    return listOf("ancienne")
                }

                override fun correctionCandidates(
                    word: String,
                    maxEditDistance: Float,
                    maxResults: Int,
                ) = emptyList<TrieCorrection>()

                override fun close() = Unit
            }
            val newHandle = FakeHandle(prefix = listOf("hello"))
            val openCount = AtomicInteger()
            val opener = NativeTrieOpener { _, _ ->
                if (openCount.incrementAndGet() == 1) oldHandle else newHandle
            }
            val executor = object : ThreadPoolExecutor(
                2,
                2,
                0L,
                TimeUnit.MILLISECONDS,
                LinkedBlockingQueue(),
            ) {
                override fun afterExecute(runnable: Runnable?, throwable: Throwable?) {
                    if (Thread.currentThread() === queryThread.get()) {
                        oldQueryTaskFinished.countDown()
                    }
                    super.afterExecute(runnable, throwable)
                }
            }
            val ioDispatcher = executor.asCoroutineDispatcher()
            try {
                val engine = NativeTrieSuggestionEngine(
                    dataStore,
                    scope,
                    opener,
                    ioDispatcher,
                ).also(engines::add)
                runCurrent()
                while (engine.activation.value == null) Thread.yield()

                engine.requestSuggestions("an")
                assertTrue(oldQueryEntered.await(5, TimeUnit.SECONDS))
                dataStore.edit { it[PreferenceKeys.KEYBOARD_LANGUAGE] = "en" }
                runCurrent()
                while (engine.activation.value?.language != SupportedLanguage.ENGLISH) Thread.yield()

                releaseOldQuery.countDown()
                assertTrue(oldQueryTaskFinished.await(5, TimeUnit.SECONDS))
                assertEquals("", engine.suggestionResults.value.input)
                assertTrue(engine.suggestionResults.value.suggestions.isEmpty())
            } finally {
                releaseOldQuery.countDown()
                ioDispatcher.close()
                executor.shutdownNow()
            }
        }

    @Test
    fun `close and replacement close every owned handle exactly once`() = runTest(dispatcher) {
        val french = FakeHandle()
        val english = FakeHandle()
        val engine = createEngine(
            FakeOpener(mutableListOf(Result.success(french), Result.success(english))),
        )
        advanceUntilIdle()
        dataStore.edit { it[PreferenceKeys.KEYBOARD_LANGUAGE] = "en" }
        advanceUntilIdle()
        assertEquals(1, french.closeCount)

        engine.close()
        engine.close()
        assertEquals(1, english.closeCount)
        assertTrue(engine.getSuggestions("he").isEmpty())
    }

    @Test
    fun `replacement retires handle while context scoring is in flight`() = runTest(dispatcher) {
        val scoreEntered = CountDownLatch(1)
        val releaseScore = CountDownLatch(1)
        val old = object : NativeTrieHandle {
            override val hasNgram = true
            var closeCount = 0

            override fun complete(prefix: String, maxResults: Int) = listOf("first", "second")

            override fun correctionCandidates(
                word: String,
                maxEditDistance: Float,
                maxResults: Int,
            ) = emptyList<TrieCorrection>()

            override fun bigramScore(previousWord: String, word: String): Int {
                scoreEntered.countDown()
                check(releaseScore.await(5, TimeUnit.SECONDS))
                return 1
            }

            override fun close() {
                closeCount++
            }
        }
        val replacement = FakeHandle()
        val calls = AtomicInteger()
        val executor = Executors.newFixedThreadPool(2)
        val ioDispatcher = executor.asCoroutineDispatcher()
        try {
            val engine = NativeTrieSuggestionEngine(
                dataStore,
                scope,
                NativeTrieOpener { _, _ -> if (calls.incrementAndGet() == 1) old else replacement },
                ioDispatcher,
            ).also(engines::add)
            runCurrent()
            while (engine.activation.value == null) Thread.yield()
            engine.requestSuggestions("frst", context = correctionContext("salut frst", "frst"))
            assertTrue(scoreEntered.await(5, TimeUnit.SECONDS))

            dataStore.edit { it[PreferenceKeys.KEYBOARD_LANGUAGE] = "en" }
            runCurrent()
            while (engine.activation.value?.language != SupportedLanguage.ENGLISH) Thread.yield()
            assertEquals(0, old.closeCount)

            releaseScore.countDown()
            while (old.closeCount == 0) Thread.yield()
            assertEquals(1, old.closeCount)
            assertEquals(0L, engine.suggestionResults.value.requestId)
        } finally {
            releaseScore.countDown()
            ioDispatcher.close()
            executor.shutdownNow()
        }
    }

    @Test
    fun `close returns promptly but defers handle destruction until in flight query ends`() = runTest(dispatcher) {
        val queryEntered = CountDownLatch(1)
        val releaseQuery = CountDownLatch(1)
        val queryReturned = CountDownLatch(1)
        val closeReturned = CountDownLatch(1)
        val handle = object : NativeTrieHandle {
            var closeCount = 0

            override fun complete(prefix: String, maxResults: Int): List<String> {
                queryEntered.countDown()
                check(releaseQuery.await(5, TimeUnit.SECONDS))
                return listOf("hello")
            }

            override fun correctionCandidates(
                word: String,
                maxEditDistance: Float,
                maxResults: Int,
            ) = emptyList<TrieCorrection>()

            override fun close() {
                closeCount++
            }
        }
        val engine = createEngine(NativeTrieOpener { _, _ -> handle })
        advanceUntilIdle()
        val executor = Executors.newFixedThreadPool(2)
        try {
            executor.execute {
                engine.getSuggestions("he")
                queryReturned.countDown()
            }
            assertTrue(queryEntered.await(5, TimeUnit.SECONDS))
            executor.execute {
                engine.close()
                closeReturned.countDown()
            }
            assertTrue(closeReturned.await(5, TimeUnit.SECONDS))
            assertEquals(0, handle.closeCount)

            releaseQuery.countDown()
            assertTrue(queryReturned.await(5, TimeUnit.SECONDS))
            assertEquals(1, handle.closeCount)
        } finally {
            releaseQuery.countDown()
            executor.shutdownNow()
        }
    }

    @Test
    fun `conflated worker drops stale queued JNI calls and blank publication is generation safe`() =
        runTest(dispatcher) {
            val staleEntered = CountDownLatch(1)
            val releaseStale = CountDownLatch(1)
            val newestReturned = CountDownLatch(1)
            val completedPrefixes = Collections.synchronizedList(mutableListOf<String>())
            val handle = object : NativeTrieHandle {
                @Synchronized
                override fun complete(prefix: String, maxResults: Int): List<String> {
                    completedPrefixes += prefix
                    return when (prefix) {
                        "old" -> {
                        staleEntered.countDown()
                        check(releaseStale.await(5, TimeUnit.SECONDS))
                        listOf("older")
                    }
                        "new" -> listOf("newest").also { newestReturned.countDown() }
                        else -> error("stale queued JNI call executed: $prefix")
                    }
                }

                @Synchronized
                override fun correctionCandidates(
                    word: String,
                    maxEditDistance: Float,
                    maxResults: Int,
                ) = emptyList<TrieCorrection>()

                override fun close() = Unit
            }
            val executor = Executors.newFixedThreadPool(2)
            val queryDispatcher = executor.asCoroutineDispatcher()
            try {
                val engine = NativeTrieSuggestionEngine(
                    dataStore,
                    scope,
                    NativeTrieOpener { _, _ -> handle },
                    queryDispatcher,
                ).also(engines::add)
                runCurrent()
                while (engine.activation.value == null) Thread.yield()

                engine.requestSuggestions("old")
                assertTrue(staleEntered.await(5, TimeUnit.SECONDS))
                engine.requestSuggestions("queued-1")
                engine.requestSuggestions("queued-2")
                engine.requestSuggestions("")
                engine.requestSuggestions("new")
                // One worker means the latest request cannot queue behind multiple native calls.
                assertEquals(listOf("old"), completedPrefixes.toList())
                releaseStale.countDown()
                assertTrue(newestReturned.await(5, TimeUnit.SECONDS))
                while (engine.suggestionResults.value.input != "new") Thread.yield()
                assertEquals(listOf("newest"), engine.suggestionResults.value.suggestions)
                assertEquals(listOf("old", "new"), completedPrefixes.toList())

                engine.requestSuggestions("   ")
                while (engine.suggestionResults.value.input != "   ") Thread.yield()
                assertTrue(engine.suggestionResults.value.suggestions.isEmpty())
                assertEquals(listOf("old", "new"), completedPrefixes.toList())
            } finally {
                releaseStale.countDown()
                queryDispatcher.close()
                executor.shutdownNow()
            }
        }

    // #388 (iOS #997): the trie's corrections are ranked, and a typo with no sure reading is kept.

    private fun correction(word: String, cost: Double, frequency: Int) =
        TrieCorrection(word, cost.toFloat(), frequency)

    @Test
    fun `two close readings go to the more frequent whatever the trie order`() = runTest(dispatcher) {
        // `les sats`: the trie lists `sans` first; `sais` is as close and more frequent.
        val handle = FakeHandle(
            corrections = listOf(
                correction("sans", 1.00, 52_050), correction("sais", 1.00, 53_558),
                correction("rats", 0.8062, 33_454), correction("date", 0.90, 35_206),
            ),
        )
        val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
        advanceUntilIdle()

        engine.requestSuggestions("sats")
        advanceUntilIdle()

        assertEquals("sais", engine.suggestionResults.value.primaryCorrection)
        assertEquals(false, engine.suggestionResults.value.keepsTypedWord)
    }

    @Test
    fun `a typo with three close readings is kept and its readings offered`() = runTest(dispatcher) {
        // `irning`: `irving`, `inning` or `ironing`. Space writes nothing; the bar offers two.
        val handle = FakeHandle(
            corrections = listOf(
                correction("irving", 0.80, 41_799), correction("inning", 1.00, 40_002),
                correction("ironing", 1.00, 39_855), correction("morning", 1.40, 48_864),
            ),
        )
        val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
        advanceUntilIdle()

        listOf("irning" to listOf("irving", "inning"), "Irning" to listOf("Irving", "Inning"))
            .forEach { (typed, offered) ->
                engine.requestSuggestions(typed)
                advanceUntilIdle()
                val result = engine.suggestionResults.value
                assertEquals(typed, null, result.primaryCorrection)
                assertEquals(typed, offered, result.suggestions)
                assertTrue(typed, result.keepsTypedWord)
            }
    }

    // #435 (iOS #1078): everyday French words, always on for a French keyboard.

    /** `kiffe` as the trie reads it on develop: `livre`, three keys away, at 1.26. */
    private fun kiffeHandle() = FakeHandle(
        corrections = listOf(correction("livre", 1.26, 50_000), correction("kif", 1.60, 20_000)),
    )

    @Test
    fun `slang is kept as typed on a French keyboard`() = runTest(dispatcher) {
        val engine = createEngine(FakeOpener(mutableListOf(Result.success(kiffeHandle()))))
        advanceUntilIdle()

        listOf("kiffe", "Kiffe", "j'kiffe", "chelou").forEach { typed ->
            engine.requestSuggestions(typed)
            advanceUntilIdle()
            val result = engine.suggestionResults.value
            assertEquals(typed, null, result.primaryCorrection)
            // A rule's answer: the spatial decoder leaves it alone, as an app name.
            assertTrue(typed, result.ruleCorrection)
        }
    }

    @Test
    fun `a dear correction of a long unknown word is only offered`() = runTest(dispatcher) {
        val engine = createEngine(FakeOpener(mutableListOf(Result.success(kiffeHandle()))))
        advanceUntilIdle()

        // `kiffw` is no slang word: the trie still reads `livre`, offered and not written.
        engine.requestSuggestions("kiffw")
        advanceUntilIdle()

        val result = engine.suggestionResults.value
        assertEquals(null, result.primaryCorrection)
        assertEquals(listOf("livre", "kif"), result.suggestions)
        assertTrue(result.keepsTypedWord)
    }

    @Test
    fun `cheap corrections and short words are corrected as before`() = runTest(dispatcher) {
        val handle = FakeHandle(
            corrections = listOf(correction("table", 0.40, 50_000)),
        )
        val short = FakeHandle(
            corrections = listOf(correction("truc", 1.50, 50_000)),
        )
        val cheap = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
        val dear = createEngine(FakeOpener(mutableListOf(Result.success(short))))
        advanceUntilIdle()

        cheap.requestSuggestions("tzble")
        dear.requestSuggestions("teuh")
        advanceUntilIdle()

        assertEquals("table", cheap.suggestionResults.value.primaryCorrection)
        assertEquals("truc", dear.suggestionResults.value.primaryCorrection)
    }

    @Test
    fun `everyday French words change nothing on an English keyboard`() = runTest(dispatcher) {
        dataStore.edit { it[PreferenceKeys.KEYBOARD_LANGUAGE] = "en" }
        val engine = createEngine(FakeOpener(mutableListOf(Result.success(kiffeHandle()))))
        advanceUntilIdle()
        assertEquals(SupportedLanguage.ENGLISH, engine.activation.value?.language)

        listOf("kiffe", "kiffw").forEach { typed ->
            engine.requestSuggestions(typed)
            advanceUntilIdle()
            assertEquals(typed, "livre", engine.suggestionResults.value.primaryCorrection)
        }
    }

    @Test
    fun `an implausible pick is kept as typed`() = runTest(dispatcher) {
        // `la reùion`: `réunion` would be picked at 0.10, against `région`.
        val handle = FakeHandle(
            prefix = listOf("reùionx"),
            corrections = listOf(
                correction("région", 1.15, 35_201), correction("réunion", 1.30, 36_517),
                correction("recoin", 1.70, 23_593),
            ),
        )
        val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
        advanceUntilIdle()

        engine.requestSuggestions("reùion")
        advanceUntilIdle()

        assertEquals(null, engine.suggestionResults.value.primaryCorrection)
        assertEquals(listOf("région", "réunion"), engine.suggestionResults.value.suggestions)
        assertTrue(engine.suggestionResults.value.keepsTypedWord)
    }

    @Test
    fun `two equally likely accent spellings keep the typed word`() = runTest(dispatcher) {
        // `nous avons reserve`: `réserve` or `réservé`, the accent pass writes neither.
        val frequencies = mapOf("réserve" to 33_835, "réservé" to 31_794)
        val handle = FakeHandle(
            knownWords = frequencies.keys,
            frequencies = frequencies,
            corrections = listOf(
                correction("réserve", 0.15, 33_835), correction("réservé", 0.30, 31_794),
                correction("réserves", 1.15, 29_642),
            ),
        )
        val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
        advanceUntilIdle()

        engine.requestSuggestions("reserve")
        advanceUntilIdle()

        assertEquals(null, engine.suggestionResults.value.primaryCorrection)
        assertEquals(listOf("réserve", "réservé"), engine.suggestionResults.value.suggestions)
        assertTrue(engine.suggestionResults.value.keepsTypedWord)
    }

    @Test
    fun `the previous word lifts a near reading`() = runTest(dispatcher) {
        // `we meef`: `meet` is closer, `need` is what follows `we`.
        val handle = FakeHandle(
            hasNgram = true,
            scores = mapOf("we" to mapOf("need" to 50_486)),
            corrections = listOf(
                correction("meet", 0.50, 50_394), correction("need", 0.80, 53_774),
                correction("meer", 0.41, 38_760), correction("beef", 0.80, 44_631),
            ),
        )
        val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
        advanceUntilIdle()

        engine.requestSuggestions("meef", context = correctionContext("we meef", "meef"))
        advanceUntilIdle()
        assertEquals("need", engine.suggestionResults.value.primaryCorrection)

        engine.requestSuggestions("meef")
        advanceUntilIdle()
        assertEquals("meet", engine.suggestionResults.value.primaryCorrection)
    }

    @Test
    fun `a learned typo keeps its completions and offers nothing to replace it`() = runTest(dispatcher) {
        val handle = FakeHandle(
            corrections = listOf(correction("irving", 0.80, 41_799), correction("inning", 1.00, 40_002),
                correction("ironing", 1.00, 39_855)),
        )
        val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
        advanceUntilIdle()
        engine.personalDictionary.learnWord("irning")
        advanceUntilIdle()

        engine.requestSuggestions("irning")
        advanceUntilIdle()

        assertEquals(false, engine.suggestionResults.value.keepsTypedWord)
    }

    // dictus-ios #1005: app and brand names are never corrected, and take their casing.

    @Test
    fun `Dictus at a sentence start is kept, not corrected to Rictus`() = runTest(dispatcher) {
        val handle = FakeHandle(corrections = listOf(correction("rictus", 0.4, 23_489)))
        val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
        advanceUntilIdle()

        engine.requestSuggestions("Dictus")
        advanceUntilIdle()

        val result = engine.suggestionResults.value
        assertEquals(null, result.primaryCorrection)
        assertTrue(result.suggestions.none { it.equals("rictus", ignoreCase = true) })
    }

    @Test
    fun `a lowercase or autocapitalized brand takes its casing on Space and in the bold slot`() =
        runTest(dispatcher) {
            val handle = FakeHandle(corrections = listOf(correction("phone", 1.0, 40_000)))
            val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
            advanceUntilIdle()

            listOf("iphone", "Iphone").forEach { typed ->
                engine.requestSuggestions(typed)
                advanceUntilIdle()

                val result = engine.suggestionResults.value
                assertEquals(typed, "iPhone", result.primaryCorrection)
                assertEquals(typed, "iPhone", result.suggestions.firstOrNull())
                assertEquals(typed, false, result.keepsTypedWord)
            }
        }

    @Test
    fun `a brand the dictionary knows still takes its casing`() = runTest(dispatcher) {
        // The French list has `whatsapp`: the known-word guard must not keep it lowercase.
        val handle = FakeHandle(knownWords = setOf("whatsapp"), frequencies = mapOf("whatsapp" to 17_303))
        val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
        advanceUntilIdle()

        engine.requestSuggestions("whatsapp")
        advanceUntilIdle()

        val result = engine.suggestionResults.value
        assertEquals("WhatsApp", result.primaryCorrection)
        assertTrue(result.knownInputDominance)
    }

    @Test
    fun `names that are also words, and a brand in capitals, are kept as typed`() = runTest(dispatcher) {
        val handle = FakeHandle(
            corrections = listOf(correction("discard", 0.5, 39_806), correction("iphones", 1.0, 30_000)),
        )
        val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
        advanceUntilIdle()

        listOf("discord", "Discord", "telegram", "IPHONE", "iPhone").forEach { typed ->
            engine.requestSuggestions(typed)
            advanceUntilIdle()

            val result = engine.suggestionResults.value
            assertEquals(typed, null, result.primaryCorrection)
            assertEquals(typed, false, result.keepsTypedWord)
        }
    }

    // #404: a mistyped brand is corrected to the brand, in its casing, not in the typed case.

    @Test
    fun `a mistyped brand is corrected to its casing on Space and in the bar`() = runTest(dispatcher) {
        val readings = mapOf(
            "whatsap" to "whatsapp", "Whatsap" to "whatsapp", "iphon" to "iphone", "youtub" to "youtube",
        )
        val casings = mapOf(
            "whatsap" to "WhatsApp", "Whatsap" to "WhatsApp", "iphon" to "iPhone", "youtub" to "YouTube",
        )
        readings.forEach { (typed, reading) ->
            val handle = FakeHandle(corrections = listOf(correction(reading, 1.0, 40_000)))
            val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
            advanceUntilIdle()

            engine.requestSuggestions(typed)
            advanceUntilIdle()

            val result = engine.suggestionResults.value
            assertEquals(typed, casings.getValue(typed), result.primaryCorrection)
            assertEquals(typed, casings.getValue(typed), result.suggestions.firstOrNull())
        }
    }

    @Test
    fun `a brand among offered readings takes its casing`() = runTest(dispatcher) {
        // Two close readings, neither written on Space: the bar still shows the brand's casing.
        val handle = FakeHandle(
            corrections = listOf(correction("iphone", 1.0, 40_000), correction("phone", 1.0, 40_000),
                correction("iphones", 1.0, 40_000)),
        )
        val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
        advanceUntilIdle()

        engine.requestSuggestions("Iphonr")
        advanceUntilIdle()

        val result = engine.suggestionResults.value
        assertTrue(result.keepsTypedWord)
        assertTrue(result.suggestions.toString(), "iPhone" in result.suggestions)
    }

    @Test
    fun `an ordinary correction, a name that is also a word, and capitals keep the typed case`() =
        runTest(dispatcher) {
            listOf(
                Triple("tble", "table", "table"),
                Triple("Tble", "table", "Table"),
                Triple("Discorf", "discord", "Discord"),
                Triple("WHATSAP", "whatsapp", "WHATSAPP"),
            ).forEach { (typed, reading, written) ->
                val handle = FakeHandle(corrections = listOf(correction(reading, 1.0, 40_000)))
                val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
                advanceUntilIdle()

                engine.requestSuggestions(typed)
                advanceUntilIdle()

                assertEquals(typed, written, engine.suggestionResults.value.primaryCorrection)
            }
        }

    /**
     * #406: no native dictionary holds œ or æ (fr has `coeur`, `soeur`, `oeil`), so a word typed
     * with one from the long-press popup used to count as unknown, and Space wrote its nearest
     * neighbour: `cœur` became `cour`, as on iOS before dictus-ios#1046.
     */
    @Test
    fun `a word typed with a ligature is kept on Space`() = runTest(dispatcher) {
        val handle = FakeHandle(
            knownWords = setOf("coeur", "soeur", "oeil", "oeuvre", "cour", "sur"),
            fuzzyByWord = mapOf(
                "cœur" to listOf("cour"),
                "sœur" to listOf("sur"),
                "œuvre" to listOf("ouvre"),
                "l'œil" to listOf("l'il"),
                "cœurr" to listOf("cour"),
            ),
        )
        val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
        advanceUntilIdle()

        listOf("cœur", "sœur", "œuvre", "l'œil", "coeur").forEach { typed ->
            assertEquals(typed, null, engine.correctionOnSpace(typed))
        }
        // Only the spelling is recognised: a misspelled word with a ligature is still corrected.
        assertEquals("cour", engine.correctionOnSpace("cœurr"))
    }

    // #386: every rule that has the last word answers before the spatial decoder, as iOS
    // `correctionProposal` (#1011); the decoder is then weighed against the trie alone.

    private fun NativeTrieSuggestionEngine.result(input: String, textBeforeCursor: String? = null):
        NativeTrieSuggestionEngine.SuggestionResult {
        requireNotNull(requestSuggestions(input, textBeforeCursor = textBeforeCursor))
        dispatcher.scheduler.advanceUntilIdle()
        return suggestionResults.value
    }

    @Test
    fun `the words before choosing a spelling are a rule the decoder never reads`() = runTest(dispatcher) {
        val handle = FakeHandle(knownWords = setOf("a", "à", "ma", "m'a"))
        val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
        advanceUntilIdle()

        val elided = engine.result("ma", "il ma")
        assertEquals("m'a", elided.primaryCorrection)
        assertTrue(elided.ruleCorrection)
        val accented = engine.result("a", "je vais a")
        assertEquals("à", accented.primaryCorrection)
        assertTrue(accented.ruleCorrection)
    }

    @Test
    fun `Discord kept as typed is a rule the decoder never reads`() = runTest(dispatcher) {
        val handle = FakeHandle(corrections = listOf(correction("discard", 0.5, 39_806)))
        val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
        advanceUntilIdle()

        listOf("discord", "Discord").forEach { typed ->
            val result = engine.result(typed)
            assertEquals(typed, null, result.primaryCorrection)
            assertTrue(typed, result.ruleCorrection)
        }
    }

    @Test
    fun `Dictus kept or recased is a rule the decoder never reads`() = runTest(dispatcher) {
        val handle = FakeHandle(corrections = listOf(correction("rictus", 0.4, 23_489)))
        val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
        advanceUntilIdle()

        val kept = engine.result("Dictus")
        assertEquals(null, kept.primaryCorrection)
        assertTrue(kept.ruleCorrection)
        val recased = engine.result("dictus")
        assertEquals("Dictus", recased.primaryCorrection)
        assertTrue(recased.ruleCorrection)
    }

    @Test
    fun `an accent rule is a rule the decoder never reads, also when it keeps the word`() =
        runTest(dispatcher) {
            val handle = FakeHandle(
                knownWords = setOf("très", "réserve", "réservé"),
                frequencies = mapOf("très" to 40_000, "réserve" to 33_835, "réservé" to 31_794),
                corrections = listOf(correction("réserve", 0.15, 33_835), correction("réservé", 0.30, 31_794)),
            )
            val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
            advanceUntilIdle()

            val corrected = engine.result("tres")
            assertEquals("très", corrected.primaryCorrection)
            assertTrue(corrected.ruleCorrection)
            val kept = engine.result("reserve")
            assertTrue(kept.keepsTypedWord)
            assertTrue(kept.ruleCorrection)
        }

    @Test
    fun `a contraction is a rule the decoder never reads`() = runTest(dispatcher) {
        val handle = FakeHandle(knownWords = setOf("est", "c'est"), fuzzy = listOf("cent"))
        val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
        advanceUntilIdle()

        val result = engine.result("cest")
        assertEquals("c'est", result.primaryCorrection)
        assertTrue(result.ruleCorrection)
    }

    @Test
    fun `the trie's own reading is weighed against the decoder`() = runTest(dispatcher) {
        val handle = FakeHandle(corrections = listOf(correction("table", 1.0, 40_000)))
        val engine = createEngine(FakeOpener(mutableListOf(Result.success(handle))))
        advanceUntilIdle()

        val result = engine.result("tble")
        assertEquals("table", result.primaryCorrection)
        assertTrue(!result.ruleCorrection)
    }

    private fun createEngine(opener: NativeTrieOpener) = NativeTrieSuggestionEngine(
        dataStore = dataStore,
        coroutineScope = scope,
        opener = opener,
        ioDispatcher = dispatcher,
    ).also(engines::add)

    private fun correctionContext(
        text: String,
        currentWord: String,
        language: CorrectionLanguageIdentity = CorrectionLanguageIdentity(
            SupportedLanguage.FRENCH,
            KeyboardLayout.AZERTY,
        ),
    ): CorrectionContext = requireNotNull(
        CorrectionContextExtractor.extract(
            AutocorrectEditorSnapshot(
                text = text,
                startOffset = 0,
                selectionStart = text.length,
                selectionEnd = text.length,
                textStartsAtDocumentStart = true,
                textEndsAtDocumentEnd = true,
            ),
            currentWord,
            sessionId = 1L,
            language = language,
        ),
    )

    private data class OpenRequest(val assetName: String, val layout: TrieKeyboardLayout)

    private class FakeOpener(
        private val results: MutableList<Result<FakeHandle>> = mutableListOf(Result.success(FakeHandle())),
    ) : NativeTrieOpener {
        val requests = mutableListOf<OpenRequest>()

        override fun open(assetName: String, layout: TrieKeyboardLayout): NativeTrieHandle {
            requests += OpenRequest(assetName, layout)
            return results.removeAt(0).getOrThrow()
        }
    }


    private class FakeHandle(
        private val knownWords: Set<String> = emptySet(),
        private val frequencies: Map<String, Int> = emptyMap(),
        private val rawMaxFrequency: Long = 1_000_000L,
        private val prefix: List<String> = emptyList(),
        private val fuzzy: List<String> = emptyList(),
        override val hasNgram: Boolean = false,
        private val bigram: List<String> = emptyList(),
        private val trigram: List<String> = emptyList(),
        private val scores: Map<String, Map<String, Int>> = emptyMap(),
        private val fuzzyByWord: Map<String, List<String>> = emptyMap(),
        private val corrections: List<TrieCorrection>? = null,
    ) : NativeTrieHandle {
        var closeCount = 0
        val requestedLimits = mutableListOf<Int>()
        var fuzzyOverride: List<String>? = null
        val bigramRequests = mutableListOf<String>()
        val trigramRequests = mutableListOf<List<String>>()
        val scoreRequests = mutableListOf<Pair<String, String>>()

        override fun wordExists(word: String): Boolean = word in knownWords

        override fun frequency(word: String): Int = frequencies[word] ?: 0

        override fun maxFrequency(): Long = rawMaxFrequency

        override fun complete(prefix: String, maxResults: Int): List<String> {
            requestedLimits += maxResults
            return this.prefix.take(maxResults)
        }

        override fun correctionCandidates(
            word: String,
            maxEditDistance: Float,
            maxResults: Int,
        ): List<TrieCorrection> {
            requestedLimits += maxResults
            // A plain word list stands for the trie's order: each a whole edit dearer than the
            // one before, so the ranking keeps that order unless frequencies say otherwise.
            return (corrections ?: (fuzzyOverride ?: fuzzyByWord[word] ?: fuzzy).mapIndexed { index, candidate ->
                TrieCorrection(candidate, 0.4f + index, frequencies[candidate] ?: 0)
            }).take(maxResults)
        }

        override fun predictAfterWord(word: String, maxResults: Int): List<String> {
            bigramRequests += word
            return bigram.take(maxResults)
        }

        override fun predictAfterWords(
            firstWord: String,
            secondWord: String,
            maxResults: Int,
        ): List<String> {
            trigramRequests += listOf(firstWord, secondWord)
            return trigram.take(maxResults)
        }

        override fun bigramScore(previousWord: String, word: String): Int {
            scoreRequests += previousWord to word
            return scores[previousWord]?.get(word) ?: 0
        }

        override fun close() {
            closeCount++
        }
    }
}
