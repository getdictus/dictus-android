package dev.pivisolutions.dictus.core.whisper

import dev.pivisolutions.dictus.core.numbers.SpokenNumbers
import dev.pivisolutions.dictus.core.vocabulary.VocabularyEntry
import dev.pivisolutions.dictus.core.vocabulary.VocabularyReplacer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hesitation sounds taken out of a dictation (#582). Every sentence here is synthetic.
 *
 * Port of iOS `HesitationSoundsTests.swift`, same names, order and sentences, so the two files can
 * be compared line by line. Every sentence goes through the spoken-number pass first (#574), as in
 * a dictation. The iOS tests of the transcript and of the call site are in
 * `DictationTranscriberTest`.
 */
class HesitationSoundsTest {

    private fun assertFrench(input: String, expected: String) =
        assertEquals(expected, bothPasses(input, "fr"))

    private fun assertEnglish(input: String, expected: String) =
        assertEquals(expected, bothPasses(input, "en"))

    private fun bothPasses(engine: String, language: String, protecting: List<IntRange> = emptyList()): String {
        val numbers = SpokenNumbers.outcome(engine, language, protecting)
        return HesitationSounds.removed(numbers.text, language, numbers.protected)
    }

    /** The vocabulary pass, then the two others, as `DictationTranscriber` chains them. */
    private fun withVocabulary(engine: String, term: String, variant: String, language: String): String {
        val entry = requireNotNull(VocabularyEntry.create(term, listOf(variant)))
        val outcome = VocabularyReplacer.outcome(engine, listOf(entry))
        return bothPasses(outcome.text, language, outcome.writtenRanges)
    }

    // --- The sounds ---

    @Test
    fun testEachFrenchSoundAndItsLengthenedForms() {
        for (sound in listOf("euh", "euhhh", "euuuh", "heu", "heuuu", "hum", "hummm", "hmm", "hmmm", "mmh", "mmmhhh", "Euh", "EUH")) {
            assertFrench("Je voudrais $sound un café.", "Je voudrais un café.")
        }
    }

    @Test
    fun testEachEnglishSoundAndItsLengthenedForms() {
        for (sound in listOf("uh", "uhhh", "um", "ummm", "erm", "ermmm", "uhm", "uhmm", "hmm", "hmmm", "mmm", "Mmm", "Um")) {
            assertEnglish("I would like $sound a coffee.", "I would like a coffee.")
        }
    }

    /** The French list is the five sounds Pierre approved, and only them. */
    @Test
    fun testEnglishSoundsStayInFrench() {
        for (sound in listOf("uh", "um", "uhm", "erm", "mm")) {
            val text = "Je voudrais $sound un café."
            assertFrench(text, text)
        }
    }

    @Test
    fun testHmmAndMmmInEnglish() {
        assertEnglish("Hmm, we can go.", "We can go.")
        assertEnglish("It was, mmm, fine.", "It was, fine.")
        assertEnglish("I am done, hmmm.", "I am done.")
        assertEnglish("We can go. Mmm, maybe not.", "We can go. Maybe not.")
        assertEnglish("I have 5, mm, maybe 6.", "I have 5, maybe 6.")
    }

    // --- What the gap cleanup may not touch ---

    @Test
    fun testASymbolBesideASoundStays() {
        for ((engine, expected) in listOf(
            "Um, @alice will reply." to "@alice will reply.", "Ask, um, @alice." to "Ask, @alice.",
            "Um, #swift is here." to "#swift is here.", "Um, /tmp is full." to "/tmp is full.",
            "Um, \$5 is enough." to "\$5 is enough.", "It is, um, -5 degrees." to "It is, -5 degrees.",
            "Um, -5 degrees." to "-5 degrees.", "Um, .5 is enough." to ".5 is enough.", "Um, ~5 people." to "~5 people.",
            "Um, (maybe) yes." to "(Maybe) yes.", "Um, 😀 hello." to "😀 Hello.", "Good 😀 um, bye." to "Good 😀 bye.",
            "Good, um 😀" to "Good, 😀", "Um 😀" to "😀", "Good, um :) bye." to "Good, :) bye.", "Good. Um ;-)" to "Good. ;-)",
            "I write C# um, daily." to "I write C# daily.", "One + um two." to "One + two.", "One um * two." to "One * two.",
            "Um, alice@example.com is mine." to "alice@example.com is mine.", "Um, km/h or mph." to "km/h or mph.",
        )) {
            assertEnglish(engine, expected)
        }
    }

    /** Attached to something, the word is not a hesitation. */
    @Test
    fun testASoundAttachedToASymbolStays() {
        for (text in listOf("Ask @um now.", "See um.com today.", "Tag it #um please.", "Open /um now.", "Write um/uh here.", "Say um-hum now.")) {
            assertEnglish(text, text)
        }
        assertEnglish("I—um—think.", "I—think.")
        assertEnglish("Well...um...yes.", "Well...yes.")
    }

    /** The symbols of the user's own spelling stay. */
    @Test
    fun testTheSymbolsOfAVocabularyTermStay() {
        for ((term, engine, expected) in listOf(
            Triple("@alice", "Um, alice handle will reply.", "@alice will reply."),
            Triple("@alice", "Um, twenty three times, um, alice handle, um, replied.", "23 times, @alice, replied."),
            Triple(", um -", "So alice handle um, yes.", "So , um - yes."),
            Triple("alice...", "Um, twenty three alice handle, um. Yes.", "23 alice.... Yes."),
        )) {
            assertEquals(expected, withVocabulary(engine, term, "alice handle", "en"))
        }
    }

    @Test
    fun testLineBreaksOnEitherSideStay() {
        for ((engine, expected) in listOf(
            "The first item is done. Um,\n\nThe next item is open." to "The first item is done.\n\nThe next item is open.",
            "The first item is done.\n\nUm, the next item is open." to "The first item is done.\n\nThe next item is open.",
            "Milk, um\nbread" to "Milk\nbread", "Milk um.\nBread" to "Milk.\nBread", "Milk\num, bread" to "Milk\nbread",
            "Milk\num\nbread" to "Milk\n\nbread", "- um, milk\n- um, bread" to "- milk\n- bread",
            "Milk um\n- bread" to "Milk\n- bread", "“Milk”, um.\n“Bread”" to "“Milk”.\n“Bread”",
            "(milk, um\n) bread" to "(milk\n) bread", "Milk, um\n" to "Milk\n",
        )) {
            assertEnglish(engine, expected)
        }
    }

    /**
     * On 20,000 generated texts, the ones iOS generates: apart from the sounds, the spaces, the
     * commas and the marks that merge, every character comes back in the same order, line breaks
     * included.
     */
    @Test
    fun testNothingElseIsEverLost() {
        var state = 1376uL
        fun pick(choices: List<String>): String {
            state = state * 6_364_136_223_846_793_005uL + 1_442_695_040_888_963_407uL
            return choices[((state shr 33) % choices.size.toULong()).toInt()]
        }
        val gaps = listOf(" ", " ", " ", ", ", ". ", "? ", "! ", "; ", ": ", " — ", " - ", "... ", "… ", "\n", ",\n\n", ".\n- ", "\u00A0")
        val symbols = listOf(
            "", "", "", "", "", "@", "#", "/", "$", "€", "%", "+", "*", "&", "=", "_", "~", "“", "”", "« ", " »", "(", ")", "\"",
            "[", "]", "😀", "👩‍👩‍👧", "•", "→", "°", "'", "’",
        )
        var changed = 0
        for ((language, sounds) in listOf(
            "en" to listOf("um", "Um", "uh", "hmm", "mm", "hm"),
            "fr" to listOf("euh", "Euh", "hum", "mmh", "hm"),
        )) {
            val words = sounds + sounds + listOf("yes", "Alice", "red", "cm", "km", "l'eau", "25")
            val sound = Regex("(?i)\\b(?:${sounds.joinToString("|")})\\b")
            fun kept(text: String): String = text.replace(sound, "")
                .filter { it == '\n' || !(it.isWhitespace() || it in ",.!?…;:-—") }.lowercase()
            repeat(10_000) {
                val text = (0 until 6).joinToString("") { pick(symbols) + pick(words) + pick(symbols) + pick(gaps) }
                val output = HesitationSounds.removed(text, language)
                if (output != text) changed++
                if (output.isEmpty()) {
                    // Silence: nothing but sounds, quotes and punctuation.
                    assertTrue(text, kept(text).all { it in "«»“”‘’()[]\"" })
                } else {
                    assertEquals("$text → $output", kept(text), kept(output))
                }
            }
        }
        assertTrue("$changed texts changed", changed > 5_000)
    }

    // --- Punctuation ---

    @Test
    fun testAroundCommas() {
        assertFrench("un petit, euh, peut-être", "un petit, peut-être")
        assertFrench("un petit, euh peut-être", "un petit, peut-être")
        assertFrench("un petit euh, peut-être", "un petit peut-être")
        assertFrench("un petit euh peut-être", "un petit peut-être")
        assertEnglish("It was, um, fine.", "It was, fine.")
    }

    @Test
    fun testAtTheEnd() {
        assertFrench("bon euh.", "bon.")
        assertFrench("C'est bon, euh.", "C'est bon.")
        assertFrench("C'est bon, euh", "C'est bon")
        assertFrench("C'est bon. Euh.", "C'est bon.")
        assertFrench("C'est bon. Euh", "C'est bon.")
        assertFrench("Tu viens euh ?", "Tu viens ?")
        assertFrench("Je ne sais pas, euh...", "Je ne sais pas...")
        assertEnglish("I am done, um.", "I am done.")
    }

    @Test
    fun testAroundOtherMarks() {
        assertFrench("Je pars. Euh. Tu restes.", "Je pars. Tu restes.")
        assertFrench("Tu viens ? Euh... oui.", "Tu viens ? Oui.")
        assertFrench("Il faut : euh, du pain.", "Il faut : du pain.")
        assertFrench("Il a dit, euh, « oui ».", "Il a dit, « oui ».")
        assertFrench("Un café — euh — un thé.", "Un café — un thé.")
        assertFrench("Bonjour,\neuh, je pars.", "Bonjour,\nje pars.")
    }

    /** A quote or a bracket that opens after the first sound stays. */
    @Test
    fun testAnOpeningMarkAfterALeadingSoundStays() {
        assertFrench("Euh, « bonjour ».", "« Bonjour ».")
        assertFrench("Euh, «\u00A0bonjour\u00A0».", "«\u00A0Bonjour\u00A0».")
        assertFrench("Euh, hum, « bonjour ».", "« Bonjour ».")
        assertEnglish("Um, “hello”, she said.", "“Hello”, she said.")
        assertEnglish("Um, \"hello\", she said.", "\"Hello\", she said.")
        assertEnglish("Um (maybe) we go.", "(Maybe) we go.")
    }

    @Test
    fun testAClosingMarkAfterASoundStays() {
        assertFrench("« Oui, euh », dit-il.", "« Oui », dit-il.")
        assertFrench("« Oui. Euh. » Il part.", "« Oui. » Il part.")
        assertEnglish("We go (now! Um) or later.", "We go (now!) or later.")
        assertEnglish("\"We go. Um\" she said.", "\"We go.\" she said.")
    }

    /** The sound's full stop wins over the comma before it, and the closing quote stays. */
    @Test
    fun testATerminatorAfterAClosingQuoteStays() {
        for (mark in listOf(".", "?", "!", "...")) {
            assertEnglish("Use “red”, um$mark Then stop.", "Use “red”$mark Then stop.")
            assertEnglish("Use “red” um$mark Then stop.", "Use “red”$mark Then stop.")
            assertEnglish("Use \"red\", um$mark Then stop.", "Use \"red\"$mark Then stop.")
            assertEnglish("Use “red,” um$mark Then stop.", "Use “red”$mark Then stop.")
            assertEnglish("Use (red), um$mark Then stop.", "Use (red)$mark Then stop.")
            assertEnglish("Use “red”, um$mark", "Use “red”$mark")
        }
        assertFrench("Dis « rouge », euh. Puis arrête.", "Dis « rouge ». Puis arrête.")
        assertFrench("Tu dis « rouge », euh ? Puis arrête.", "Tu dis « rouge » ? Puis arrête.")
        assertFrench("Dis « rouge », euh ! Puis arrête.", "Dis « rouge » ! Puis arrête.")
        assertEnglish("Use (“red”, um.) Then stop.", "Use (“red”.) Then stop.")
        // The quoted sentence already has its end.
        assertEnglish("She said “stop!”, um. Then she left.", "She said “stop!” Then she left.")
        assertEnglish("“Stop.” Um. Then she left.", "“Stop.” Then she left.")
    }

    @Test
    fun testAClosingQuoteBeforeASoundStays() {
        assertEnglish("Use “red”, um, then stop.", "Use “red”, then stop.")
        assertEnglish("Use “red” um, then stop.", "Use “red” then stop.")
        assertEnglish("Use “red”, um", "Use “red”")
        assertEnglish("Use “red”, um, “blue”.", "Use “red”, “blue”.")
        assertEnglish("Use “red”, Um, then stop.", "Use “red”, then stop.")
        assertEnglish("(“red”, um) or blue.", "(“red”) or blue.")
    }

    @Test
    fun testTheStrongerSeparatorStays() {
        assertEnglish("We go; um. Then we stop.", "We go. Then we stop.")
        assertEnglish("We go, um; then we stop.", "We go; then we stop.")
        assertFrench("Un café euh — un thé.", "Un café — un thé.")
    }

    /**
     * Every mark around one or two sounds, at the start, in the middle and at the end: no word,
     * quote or bracket is lost, a sentence keeps its end, and no separator is doubled.
     */
    @Test
    fun testEveryCombinationOfMarksAroundASound() {
        val pairs = listOf("“" to "”", "« " to " »", "(" to ")", "\"" to "\"")
        val marks = listOf("", ",", ".", " ?", "!", "...", "…", ";", " :", " —")
        val broken = Regex("""  |[,;:—]\s*[,;:.?!…—]|[?!…;:]\s*[,;:.?!…—]|\.\s*[,;:?!…—]|^[\s,;:.?!…—]|[\s,—]$|,\s*[”»)]\s*[,;:.?!…—]""")
        var count = 0
        fun quotes(text: String) = text.filter { it in "“”«»()\"" }
        fun words(text: String) = text.lowercase().split(Regex("""\P{L}+""")).filter { it.isNotEmpty() }
        fun check(text: String, sound: String, endsSentence: Boolean) {
            count++
            val output = HesitationSounds.removed(text, "en")
            val message = "$text → $output"
            assertEquals(message, quotes(text), quotes(output))
            assertEquals(message, words(text.replace(sound, "")), words(output))
            if (endsSentence) assertTrue(message, output.any { it in ".?!…" })
            if (":)" in text) return // Read as a smiley, and kept whole.
            assertFalse(message, broken.containsMatchIn(output))
            // “red, um” leaves no comma before the closing mark; “red,” um keeps the user's own.
            if (!Regex("""red,\s*[”»)"]""").containsMatchIn(text)) {
                assertFalse(message, Regex(""",\s*[”»)]""").containsMatchIn(output))
            }
        }
        for ((open, close) in pairs) {
            for (before in marks) {
                for (after in marks) {
                    for (sound in listOf("um", "um, uh")) {
                        val ends = (before + after).any { it in ".?!…" }
                        check("Use red$before $sound$after then stop", sound, ends)
                        check("Use ${open}red$close$before $sound$after then stop", sound, ends)
                        check("Use ${open}red$before$close $sound$after then stop", sound, ends)
                        check("Use ${open}red$before $sound$after$close then stop", sound, ends)
                        check("Use red$before $sound$after ${open}then$close stop", sound, ends)
                        check("Use red$before $open$sound$after then$close stop", sound, false)
                        check("Use ${open}red$close$before $sound$after", sound, ends)
                        check("Use ${open}red$before $sound$after$close", sound, ends)
                    }
                }
                for (sound in listOf("Um", "Um, uh")) {
                    check("$sound$before ${open}then$close stop", sound, false)
                    check("$open$sound$before then$close stop", sound, false)
                    check("$sound$before then stop", sound, false)
                }
            }
        }
        assertEquals(6_640, count)
    }

    @Test
    fun testSeveralSoundsInARow() {
        assertFrench("Je veux, euh, hum, euh, partir.", "Je veux, partir.")
        assertFrench("Euh, hum. Je pars.", "Je pars.")
        assertEnglish("Um, uh, I think, uh, yes.", "I think, yes.")
    }

    // --- Capitals ---

    @Test
    fun testTheCapitalPassesToTheNextWord() {
        assertFrench("Euh, je pense.", "Je pense.")
        assertFrench("Je pars. Euh, c'est tard.", "Je pars. C'est tard.")
        assertFrench("Euh, élise arrive.", "Élise arrive.")
        assertEnglish("Um, we can go. Uh, maybe not.", "We can go. Maybe not.")
    }

    @Test
    fun testNoCapitalIsInvented() {
        assertFrench("euh, je pense", "je pense")
        assertEnglish("It is, Um, fine.", "It is, fine.")
        assertFrench("Euh, iPhone ou iPad ?", "iPhone ou iPad ?")
        assertFrench("Euh, 5 euros.", "5 euros.")
    }

    /** A mark attached to the word is part of a name, a full stop or an ellipsis is not. */
    @Test
    fun testANameWithADotInFrontGetsNoCapital() {
        assertEnglish("Um, .gitignore is missing.", ".gitignore is missing.")
        assertEnglish("Um, “.gitignore” is missing.", "“.gitignore” is missing.")
        assertEnglish("Um, --help is missing.", "--help is missing.")
        assertEnglish("We stop. Um, we go.", "We stop. We go.")
        assertEnglish("We stop... Um, we go.", "We stop... We go.")
        assertEnglish("Um, ...we go.", "...We go.")
    }

    /** Only the end of a sentence, a new line or an opening passes the capital. */
    @Test
    fun testNoCapitalAfterASemicolonOrAColon() {
        assertEnglish("We can go; Um, we should hurry.", "We can go; we should hurry.")
        assertFrench("Il faut : Euh, du pain.", "Il faut : du pain.")
        assertEnglish("We can go (Um, we should hurry).", "We can go (we should hurry).")
        for (mark in listOf(".", "!", "?", "…")) {
            assertEnglish("We can go$mark Um, we should hurry.", "We can go$mark We should hurry.")
        }
        assertEnglish("We can go\nUm, we should hurry.", "We can go\nWe should hurry.")
        assertEnglish("She said “Um, we should hurry.”", "She said “We should hurry.”")
        assertEnglish("We can go. (Um, we should hurry.)", "We can go. (We should hurry.)")
    }

    // --- Nothing but sounds ---

    @Test
    fun testOnlySoundsBecomeEmpty() {
        for (text in listOf("Euh.", "euh", "Euh, hum...", " Hmm. ", "Euh ?")) assertFrench(text, "")
        for (text in listOf("Um.", "Uh, um...", "Hmm.", "hmm, mmm", "Mm.")) assertEnglish(text, "")
        assertFrench("", "")
    }

    // --- What stays ---

    @Test
    fun testWordsThatCarryMeaningStay() {
        for (word in listOf("ben", "bah", "hein", "bon", "voilà", "tu vois", "en fait")) {
            val text = "Alors, $word, on y va."
            assertFrench(text, text)
            assertFrench("Euh, $word, on y va.", "${word.replaceFirstChar { it.uppercase() }}, on y va.")
        }
        for (word in listOf("like", "you know", "well", "oh", "ah", "eh", "ha", "hum")) {
            val text = "So, $word, we go."
            assertEnglish(text, text)
        }
    }

    @Test
    fun testOnlyWholeWordsAreSounds() {
        for (text in listOf("Il est heureux, humain et humble.", "Le humus est humide.")) assertFrench(text, text)
        for (text in listOf("Uh-huh, the umbrella.", "Uh-oh, an error.", "The fridge makes a hum.", "HM Treasury, UM and MM.")) {
            assertEnglish(text, text)
        }
    }

    @Test
    fun testACompoundWithAUnicodeHyphenStays() {
        assertEnglish("Uh\u2010huh, I agree.", "Uh\u2010huh, I agree.")
    }

    @Test
    fun testACompoundWithANonBreakingHyphenStays() {
        assertEnglish("Uh\u2011huh, I agree.", "Uh\u2011huh, I agree.")
    }

    /** "mm" and "hm" are units too: they go only where a comma or a sentence sets them apart. */
    @Test
    fun testAUnitStays() {
        for (text in listOf(
            "A 5 mm screw.", "A 35mm film.", "It is 5 mm.", "Use a five mm screw.", "Five mm is enough.",
            "Use a hundred mm screw.", "Use a two point five mm screw.", "Use a two and a half mm spacer.",
            "A half mm spacer.", "The drawing is dimensioned in mm.", "Length (mm)", "Length (mm, cm)", "Units: mm.",
            "It moves at 3 mm/s.", "Speed in mm/s.", "It is five hm long.", "In cm, mm, km.", "In cm, mm or km.",
            "Use metric, mm preferably.", "Pick one. mm is the unit.", "mm is the unit.", "cm\nmm\nkm",
        )) {
            assertEnglish(text, text)
        }
        for (text in listOf("Une vis de 5 mm.", "Environ 3 hm.", "La largeur en mm.", "Trois hm de route.", "C'est à un hm.", "En hm.")) {
            assertFrench(text, text)
        }
        assertEnglish("Um, use a twenty five mm screw.", "Use a 25 mm screw.")
        assertEnglish("Um, mm is the unit.", "mm is the unit.")
        assertFrench("Deux virgule cinq mm, euh, de jeu.", "2,5 mm, de jeu.")
    }

    @Test
    fun testAShortSoundSetApartGoes() {
        for ((engine, expected) in listOf(
            "I want five, mm, maybe six." to "I want five, maybe six.", "Hm, we can go." to "We can go.",
            "We can go; hm, maybe not." to "We can go; maybe not.", "We can go. Mm. Maybe not." to "We can go. Maybe not.",
            "I'm, hm, tired." to "I'm, tired.", "We can go, hm." to "We can go.", "“Hm, yes”, she said." to "“Yes”, she said.",
        )) {
            assertEnglish(engine, expected)
        }
        assertFrench("Oui, hm, demain.", "Oui, demain.")
        // Left in on purpose: nothing tells it from the unit.
        assertEnglish("I would like mm a coffee.", "I would like mm a coffee.")
    }

    @Test
    fun testAQuotedSoundStays() {
        for (text in listOf("Il a dit « euh » deux fois.", "Il a dit (euh) deux fois.")) assertFrench(text, text)
        for (text in listOf("She said “um” twice.", "She said \"um\" twice.", "“Um,” she said.")) assertEnglish(text, text)
    }

    /** A colon or a semicolon may close the quoted sound, with the French spaces. */
    @Test
    fun testAQuotedSoundWithAColonStays() {
        for (text in listOf(
            "Il a tapé « euh : » dans le champ.", "Il a tapé «\u00A0euh\u00A0:\u00A0» dans le champ.",
            "Il a tapé «\u202Feuh\u202F;\u202F» dans le champ.", "Il a tapé \"euh:\" dans le champ.",
            "Il a tapé \"euh\u00A0:\" dans le champ.", "Il a tapé \"euh\u202F;\" dans le champ.",
        )) {
            assertFrench(text, text)
        }
        assertEnglish("He typed “um:” in the field.", "He typed “um:” in the field.")
    }

    /** Only its own pair of marks protects a sound. */
    @Test
    fun testASoundBeforeAQuoteIsNotQuoted() {
        assertEnglish("She said: um, “hello.”", "She said: “hello.”")
        assertEnglish("She said: um, \"hello.\"", "She said: \"hello.\"")
        assertFrench("Il a dit : euh, « oui ».", "Il a dit : « oui ».")
        assertEnglish("He said “hello” um “bye”.", "He said “hello” “bye”.")
    }

    /** Nothing to remove: every character comes back, doubled spaces included. */
    @Test
    fun testATextWithoutSoundsIsUnchanged() {
        val text = "  Bonjour ,  le le chat ,\n- un  "
        assertFrench(text, text)
    }

    /** "um" is a German and a Portuguese word. */
    @Test
    fun testAnotherLanguageIsUnchanged() {
        val german = "Wir treffen uns um neun."
        assertEquals(german, HesitationSounds.removed(german, "de"))
        assertEquals("Um café.", HesitationSounds.removed("Um café.", "pt"))
        // iOS passes nil for a language it could not name; here that is a code outside the two.
        assertEquals("euh", HesitationSounds.removed("euh", ""))
        assertEquals("Oui.", HesitationSounds.removed("Euh, oui.", "fr-FR"))
    }

    // --- The vocabulary ---

    /** The user's own spelling stays. */
    @Test
    fun testAVocabularyWordIsKept() {
        for ((engine, expected) in listOf(
            "Euh, le home app coûte euh dix euros." to "Le Hum coûte 10 euros.",
            "Euh, vingt-trois fois le home app, hum, dix euros." to "23 fois le Hum, 10 euros.",
        )) {
            assertEquals(expected, withVocabulary(engine, "Hum", "home app", "fr"))
        }
    }

    /** The protection covers the words the vocabulary wrote, not every word spelled the same. */
    @Test
    fun testOnlyTheMatchedVocabularyOccurrenceIsKept() {
        for ((engine, expected) in listOf(
            "I called you em labs, um, yesterday." to "I called um Labs, yesterday.",
            "Um, twenty three people called you em labs, um, yesterday." to
                "23 people called um Labs, yesterday.",
        )) {
            assertEquals(expected, withVocabulary(engine, "um Labs", "you em labs", "en"))
        }
    }

    /** A lowercase spelling the user saved gets no capital. */
    @Test
    fun testAVocabularyWordGetsNoCapital() {
        assertEquals("dictus marche.", withVocabulary("Euh, dictusse marche.", "dictus", "dictusse", "fr"))
    }

    // --- Android only ---

    /** Java's `\s` does not cover them, and `$` must not lose what follows them. */
    @Test
    fun `the French no-break spaces read as spaces`() {
        for (space in listOf("\u00A0", "\u202F")) {
            assertFrench("Tu viens${space}euh$space?", "Tu viens$space?")
            assertFrench("Oui,${space}hm,${space}demain.", "Oui,${space}demain.")
            assertFrench("Il dit «${space}Euh, oui$space».", "Il dit «${space}Oui$space».")
            assertFrench("C'est bon,${space}euh$space", "C'est bon")
            assertFrench("${space}Euh.$space", "")
        }
    }

    /** The ranges are UTF-16 offsets: accents of two units, emoji and flags must not shift them. */
    @Test
    fun `a vocabulary word after accents and emoji is still the one kept`() {
        for (before in listOf("é", "e\u0301", "😀", "👩‍👩‍👧", "🇫🇷")) {
            assertEquals(
                "Voilà $before Hum, oui.",
                withVocabulary("Voilà $before home app, hum, oui.", "Hum", "home app", "fr"),
            )
            assertEquals(
                "Le Hum$before, oui.",
                withVocabulary("Le home app, hum, oui.", "Hum$before", "home app", "fr"),
            )
        }
    }

    @Test
    fun `a Windows line break stays whole`() {
        assertEnglish("Milk, um\r\nbread", "Milk\r\nbread")
    }

    /**
     * Not the wished result but the iOS one: `$` also matches before a last line break, so the
     * full stop reads as part of the next word. To be fixed on iOS first.
     */
    @Test
    fun `no capital after a full stop and one line break, as iOS`() {
        assertEnglish("Done.\nUm, next.", "Done.\nnext.")
        assertEnglish("Done.\n\nUm, next.", "Done.\n\nNext.")
    }

    /** `SpokenPunctuation` runs right after: the cue a sound was next to must still convert. */
    @Test
    fun `spoken punctuation next to a sound still converts`() {
        fun chained(text: String, language: String) =
            SpokenPunctuation.apply(HesitationSounds.removed(text, language), language)

        for ((engine, expected) in listOf(
            "un petit euh virgule peut-être" to "un petit, peut-être",
            "un petit, euh, virgule, peut-être" to "un petit, peut-être",
            "C'est fini euh point" to "C'est fini.",
            "Je pars euh à la ligne tu restes" to "Je pars\nTu restes",
            "Tu viens euh point d'interrogation" to "Tu viens ?",
            "Tu viens euh ?" to "Tu viens ?",
            "Tu viens, euh?" to "Tu viens ?",
            "un euh point de vue" to "un point de vue",
        )) {
            assertEquals(expected, chained(engine, "fr"))
        }
        for ((engine, expected) in listOf(
            "Hello um, new line bye" to "Hello\nBye",
            "Um, new line hello" to "\nHello",
            "It works um period" to "It works.",
            "Are you sure uh question mark" to "Are you sure?",
        )) {
            assertEquals(expected, chained(engine, "en"))
        }
    }
}
