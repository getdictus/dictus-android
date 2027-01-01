package dev.pivisolutions.dictus.service

import dev.pivisolutions.dictus.core.preferences.TranscriptionLanguage
import dev.pivisolutions.dictus.core.service.DictationSource
import dev.pivisolutions.dictus.core.service.TranscriptionOutcome
import dev.pivisolutions.dictus.core.stats.DictationTally
import dev.pivisolutions.dictus.core.stt.SttProvider
import dev.pivisolutions.dictus.core.stt.SttTranscript
import dev.pivisolutions.dictus.core.vocabulary.VocabularyEntry
import dev.pivisolutions.dictus.core.vocabulary.VocabularyReplacer
import dev.pivisolutions.dictus.debug.LanguageResolution
import dev.pivisolutions.dictus.debug.TranscriptionDebugEntry
import dev.pivisolutions.dictus.recording.LastTranscriptionStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** A take in a fixed language, started from the app, with the keyboard in French. */
internal fun fixed(language: String) = DictationContext(
    sttLanguage = language,
    transcriptionMode = language,
    keyboardLanguage = "fr",
    source = DictationSource.APP,
)

/** How DictationService maps a take to "no words", "failed", partial or whole text (#153, #179). */
class DictationTranscriberTest {

    private val halfSecond = FloatArray(RecordingDurationPolicy.MINIMUM_SAMPLE_COUNT)
    private val wakeLock = FakeWakeLock()
    private val lastTranscription = LastTranscriptionStore()
    // What reached the tally, as (text, audio seconds).
    private val tallied = mutableListOf<Pair<String, Int>>()
    private var tallyFails = false
    private val debugEntries = mutableListOf<TranscriptionDebugEntry>()
    private var debugLogFails = false

    private fun transcriber(
        engine: suspend (FloatArray, String) -> String = { _, _ -> "Bonjour" },
        modelPath: String? = "/models/tiny.bin",
        providerStarts: Boolean = true,
        // What a segmented engine (Whisper) has decoded when the timeout fires; null: plain engine.
        atTimeout: SttTranscript? = null,
        providerId: String = "fake",
        correctVocabulary: suspend (String) -> VocabularyReplacer.Outcome = { VocabularyReplacer.Outcome(it) },
    ) = DictationTranscriber(
        ensureModel = { modelPath },
        withProvider = { _, _, use ->
            if (providerStarts) use(FakeProvider(engine, atTimeout, providerId = providerId)) else null
        },
        wakeLock = wakeLock,
        lastTranscription = lastTranscription,
        recordTally = { text, audioSeconds ->
            if (tallyFails) throw IOException("disk full")
            tallied += text to audioSeconds
            DictationTally.Totals(words = 1, audioSeconds = audioSeconds)
        },
        recordDebugEntry = { entry ->
            if (debugLogFails) throw IOException("disk full")
            debugEntries += entry
        },
        correctVocabulary = correctVocabulary,
        now = { NOW_MS },
    )

    // --- Home's last transcription card (#245) ---

    @Test
    fun `a take with words fills Home's card with the text the keyboard inserts`() = runTest {
        // The service runs every dictation, keyboard ones included, through this transcriber.
        val outcome = transcriber(engine = { _, _ -> " Bonjour à tous" }).transcribe(halfSecond, "tiny", fixed("fr"))

        assertEquals(TranscriptionOutcome.Text("Bonjour à tous. "), outcome)
        assertEquals("Bonjour à tous. ", lastTranscription.text.value)
    }

    @Test
    fun `a partial take fills the card with its segments`() = runTest {
        val partial = SttTranscript(" Bonjour à tous", segmentCount = 1, complete = false)
        transcriber(engine = { _, _ -> awaitCancellation() }, atTimeout = partial).transcribe(halfSecond, "small", fixed("fr"))

        assertEquals("Bonjour à tous. ", lastTranscription.text.value)
    }

    @Test
    fun `no words or a failure leave the card as the start left it`() = runTest {
        transcriber(engine = { _, _ -> " ..." }).transcribe(halfSecond, "tiny", fixed("fr"))
        transcriber(modelPath = null).transcribe(halfSecond, "tiny", fixed("fr"))

        assertNull(lastTranscription.text.value)
    }

    // --- Custom vocabulary (#203) ---

    @Test
    fun `the vocabulary rewrites the spoken text before the punctuation pass, and the debug log keeps the engine's`() = runTest {
        var seen: String? = null
        val outcome = transcriber(
            engine = { _, _ -> " on passe sur cubernetes [Musique]" },
            correctVocabulary = { text ->
                seen = text
                VocabularyReplacer.Outcome(text.replace("cubernetes", "Kubernetes"))
            },
        ).transcribe(halfSecond, "tiny", fixed("fr"))

        // Non-speech tags are gone before the vocabulary sees the text; the full stop comes after.
        assertEquals("on passe sur cubernetes", seen?.trim())
        assertEquals(TranscriptionOutcome.Text("on passe sur Kubernetes. "), outcome)
        assertEquals("on passe sur Kubernetes. ", lastTranscription.text.value)
        assertEquals(" on passe sur cubernetes [Musique]", debugEntries.single().raw)
    }

    // --- Spoken punctuation & French spacing (#569) ---

    @Test
    fun `pipeline runs NonSpeechMarkers, vocabulary, spoken punctuation, then post-processor`() = runTest {
        var seenByVocab: String? = null
        val outcome = transcriber(
            engine = { _, _ -> " on passe sur cubernetes virgule [Musique] est-ce que ça marche?" },
            correctVocabulary = { text ->
                seenByVocab = text
                VocabularyReplacer.Outcome(text.replace("cubernetes", "Kubernetes"))
            },
        ).transcribe(halfSecond, "tiny", fixed("fr"))

        assertEquals("on passe sur cubernetes virgule est-ce que ça marche?", seenByVocab)
        assertEquals(
            TranscriptionOutcome.Text("on passe sur Kubernetes, est-ce que ça marche ? "),
            outcome,
        )
        assertEquals(" on passe sur cubernetes virgule [Musique] est-ce que ça marche?", debugEntries.single().raw)
    }

    @Test
    fun `Parakeet in French gets French spacing and spoken punctuation conversion`() = runTest {
        val spacing = transcriber(
            engine = { _, _ -> "Bonjour! Ça marche? Oui; rendez-vous à 14:30: https://dictus.app" },
            providerId = "parakeet",
        ).transcribe(
            halfSecond,
            "parakeet-tdt-0.6b-v3",
            DictationContext("fr", TranscriptionLanguage.FOLLOW, "fr", DictationSource.KEYBOARD),
        )
        assertEquals(
            TranscriptionOutcome.Text("Bonjour ! Ça marche ? Oui ; rendez-vous à 14:30 : https://dictus.app. "),
            spacing,
        )

        val cues = transcriber(
            engine = { _, _ -> "Bonjour virgule retour à la ligne c'est un point de vue intéressant" },
            providerId = "parakeet",
        ).transcribe(
            halfSecond,
            "parakeet-tdt-0.6b-v3",
            DictationContext("fr", TranscriptionLanguage.FOLLOW, "fr", DictationSource.KEYBOARD),
        )
        assertEquals(
            TranscriptionOutcome.Text("Bonjour,\nC'est un point de vue intéressant. "),
            cues,
        )
    }

    @Test
    fun `auto language applies French spacing when French is detected and leaves English untouched`() = runTest {
        val french = transcriber(
            engine = { _, _ -> "Est-ce que ça marche?" },
            providerId = "parakeet",
        ).transcribe(
            halfSecond,
            "parakeet-tdt-0.6b-v3",
            DictationContext("auto", TranscriptionLanguage.AUTO, "fr", DictationSource.KEYBOARD),
        )
        assertEquals(TranscriptionOutcome.Text("Est-ce que ça marche ? "), french)

        val english = transcriber(
            engine = { _, _ -> "How are you? This is great!" },
            providerId = "parakeet",
        ).transcribe(
            halfSecond,
            "parakeet-tdt-0.6b-v3",
            DictationContext("auto", TranscriptionLanguage.AUTO, "fr", DictationSource.KEYBOARD),
        )
        assertEquals(TranscriptionOutcome.Text("How are you? This is great! "), english)
    }

    @Test
    fun `trailing spoken line break is preserved and cue-only line break is no words`() = runTest {
        val withWords = transcriber(
            engine = { _, _ -> "Bonjour point à la ligne" },
        ).transcribe(halfSecond, "tiny", fixed("fr"))
        assertEquals(TranscriptionOutcome.Text("Bonjour.\n"), withWords)

        val cueOnly = transcriber(
            engine = { _, _ -> "à la ligne" },
        ).transcribe(halfSecond, "tiny", fixed("fr"))
        assertEquals(TranscriptionOutcome.NoWordsDetected, cueOnly)
    }

    // --- Hesitation sounds (#582) ---

    /** iOS `testTheTranscriptKeepsTheEngineText`. */
    @Test
    fun `hesitation sounds go everywhere but in the debug log`() = runTest {
        val outcome = transcriber(engine = { _, _ -> " Euh, vingt-trois euros, euh, chez moi." })
            .transcribe(halfSecond, "tiny", fixed("fr"))

        assertEquals(TranscriptionOutcome.Text("23 euros, chez moi. "), outcome)
        assertEquals("23 euros, chez moi. ", lastTranscription.text.value)
        assertEquals(" Euh, vingt-trois euros, euh, chez moi.", debugEntries.single().raw)
    }

    /** iOS `testTheCoordinatorRunsItOnceBetweenTheNumbersAndTheSplit`, by what the order changes. */
    @Test
    fun `hesitation sounds go after the vocabulary and before spoken punctuation`() = runTest {
        val hum = requireNotNull(VocabularyEntry.create("Hum", listOf("home app")))
        val outcome = transcriber(
            engine = { _, _ -> " [Musique] Euh, le home app, hum, marche euh virgule tu viens euh ?" },
            correctVocabulary = { text -> VocabularyReplacer.outcome(text, listOf(hum)) },
        ).transcribe(halfSecond, "tiny", fixed("fr"))

        assertEquals(TranscriptionOutcome.Text("Le Hum, marche, tu viens ? "), outcome)
    }

    @Test
    fun `only hesitation sounds is no words and leaves nothing behind`() = runTest {
        for (text in listOf(" Euh.", "euh", " Euh, hum...", " [Musique] Euh.")) {
            val outcome = transcriber(engine = { _, _ -> text }).transcribe(halfSecond, "tiny", fixed("fr"))
            assertEquals(text, TranscriptionOutcome.NoWordsDetected, outcome)
        }

        assertNull(lastTranscription.text.value)
        assertTrue(tallied.isEmpty())
        assertEquals(4, debugEntries.size)
    }

    @Test
    fun `a partial take loses its hesitation sounds too`() = runTest {
        suspend fun partial(text: String) = transcriber(
            engine = { _, _ -> awaitCancellation() },
            atTimeout = SttTranscript(text, segmentCount = 1, complete = false),
        ).transcribe(halfSecond, "small", fixed("fr"))

        assertEquals(TranscriptionOutcome.Partial("Bonjour, à tous. "), partial(" Euh, bonjour, euh, à tous"))
        // Like a partial made of tags: the end of the dictation is missing, so not « no words ».
        assertEquals(TranscriptionOutcome.Failed, partial(" Euh."))
    }

    /** iOS `spokenNumbersLanguageCode`: the forced language, else the transcript's, else the keyboard's. */
    @Test
    fun `the sounds removed are those of the language spoken`() = runTest {
        suspend fun text(engine: String, provider: String, code: String, keyboard: String): String {
            val dictation = DictationContext(code, code, keyboard, DictationSource.KEYBOARD)
            val outcome = transcriber(engine = { _, _ -> engine }, providerId = provider)
                .transcribe(halfSecond, "tiny", dictation)
            return (outcome as TranscriptionOutcome.Text).text
        }
        // Whisper honours the code.
        assertEquals("Wir treffen uns um neun. ", text("Wir treffen uns um neun.", "whisper", "de", "en"))
        assertEquals("I think, um, yes. ", text("I think, um, yes.", "whisper", "fr", "en"))
        // Parakeet does not, and on Automatic no code is forced: the transcript decides.
        for ((provider, code) in listOf("parakeet" to "en", "parakeet" to "fr", "whisper" to "auto")) {
            for (keyboard in listOf("fr", "en", "de")) {
                assertEquals("Wir treffen uns um neun. ", text("Wir treffen uns um neun.", provider, code, keyboard))
                assertEquals("I think it is, fine. ", text("I think it is, um, fine.", provider, code, keyboard))
                assertEquals("Je pense, oui. ", text("Je pense, euh, oui.", provider, code, keyboard))
            }
        }
        // Too short to tell: the keyboard's language.
        assertEquals("Demain. ", text("Euh, demain.", "parakeet", "auto", "fr"))
        assertEquals("Tomorrow. ", text("Um, tomorrow.", "parakeet", "auto", "en"))
        assertEquals("Um, morgen. ", text("Um, morgen.", "parakeet", "auto", "de"))
    }

    // --- Spoken numbers (#574) ---

    private suspend fun spoken(
        engine: String,
        dictation: DictationContext = fixed("fr"),
        provider: String = "whisper",
        vararg vocabulary: VocabularyEntry,
    ): String {
        val outcome = transcriber(
            engine = { _, _ -> engine },
            providerId = provider,
            correctVocabulary = { VocabularyReplacer.outcome(it, vocabulary.toList()) },
        ).transcribe(halfSecond, "tiny", dictation)
        return (outcome as TranscriptionOutcome.Text).text
    }

    private fun follow(keyboard: String) =
        DictationContext(keyboard, TranscriptionLanguage.FOLLOW, keyboard, DictationSource.KEYBOARD)

    private fun automatic(keyboard: String) =
        DictationContext("auto", TranscriptionLanguage.AUTO, keyboard, DictationSource.KEYBOARD)

    /** iOS `testTheIssueExampleIsWrittenInDigitsWithNoSwitch`. */
    @Test
    fun testTheIssueExampleIsWrittenInDigitsWithNoSwitch() = runTest {
        assertEquals("1065. ", spoken("mille soixante-cinq"))
        assertEquals("mille soixante-cinq", debugEntries.single().raw)
        assertEquals("1065. ", lastTranscription.text.value)
    }

    /** iOS `testTranscriptKeepsTheEngineWords`: here the debug log is what keeps them. */
    @Test
    fun testTranscriptKeepsTheEngineWords() = runTest {
        assertEquals("23 euros. ", spoken("vingt-trois euros"))
        assertEquals("vingt-trois euros", debugEntries.last().raw)

        val dictus = requireNotNull(VocabularyEntry.create("Dictus", listOf("dictusse")))
        assertEquals("23 euros chez Dictus. ", spoken("vingt-trois euros chez dictusse", vocabulary = arrayOf(dictus)))
        assertEquals("vingt-trois euros chez dictusse", debugEntries.last().raw)

        assertEquals("Bonjour. ", spoken("Bonjour"))
        assertEquals("Bonjour", debugEntries.last().raw)
    }

    /** iOS `testTheCoordinatorCountsTheTextBeforeTheNumberPass`: the corrected text, sounds included. */
    @Test
    fun `the tally counts the words said, before the number pass`() = runTest {
        val dictus = requireNotNull(VocabularyEntry.create("Dictus", listOf("dictusse")))
        spoken(" Euh, mille soixante cinq euros chez dictusse", vocabulary = arrayOf(dictus))

        assertEquals("Euh, mille soixante cinq euros chez Dictus", tallied.single().first.trim())
    }

    @Test
    fun `a number before first-class is written in digits, a compound ordinal is not`() = runTest {
        assertEquals("We bought 20 first-class tickets. ", spoken("We bought twenty first-class tickets.", fixed("en")))
        assertEquals("She finished twenty-first. ", spoken("She finished twenty-first.", fixed("en")))
        assertEquals("She finished twenty first. ", spoken("She finished twenty first.", fixed("en")))
    }

    @Test
    fun `May one is a date unless it opens a question`() = runTest {
        assertEquals("The meeting is scheduled for May 1. ", spoken("The meeting is scheduled for May one.", fixed("en")))
        assertEquals("May 1 is a holiday. ", spoken("May one is a holiday.", fixed("en")))
        assertEquals("Thanks. May one ask why? ", spoken("Thanks. May one ask why?", fixed("en")))
    }

    /** The numbers go before the hesitation sounds, as iOS: after them, this would be « 23 euros ». */
    @Test
    fun `the numbers are read before the hesitation sounds go`() = runTest {
        assertEquals("20 trois amis. ", spoken("Vingt euh trois amis."))
        assertEquals("On est 23. ", spoken("On est vingt-trois, euh."))
    }

    /** A term the user saved is never converted, whatever moved before it. */
    @Test
    fun `a vocabulary term keeps its number words through both passes`() = runTest {
        val studio = requireNotNull(VocabularyEntry.create("Studio Vingt-Trois", listOf("studio vin trois")))
        assertEquals(
            "35 euros, le Studio Vingt-Trois, 23 euros. ",
            spoken("Trente-cinq euros, euh, le studio vin trois, euh, vingt-trois euros.", vocabulary = arrayOf(studio)),
        )
    }

    /** iOS `testParakeetFrenchSpeechOnAnEnglishKeyboardIsReadInFrench`. */
    @Test
    fun testParakeetFrenchSpeechOnAnEnglishKeyboardIsReadInFrench() = runTest {
        assertEquals(
            "J'ai compté 1065 personnes dans la salle ce matin. ",
            spoken("J'ai compté mille soixante-cinq personnes dans la salle ce matin.", follow("en"), "parakeet"),
        )
    }

    /** iOS `testAutoDetectReadsTheTranscriptLanguage`. Android has no Nemotron. */
    @Test
    fun testAutoDetectReadsTheTranscriptLanguage() = runTest {
        assertEquals(
            "Nous avons reçu 23 commandes depuis lundi dernier. ",
            spoken("Nous avons reçu vingt-trois commandes depuis lundi dernier.", automatic("en"), "whisper"),
        )
    }

    /** iOS `testAnotherDetectedLanguageLeavesTheTextUnchanged`, and the codes that force one. */
    @Test
    fun testAnotherDetectedLanguageLeavesTheTextUnchanged() = runTest {
        for (keyboard in listOf("fr", "en")) {
            for (text in listOf(
                "Hemos contado mil sesenta y cinco personas en la sala esta mañana.",
                "Das kostet dreiundzwanzig Euro und fünfzig Cent.",
                "Het kost vijftig cent.",
                "São quinze euros para você.",
                "Sono mille euro, grazie.",
            )) {
                assertEquals("$text ", spoken(text, follow(keyboard), "parakeet"))
                assertEquals("$text ", spoken(text, automatic(keyboard), "whisper"))
            }
        }
        // Forced to German: number words of the two languages stay too.
        assertEquals("Quinze euros, twenty dollars. ", spoken("Quinze euros, twenty dollars.", fixed("de")))
        assertEquals("Quinze euros, twenty dollars. ", spoken("Quinze euros, twenty dollars.", fixed("es")))
    }

    /** « este », « esta » and « porque » are Portuguese as much as Spanish: "um" stays (#582). */
    @Test
    fun `Portuguese keeps its words whatever the keyboard`() = runTest {
        for (keyboard in listOf("en", "fr")) {
            for (text in listOf("Este é um livro.", "Esta casa tem um jardim.", "Porque eu quero um café.")) {
                assertEquals("$text ", spoken(text, follow(keyboard), "parakeet"))
                assertEquals("$text ", spoken(text, automatic(keyboard), "whisper"))
            }
        }
    }

    /** A Dutch price has no other Dutch word: its « cent » is not a French hundred. */
    @Test
    fun `a short Dutch price stays as it is`() = runTest {
        for (text in listOf("Vijftig cent.", "Vijfentwintig cent.", "Tweeëntwintig cent.", "Twee cent.")) {
            assertEquals("$text ", spoken(text, follow("fr"), "parakeet"))
            assertEquals("$text ", spoken(text, automatic("fr"), "whisper"))
        }
        // « cent » alone still says nothing of the language: the keyboard decides, as on iOS.
        assertEquals("100 euros. ", spoken("cent euros", follow("fr"), "parakeet"))
    }

    /** The review's sentences, through the whole chain. */
    @Test
    fun `an ordinal and the question May one reach the text as said`() = runTest {
        assertEquals("She finished twenty-first. ", spoken("She finished twenty-first.", fixed("en")))
        assertEquals("May one ask a question? ", spoken("May one ask a question?", fixed("en")))
        assertEquals("C'est la vingt-deuxième fois. ", spoken("C'est la vingt-deuxième fois."))
    }

    /** iOS `testAForcedCodeWinsWithoutMeasuring`: the text's own language is not asked. */
    @Test
    fun testAForcedCodeWinsWithoutMeasuring() = runTest {
        assertEquals("You owe me 15 euros. ", spoken("You owe me quinze euros.", follow("fr")))
        assertEquals("Je te dois 15 euros. ", spoken("Je te dois fifteen euros.", fixed("en")))
    }

    /** iOS `testAnUnreadableTranscriptFallsBackToTheKeyboard`: nothing to read, or a tie. */
    @Test
    fun testAnUnreadableTranscriptFallsBackToTheKeyboard() = runTest {
        assertEquals("Quinze. ", spoken("Quinze.", follow("en"), "parakeet"))
        assertEquals("15. ", spoken("Quinze.", follow("fr"), "parakeet"))
        assertEquals("the chat est à 15. ", spoken("the chat est à quinze", follow("fr"), "parakeet"))
    }

    /** Number words alone are enough to tell the two languages apart. */
    @Test
    fun `a short amount is read in its own language, whatever the keyboard`() = runTest {
        for (keyboard in listOf("fr", "en", "de")) {
            assertEquals("23 euros. ", spoken("Vingt-trois euros.", follow(keyboard), "parakeet"))
            assertEquals("50 cents. ", spoken("Fifty cents.", follow(keyboard), "parakeet"))
        }
    }

    /** A cue beside a number is judged by the words the user said, as before the number pass. */
    @Test
    fun `spoken punctuation beside a number is not lost`() = runTest {
        assertEquals("C'est fini, 20 personnes sont venues. ", spoken("C'est fini virgule vingt personnes sont venues"))
        assertEquals("C'est fini. 1065 personnes, euro. ", spoken("C'est fini euh point mille soixante-cinq personnes virgule euro"))
        assertEquals("I have 15, not 20. ", spoken("I have fifteen comma not twenty", fixed("en")))
        // These stayed in words beside the words « vingt-trois » and "three" already.
        assertEquals("J'en ai 23 virgule deux aussi. ", spoken("J'en ai vingt-trois virgule deux aussi"))
        assertEquals("version 23 period. ", spoken("version twenty three period", fixed("en")))
    }

    /** « et » is the only French word here, and the number pass takes it. */
    @Test
    fun `automatic punctuation reads the language before the numbers are written`() = runTest {
        for (keyboard in listOf("fr", "en")) {
            assertEquals("71. ", spoken("soixante et onze, euh, point", automatic(keyboard)))
            assertEquals("71. ", spoken("soixante et onze, euh, point", automatic(keyboard), "parakeet"))
        }
    }

    @Test
    fun `punctuation is as before with a chosen language or with no number written`() = runTest {
        assertEquals("71. ", spoken("soixante et onze, euh, point", fixed("fr")))
        assertEquals("version 23 period. ", spoken("version twenty three period", fixed("en")))
        // No French word: « point » is not read as a sign, with or without a number.
        assertEquals("Demain, point. ", spoken("Demain, euh, point", automatic("fr")))
        assertEquals("23, point. ", spoken("vingt-trois, euh, point", automatic("fr")))
        assertEquals("J'arrive. ", spoken("J'arrive, euh, point", automatic("fr")))
    }

    @Test
    fun `a partial take is written in digits too`() = runTest {
        val outcome = transcriber(
            engine = { _, _ -> awaitCancellation() },
            atTimeout = SttTranscript(" Le taux est de trois virgule cinq pour cent", segmentCount = 1, complete = false),
        ).transcribe(halfSecond, "small", fixed("fr"))

        assertEquals(TranscriptionOutcome.Partial("Le taux est de 3,5 %. "), outcome)
    }

    // --- Dictation tally (#201) ---

    @Test
    fun `a take with words reaches the tally with its text and rounded audio seconds`() = runTest {
        // 2.5 s of audio rounds to 3, as iOS rounds audioDuration.
        transcriber(engine = { _, _ -> " Bonjour à tous" }).transcribe(FloatArray(40_000), "tiny", fixed("fr"))

        assertEquals(listOf("Bonjour à tous" to 3), tallied.map { (text, seconds) -> text.trim() to seconds })
    }

    @Test
    fun `a partial take reaches the tally, since its text is inserted`() = runTest {
        val partial = SttTranscript(" Bonjour à tous", segmentCount = 1, complete = false)
        transcriber(engine = { _, _ -> awaitCancellation() }, atTimeout = partial).transcribe(halfSecond, "small", fixed("fr"))

        assertEquals(listOf("Bonjour à tous" to 1), tallied.map { (text, seconds) -> text.trim() to seconds })
    }

    @Test
    fun `no words or a failure leave the tally untouched`() = runTest {
        transcriber(engine = { _, _ -> " ..." }).transcribe(halfSecond, "tiny", fixed("fr"))
        transcriber(modelPath = null).transcribe(halfSecond, "tiny", fixed("fr"))
        transcriber(engine = { _, _ -> throw IllegalStateException("boom") }).transcribe(halfSecond, "tiny", fixed("fr"))

        assertTrue(tallied.isEmpty())
    }

    @Test
    fun `a tally that cannot be written does not fail the dictation`() = runTest {
        tallyFails = true

        val outcome = transcriber(engine = { _, _ -> " Bonjour" }).transcribe(halfSecond, "tiny", fixed("fr"))

        assertEquals(TranscriptionOutcome.Text("Bonjour. "), outcome)
    }

    // --- Transcription debug log (#295) ---

    @Test
    fun `every take the engine returned is logged with the language that reached the engine`() = runTest {
        // (stored mode, keyboard, code handed to the engine) → iOS transcriptionMode.
        val modes = listOf(
            Triple(TranscriptionLanguage.FOLLOW, "de", "de") to "followKeyboard",
            Triple("auto", "de", "auto") to "autoDetect",
            Triple("fr", "de", "fr") to "explicit(fr)",
        )
        // provider → (iOS sttEngine, whether the engine honours the code).
        val engines = mapOf("whisper" to ("WK" to true), "parakeet" to ("PK" to false))
        for ((providerId, engine) in engines) {
            for ((mode, description) in modes) {
                debugEntries.clear()
                val (stored, keyboard, sttLanguage) = mode
                var heard: String? = null
                transcriber(engine = { _, language -> heard = language; " Hallo" }, providerId = providerId)
                    .transcribe(halfSecond, "tiny", DictationContext(sttLanguage, stored, keyboard, DictationSource.KEYBOARD))

                val case = "$providerId $stored"
                assertEquals(case, sttLanguage, heard)
                val entry = debugEntries.single()
                assertEquals(case, "<KBD>", entry.writer)
                assertEquals(case, engine.first, entry.metrics.sttEngine)
                assertEquals(
                    case,
                    LanguageResolution(description, keyboard, sttLanguage, sttLanguageIsEffective = engine.second),
                    entry.metrics.languageResolution,
                )
            }
        }
    }

    @Test
    fun `the logged entry is the iOS polish-off event for the engine's own text`() = runTest {
        transcriber(engine = { _, _ -> " Bonjour à tous" }).transcribe(halfSecond, "small-q5_1", fixed("fr"))

        val entry = debugEntries.single()
        assertEquals(" Bonjour à tous", entry.raw)
        assertEquals("<APP>", entry.writer)
        assertEquals(NOW_MS, entry.timestampMs)
        val metrics = entry.metrics
        assertEquals("skippedToggleOff", metrics.outcome)
        assertEquals("none", metrics.engine)
        assertEquals("small-q5_1", metrics.sttModelID)
        assertNull(metrics.detectedLanguage)
        assertEquals(15, metrics.rawCharCount)
        assertEquals(15, metrics.polishedCharCount)
        val timings = checkNotNull(metrics.timings)
        assertEquals(timings.preprocessMs + timings.engineMs + timings.postprocessMs, metrics.latencyMs)
    }

    @Test
    fun `a take without words is logged, a failure is not`() = runTest {
        transcriber(engine = { _, _ -> " ..." }).transcribe(halfSecond, "tiny", fixed("fr"))
        assertEquals(" ...", debugEntries.single().raw)

        debugEntries.clear()
        transcriber(modelPath = null).transcribe(halfSecond, "tiny", fixed("fr"))
        transcriber(providerStarts = false).transcribe(halfSecond, "tiny", fixed("fr"))
        transcriber(engine = { _, _ -> throw IllegalStateException("boom") }).transcribe(halfSecond, "tiny", fixed("fr"))
        transcriber(engine = { _, _ -> awaitCancellation() }).transcribe(halfSecond, "small", fixed("fr"))
        assertTrue(debugEntries.isEmpty())
    }

    @Test
    fun `a debug log that cannot be written does not fail the dictation`() = runTest {
        debugLogFails = true

        val outcome = transcriber(engine = { _, _ -> " Bonjour" }).transcribe(halfSecond, "tiny", fixed("fr"))

        assertEquals(TranscriptionOutcome.Text("Bonjour. "), outcome)
    }

    // --- No words ---

    @Test
    fun `no audio is no words`() {
        assertEquals(TranscriptionOutcome.NoWordsDetected, transcriber().rejectBeforeEngine(FloatArray(0)))
    }

    @Test
    fun `a take under half a second is no words`() {
        val short = FloatArray(RecordingDurationPolicy.MINIMUM_SAMPLE_COUNT - 1)

        assertEquals(TranscriptionOutcome.NoWordsDetected, transcriber().rejectBeforeEngine(short))
    }

    @Test
    fun `a take of half a second goes to the engine`() {
        assertNull(transcriber().rejectBeforeEngine(halfSecond))
    }

    // #525: the microphone's input ended on an error (the audio server died), iOS InterruptedDictationPolicy.

    @Test
    fun `a failed capture of half a second is still transcribed`() {
        assertNull(transcriber().rejectBeforeEngine(halfSecond, captureFailed = true))
    }

    @Test
    fun `a failed capture under half a second fails instead of no words`() {
        val short = FloatArray(RecordingDurationPolicy.MINIMUM_SAMPLE_COUNT - 1)

        assertEquals(TranscriptionOutcome.Failed, transcriber().rejectBeforeEngine(short, captureFailed = true))
        assertEquals(TranscriptionOutcome.Failed, transcriber().rejectBeforeEngine(FloatArray(0), captureFailed = true))
    }

    @Test
    fun `empty engine text is no words`() = runTest {
        val outcome = transcriber(engine = { _, _ -> "" }).transcribe(halfSecond, "tiny", fixed("fr"))

        assertEquals(TranscriptionOutcome.NoWordsDetected, outcome)
    }

    @Test
    fun `blank engine text is no words`() = runTest {
        val outcome = transcriber(engine = { _, _ -> " \n\t " }).transcribe(halfSecond, "tiny", fixed("fr"))

        assertEquals(TranscriptionOutcome.NoWordsDetected, outcome)
    }

    @Test
    fun `a Whisper music tag alone is no words`() = runTest {
        val outcome = transcriber(engine = { _, _ -> " [Musique]." }).transcribe(halfSecond, "tiny", fixed("fr"))

        assertEquals(TranscriptionOutcome.NoWordsDetected, outcome)
    }

    @Test
    fun `an ellipsis alone is no words`() = runTest {
        val outcome = transcriber(engine = { _, _ -> " ..." }).transcribe(halfSecond, "small-q5_1", fixed("fr"))

        assertEquals(TranscriptionOutcome.NoWordsDetected, outcome)
    }

    @Test
    fun `a Parakeet result made of tags is no words`() = runTest {
        val outcome = transcriber(engine = { _, _ -> "(silence) [BLANK_AUDIO]" })
            .transcribe(halfSecond, "parakeet-tdt-0.6b-v3", fixed("fr"))

        assertEquals(TranscriptionOutcome.NoWordsDetected, outcome)
    }

    @Test
    fun `an asterisk marker alone is no words`() = runTest {
        val outcome = transcriber(engine = { _, _ -> " *Bruit de chute*" }).transcribe(halfSecond, "small-q5_1", fixed("fr"))

        assertEquals(TranscriptionOutcome.NoWordsDetected, outcome)
    }

    // --- Failed ---

    @Test
    fun `missing model is failed`() = runTest {
        val outcome = transcriber(modelPath = null).transcribe(halfSecond, "tiny", fixed("fr"))

        assertEquals(TranscriptionOutcome.Failed, outcome)
    }

    @Test
    fun `provider that cannot start is failed`() = runTest {
        val outcome = transcriber(providerStarts = false).transcribe(halfSecond, "tiny", fixed("fr"))

        assertEquals(TranscriptionOutcome.Failed, outcome)
    }

    @Test
    fun `timeout is failed`() = runTest {
        val outcome = transcriber(engine = { _, _ -> awaitCancellation() }).transcribe(halfSecond, "tiny", fixed("fr"))

        assertEquals(TranscriptionOutcome.Failed, outcome)
    }

    @Test
    fun `timeout before any segment is failed`() = runTest {
        // Whisper returns null when the abort left no segment.
        val outcome = transcriber(engine = { _, _ -> awaitCancellation() }, atTimeout = null)
            .transcribe(halfSecond, "small", fixed("fr"))

        assertEquals(TranscriptionOutcome.Failed, outcome)
    }

    @Test
    fun `timeout after some segments is partial with their joined text`() = runTest {
        val partial = SttTranscript(" Bonjour à tous. Voici la suite", segmentCount = 2, complete = false)
        val outcome = transcriber(engine = { _, _ -> awaitCancellation() }, atTimeout = partial)
            .transcribe(halfSecond, "small", fixed("fr"))

        assertEquals(TranscriptionOutcome.Partial("Bonjour à tous. Voici la suite. "), outcome)
    }

    @Test
    fun `partial segments without a word are failed, not no words`() = runTest {
        val partial = SttTranscript(" [Musique]", segmentCount = 1, complete = false)
        val outcome = transcriber(engine = { _, _ -> awaitCancellation() }, atTimeout = partial)
            .transcribe(halfSecond, "small", fixed("fr"))

        assertEquals(TranscriptionOutcome.Failed, outcome)
    }

    @Test
    fun `the engine gets the model's proportional timeout`() = runTest {
        var seenTimeoutMs: Long? = null
        val threeMinutes = FloatArray(180 * RecordingDurationPolicy.SAMPLE_RATE_HZ)
        DictationTranscriber(
            ensureModel = { "/models/small.bin" },
            withProvider = { _, _, use ->
                use(FakeProvider({ _, _ -> "Ok" }, null) { timeoutMs -> seenTimeoutMs = timeoutMs })
            },
            wakeLock = wakeLock,
            lastTranscription = lastTranscription,
            recordTally = { _, _ -> null },
            recordDebugEntry = {},
            correctVocabulary = { VocabularyReplacer.Outcome(it) },
        ).transcribe(threeMinutes, "small", fixed("fr"))

        assertEquals(324_000L, seenTimeoutMs)
    }

    @Test
    fun `engine exception is failed`() = runTest {
        val outcome = transcriber(engine = { _, _ -> throw IllegalStateException("native crash") })
            .transcribe(halfSecond, "tiny", fixed("fr"))

        assertEquals(TranscriptionOutcome.Failed, outcome)
    }

    @Test(expected = CancellationException::class)
    fun `cancellation is not swallowed as a failure`() = runTest {
        transcriber(engine = { _, _ -> throw CancellationException("left the screen") })
            .transcribe(halfSecond, "tiny", fixed("fr"))
    }

    // --- Text ---

    @Test
    fun `engine text is post-processed and returned`() = runTest {
        val outcome = transcriber(engine = { _, _ -> " Bonjour " }).transcribe(halfSecond, "tiny", fixed("fr"))

        assertEquals(TranscriptionOutcome.Text("Bonjour. "), outcome)
    }

    @Test
    fun `tags are dropped from text with words`() = runTest {
        val outcome = transcriber(engine = { _, _ -> " Bonjour [Musique] ça va" }).transcribe(halfSecond, "tiny", fixed("fr"))

        assertEquals(TranscriptionOutcome.Text("Bonjour ça va. "), outcome)
    }

    @Test
    fun `the engine gets the samples and language it was given`() = runTest {
        var seen: Pair<Int, String>? = null
        transcriber(engine = { samples, language -> seen = samples.size to language; "Ok" })
            .transcribe(halfSecond, "tiny", fixed("fr"))

        assertEquals(halfSecond.size to "fr", seen)
    }

    // --- Wake lock (#225) ---

    // A half-second take gets the 120 s floor, plus the 60 s an aborted Whisper decode gets to
    // return its segments.
    private val heldThenReleased = listOf("acquire(180000)", "release")

    @Test
    fun `the wake lock is held while the engine runs, capped at the timeout plus the abort grace`() = runTest {
        var heldDuringEngine = false
        transcriber(engine = { _, _ -> heldDuringEngine = wakeLock.held; "Ok" }).transcribe(halfSecond, "tiny", fixed("fr"))

        assertTrue("the engine ran without the wake lock", heldDuringEngine)
        assertEquals(heldThenReleased, wakeLock.events)
    }

    @Test
    fun `the wake lock is released after an engine exception`() = runTest {
        transcriber(engine = { _, _ -> throw IllegalStateException("native crash") }).transcribe(halfSecond, "tiny", fixed("fr"))

        assertEquals(heldThenReleased, wakeLock.events)
    }

    @Test
    fun `the wake lock is released when the transcription is cancelled`() = runTest {
        try {
            transcriber(engine = { _, _ -> throw CancellationException("left the screen") })
                .transcribe(halfSecond, "tiny", fixed("fr"))
        } catch (expected: CancellationException) {
        }

        assertEquals(heldThenReleased, wakeLock.events)
    }

    @Test
    fun `the wake lock is released when the caller gives up mid-decode`() = runTest {
        // The service scope is cancelled (service destroyed) while the engine runs.
        val result = withTimeoutOrNull(1_000L) {
            transcriber(engine = { _, _ -> awaitCancellation() }).transcribe(halfSecond, "tiny", fixed("fr"))
        }

        assertNull(result)
        assertEquals(heldThenReleased, wakeLock.events)
    }

    @Test
    fun `the wake lock is released at a timeout with no segment`() = runTest {
        transcriber(engine = { _, _ -> awaitCancellation() }).transcribe(halfSecond, "small", fixed("fr"))

        assertEquals(heldThenReleased, wakeLock.events)
    }

    @Test
    fun `the wake lock is released at a timeout with some segments`() = runTest {
        val partial = SttTranscript(" Bonjour", segmentCount = 1, complete = false)
        transcriber(engine = { _, _ -> awaitCancellation() }, atTimeout = partial).transcribe(halfSecond, "small", fixed("fr"))

        assertEquals(heldThenReleased, wakeLock.events)
    }

    @Test
    fun `no wake lock when the model is missing or the provider cannot start`() = runTest {
        transcriber(modelPath = null).transcribe(halfSecond, "tiny", fixed("fr"))
        transcriber(providerStarts = false).transcribe(halfSecond, "tiny", fixed("fr"))

        assertFalse(wakeLock.held)
        assertEquals(emptyList<String>(), wakeLock.events)
    }

    private class FakeProvider(
        private val engine: suspend (FloatArray, String) -> String,
        private val atTimeout: SttTranscript?,
        override val providerId: String = "fake",
        private val onTimeoutMs: (Long) -> Unit = {},
    ) : SttProvider {
        override val displayName = "Fake"
        override val supportedLanguages = listOf("fr")
        override val isReady = true
        override suspend fun initialize(modelPath: String) = true
        override suspend fun transcribe(samples: FloatArray, language: String) = engine(samples, language)
        override suspend fun transcribe(samples: FloatArray, language: String, timeoutMs: Long): SttTranscript? {
            onTimeoutMs(timeoutMs)
            // Virtual-time timeout: the default's elapsedRealtime clock needs a device.
            return withTimeoutOrNull(timeoutMs) { engine(samples, language) }
                ?.let { text -> SttTranscript(text, segmentCount = null, complete = true) }
                ?: atTimeout
        }
        override suspend fun release() = Unit
    }

    private companion object {
        const val NOW_MS = 1_793_000_000_000L
    }
}
