package dev.pivisolutions.dictus.core.numbers

import dev.pivisolutions.dictus.core.vocabulary.VocabularyEntry
import dev.pivisolutions.dictus.core.vocabulary.VocabularyReplacer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.Normalizer

/**
 * Spoken numbers written in digits (#574). Every sentence here is synthetic.
 *
 * Port of iOS `SpokenNumbersTests.swift`, same names, order and sentences, so the two files can be
 * compared line by line. Its tests of the transcript and of the language the pass reads are in
 * `DictationTranscriberTest`. What only Android has is under "Android only".
 */
class SpokenNumbersTest {

    private fun assertFrench(input: String, expected: String) =
        assertEquals(expected, SpokenNumbers.converted(input, "fr"))

    private fun assertEnglish(input: String, expected: String) =
        assertEquals(expected, SpokenNumbers.converted(input, "en"))

    // --- French, the diagnosis rows (Nemotron's outputs) ---

    @Test
    fun testFrenchDiagnosisRows() {
        assertFrench("J'ai compté mille soixante cinq personnes", "J'ai compté 1065 personnes") // f01
        assertFrench("Ça coûte vingt-trois euros", "Ça coûte 23 euros") // f02
        assertFrench("Rendez vous le sept décembre deux mille vingt-six", "Rendez vous le 7 décembre 2026") // f03
        assertFrench("Le taux est de trois virgule cinq pour cent", "Le taux est de 3,5 %") // f04
        assertFrench("J'ai deux ou trois choses à faire", "J'ai deux ou trois choses à faire") // f05
        assertFrench("Je vais voir un ami", "Je vais voir un ami") // f06
        assertFrench(
            "Mon numéro est le zéro six douze trente-quatre cinquante-six soixante-dix-huit",
            "Mon numéro est le 06 12 34 56 78") // f07
        assertFrench("On se retrouve à quatorze heures trente", "On se retrouve à 14 h 30") // f08
        assertFrench("J'ai ouvert trois P R ce matin", "J'ai ouvert 3 P R ce matin") // f09
        assertFrench("Mille excuses pour le retard", "Mille excuses pour le retard") // f10
        assertFrench(
            "Il est arrivé premier, elle est arrivée deuxième",
            "Il est arrivé premier, elle est arrivée deuxième") // f11
        assertFrench(
            "La réunion est le vingt-cinq novembre à neuf heures",
            "La réunion est le 25 novembre à 9 heures") // f12
        assertFrench("Mille soixante-cinq.", "1065.") // v01
        assertFrench(
            "Alors le total c'est mille soixante cinq. Voilà",
            "Alors le total c'est 1065. Voilà") // v03
        assertFrench(
            "Il me faut vingt-trois peut être vingt quatre exemplaires",
            "Il me faut 23 peut être 24 exemplaires") // v04
        assertFrench(
            "On a fait trois cent quarante deux ventes et quinze retours",
            "On a fait 342 ventes et 15 retours") // v06
    }

    @Test
    fun testFrenchParakeetOutputsAreLeftAlone() {
        for (text in listOf(
            "J'ai compté 1065 personnes.", "Ça coûte 23 euros.", "Rendez-vous le 7 décembre 2026.",
            "Le taux est de 3,5%.", "Mon numéro est le 06 12 34 56 78.", "On se retrouve à 14h30.",
            "J'ai ouvert 3 PR ce matin.", "La réunion est le 25 novembre à 9h.",
        )) {
            assertFrench(text, text)
        }
    }

    // --- French, false positives ---

    @Test
    fun testFrenchWordsThatStayWords() {
        assertFrench("J'ai deux ou trois choses à faire.", "J'ai deux ou trois choses à faire.")
        assertFrench("Mille excuses.", "Mille excuses.")
        assertFrench("Le premier ministre a parlé.", "Le premier ministre a parlé.")
        assertFrench("Je te l'ai dit cent fois.", "Je te l'ai dit cent fois.")
        assertFrench("Les quatre cents coups.", "Les quatre cents coups.")
        assertFrench("J'ai vu trente-six chandelles.", "J'ai vu trente-six chandelles.")
        assertFrench("En deux temps trois mouvements.", "En deux temps trois mouvements.")
        assertFrench("Il fait les cent pas.", "Il fait les cent pas.")
        assertFrench("Un quatre-quarts.", "Un quatre-quarts.")
        assertFrench("Il était sur son trente et un.", "Il était sur son trente et un.")
        assertFrench("Elle s'est mise sur son trente-et-un.", "Elle s'est mise sur son trente-et-un.")
        assertFrench("Ils sont sur leur trente et un ce soir.", "Ils sont sur leur trente et un ce soir.")
        assertFrench("Il y a plus de monde.", "Il y a plus de monde.")
        assertFrench("C'est le point important.", "C'est le point important.")
        assertFrench("Un deuxième essai, une quatrième fois.", "Un deuxième essai, une quatrième fois.")
        assertFrench("Pendant une heure, d'une minute à l'autre.", "Pendant une heure, d'une minute à l'autre.")
        assertFrench("Deux baguettes et trois comme ça.", "Deux baguettes et trois comme ça.")
        assertFrench("Dans deux minutes.", "Dans deux minutes.")
        assertFrench("Il a un an.", "Il a un an.")
        assertFrench("Un million de fois merci.", "Un million de fois merci.")
    }

    // --- French, numbers ---

    @Test
    fun testFrenchCardinals() {
        assertFrench("Elle a vingt et un ans", "Elle a 21 ans")
        assertFrench("vingt-quatre", "24")
        assertFrench("dix-sept, dix huit et dix-neuf", "17, 18 et 19")
        assertFrench("soixante et onze", "71")
        assertFrench("quatre-vingts", "80")
        assertFrench("quatre-vingt-dix-neuf", "99")
        assertFrench("quatre vingt onze", "91")
        assertFrench("deux cents", "200")
        assertFrench("deux mille cinq cents euros", "2500 euros")
        assertFrench("douze mille cinq cents", "12 500")
        assertFrench("trois millions", "3 millions")
        assertFrench("deux millions trois cent mille", "2 300 000")
        assertFrench("trois euros", "3 euros")
        assertFrench("cinq kilos", "5 kilos")
        assertFrench("quinze", "15")
        assertFrench("douze", "douze")
        assertFrench("cent pour cent", "100 %")
        assertFrench("trois pour cent", "3 %")
        assertFrench("Vingt-trois euros.", "23 euros.")
    }

    // --- After a numbering word (#1215) ---

    @Test
    fun testFrenchNumberAfterANumberingWord() {
        assertFrench("numéro cinq", "numéro 5")
        assertFrench("le numéro cinq cent dix", "le numéro 510")
        assertFrench("cinq cent dix euros", "510 euros")
        assertFrench("l'issue numéro cinq ?", "l'issue numéro 5 ?")
        assertFrench("Numéro cinq.", "Numéro 5.")
        assertFrench("le n° trois", "le n° 3")
        assertFrench("la PR douze", "la PR 12")
        assertFrench("l'issue sept", "l'issue 7")
        assertFrench("à la page trois", "à la page 3")
        assertFrench("le chapitre deux", "le chapitre 2")
        // Only the first number of the span: "page trois" is numbered, "quatre" is not.
        assertFrench("page trois quatre fois", "page 3 quatre fois")
    }

    @Test
    fun testFrenchNumberingWordKeepsTheGuards() {
        assertFrench("un numéro de téléphone", "un numéro de téléphone")
        assertFrench("Donne-moi ton numéro, deux minutes.", "Donne-moi ton numéro, deux minutes.")
        // The article and a scale word alone stay words, after a numbering word too.
        assertFrench("l'ennemi public numéro un", "l'ennemi public numéro un")
        assertFrench("page mille", "page mille")
        // An idiom stays an idiom.
        assertFrench("la page cent fois relue", "la page cent fois relue")
        // A comma or a full stop in between: the number is not the numbering word's.
        assertFrench("C'est la page. Trois amis", "C'est la page. Trois amis")
        assertFrench("le numéro, cinq", "le numéro, cinq")
        // A phone number keeps its own rule.
        assertFrench(
            "mon numéro zéro six douze trente-quatre cinquante-six soixante-dix-huit",
            "mon numéro 06 12 34 56 78")
    }

    @Test
    fun testFrenchDatesAndTimes() {
        assertFrench("le premier décembre", "le 1er décembre")
        assertFrench("le premier ministre", "le premier ministre")
        assertFrench("le trois mars", "le 3 mars")
        assertFrench("le trente et un décembre deux mille vingt-cinq", "le 31 décembre 2025")
        assertFrench("à neuf heures trente", "à 9 h 30")
        assertFrench("à quatorze heures cinq", "à 14 h 05")
        assertFrench("à une heure trente", "à 1 h 30")
        assertFrench("deux heures trente minutes", "2 heures 30 minutes")
        assertFrench("à quatorze heures", "à 14 heures")
        assertFrench("vers vingt heures", "vers 20 heures")
    }

    @Test
    fun testFrenchDecimals() {
        assertFrench("deux virgule cinq kilos", "2,5 kilos")
        assertFrench("zéro virgule zéro cinq pour cent", "0,05 %")
        // A lone "virgule" is the user's spoken comma, left for the polish.
        assertFrench("j'en ai deux virgule trois aussi", "j'en ai deux virgule trois aussi")
    }

    /**
     * A scale word closes a decimal amount, it is never a fractional digit (#1328 review:
     * "two point five million dollars" was written "2.5000000 dollars").
     */
    @Test
    fun testDecimalsBeforeAScaleKeepTheScaleWord() {
        assertEnglish("It costs two point five million dollars.", "It costs 2.5 million dollars.")
        assertEnglish("two point five million people", "2.5 million people")
        assertEnglish("one point two five billion", "1.25 billion")
        assertEnglish("It costs two point five dollars.", "It costs 2.5 dollars.")
        assertFrench("Ça coûte deux virgule cinq millions d'euros.", "Ça coûte 2,5 millions d'euros.")
        assertFrench("deux virgule cinq milliards", "2,5 milliards")
        assertFrench("deux virgule cinq kilos", "2,5 kilos")
    }

    /**
     * « virgule » before digits and a scale word is a decimal, whatever follows. The second
     * sentence can be meant as « Ils étaient deux, cinq millions de personnes… », and loses
     * its spoken comma. Accepted on purpose (PR #1328, 2026-12-21): « deux virgule cinq
     * millions » means 2,5 millions in the vast majority of dictations, the sentence is a
     * run-on that needs a full stop anyway, and « de personnes » follows a real amount just as
     * well, so nothing here tells the two apart.
     */
    @Test
    fun testAScaledVirguleIsAlwaysADecimal() {
        assertFrench("deux virgule cinq millions d'euros", "2,5 millions d'euros")
        assertFrench("Ils étaient deux virgule cinq millions de personnes les regardaient.",
                     "Ils étaient 2,5 millions de personnes les regardaient.")
    }

    /**
     * A scale anywhere but at the very end, or a hundred in the decimal part: the whole
     * expression stays in words. "two point five million five hundred dollars" was written
     * "2.5000500 dollars" (#1328 review).
     */
    @Test
    fun testAnUnclearScaledDecimalStaysInWords() {
        for (text in listOf(
            "It costs two point five million five hundred dollars.",
            "two point five million five hundred percent",
            "two point five million two thousand",
            "two thousand point five million dollars",
            "two point five hundred dollars",
        )) {
            assertEnglish(text, text)
        }
        for (text in listOf(
            "Ça coûte deux virgule cinq millions cinq cents euros.",
            "deux virgule cinq millions deux cent mille euros",
            "deux virgule cinq millions cinq cents pour cent",
            "deux mille virgule cinq millions d'euros",
            "deux virgule cinq cents euros",
        )) {
            assertFrench(text, text)
        }
        // "and" opens a second number, as it does after a whole one: both are as spoken.
        assertEnglish("two point five million and five hundred dollars", "2.5 million and 500 dollars")
        // The whole part may hold hundreds, and thousands when no scale closes the number.
        assertEnglish("two hundred point five million dollars", "200.5 million dollars")
        assertFrench("deux mille virgule cinq kilos", "2000,5 kilos")
        assertEnglish("two point five hundred thousand dollars", "two point five hundred thousand dollars")
        assertEnglish("two point million dollars", "two point million dollars")
        assertFrench("deux virgule cinq millions pour cent", "deux virgule cinq millions pour cent")
    }

    @Test
    fun testFrenchPhoneNumbers() {
        assertFrench("zéro six douze trente-quatre cinquante-six soixante-dix-huit", "06 12 34 56 78")
        assertFrench("zéro un quarante-deux zéro cinq dix", "01 42 05 10")
        assertFrench("zéro six, douze", "zéro six, douze")
    }

    // --- English, the diagnosis rows (Nemotron's outputs, and Parakeet's gaps) ---

    @Test
    fun testEnglishDiagnosisRows() {
        assertEnglish("We counted one thousand sixty five people", "We counted 1065 people") // e01
        assertEnglish("It costs twenty three dollars", "It costs 23 dollars") // e02
        assertEnglish("See you on December seven twenty twenty six", "See you on December 7, 2026") // e03
        assertEnglish("The rate is three point five percent", "The rate is 3.5%") // e04
        assertEnglish("I have two or three things to do", "I have two or three things to do") // e05
        assertEnglish("Meeting one friend", "Meeting one friend") // e06
        assertEnglish(
            "My number is five five five one two three four five six seven.",
            "My number is 555 123 4567.") // e07
        assertEnglish("Let's meet a two thirty PM", "Let's meet a 2:30 PM") // e08
        assertEnglish("She finished first and he came second", "She finished first and he came second") // e09
        assertEnglish("I opened three PRs this morning", "I opened 3 PRs this morning") // e10
    }

    @Test
    fun testEnglishWordsThatStayWords() {
        assertEnglish("I'm meeting one friend.", "I'm meeting one friend.")
        assertEnglish("A hundred people came.", "A hundred people came.")
        assertEnglish("First of all, thanks.", "First of all, thanks.")
        assertEnglish("Meet me at the station.", "Meet me at the station.")
        assertEnglish("It's open twenty four seven.", "It's open twenty four seven.")
        assertEnglish("I need forty winks.", "I need forty winks.")
        assertEnglish("Three thirty-page reports.", "Three 30-page reports.")
        assertEnglish("You may two-step.", "You may two-step.")
        assertEnglish("one, two, three, go", "one, two, three, go")
    }

    @Test
    fun testEnglishNumbersDatesAndTimes() {
        assertEnglish("one hundred and five", "105")
        assertEnglish("twelve thousand five hundred", "12,500")
        assertEnglish("twenty-one years old", "21 years old")
        assertEnglish("five percent", "5%")
        assertEnglish("move it to three thirty in the afternoon", "move it to 3:30 in the afternoon")
        assertEnglish("three thirty", "three 30")
        assertEnglish("move it at three thirty", "move it at 3:30")
        assertEnglish("by ten fifteen a.m.", "by 10:15 a.m.")
        assertEnglish("March seventh", "March 7")
        assertEnglish("on May twenty-first", "on May 21")
        assertEnglish("December seven two thousand twenty six", "December 7, 2026")
        assertEnglish("back in nineteen eighty four", "back in 1984")
        assertEnglish("two dollars", "2 dollars")
    }

    @Test
    fun testEnglishNumberAfterANumberingWord() {
        assertEnglish("number five", "number 5")
        assertEnglish("see issue five?", "see issue 5?")
        assertEnglish("on page three", "on page 3")
        assertEnglish("chapter two", "chapter 2")
        assertEnglish("number five hundred ten", "number 510")
        assertEnglish("my phone number is private", "my phone number is private")
        assertEnglish("public enemy number one", "public enemy number one")
        assertEnglish("a number of things", "a number of things")
    }

    // --- Number words next to digits (#1221) ---

    @Test
    fun testFrenchNumberWordsTouchingDigitsStayAsWritten() {
        assertFrench("5 cent 6 euros", "5 cent 6 euros")
        assertFrench("numéro 5 cent six", "numéro 5 cent six")
        assertFrench("cinq cent 10 euros", "cinq cent 10 euros")
        assertFrench("5cent", "5cent")
        assertFrench("2 millions", "2 millions")
        assertFrench("2 millions cinq cent mille", "2 millions cinq cent mille")
        assertFrench("3 mille", "3 mille")
        assertFrench("3 mille cinq cents", "3 mille cinq cents")
        assertFrench("à quatorze heures vingt 5", "à 14 heures vingt 5")
    }

    @Test
    fun testEnglishNumberWordsTouchingDigitsStayAsWritten() {
        assertEnglish("5 hundred", "5 hundred")
        assertEnglish("5 hundred twenty dollars", "5 hundred twenty dollars")
        assertEnglish("3 thousand five hundred", "3 thousand five hundred")
        assertEnglish("two hundred 50", "two hundred 50")
        assertEnglish("2 million", "2 million")
        assertEnglish("December twenty 5", "December twenty 5")
        assertEnglish("December seven twenty twenty 6", "December 7 twenty twenty 6")
    }

    @Test
    fun testDigitsAfterANumberJoinerStayWithTheNumber() {
        assertEnglish("one hundred and 5 euros", "one hundred and 5 euros")
        assertFrench("vingt et 1 euros", "vingt et 1 euros")
        assertFrench("soixante-et-11 euros", "soixante-et-11 euros")
        assertEnglish("twenty and 5 euros", "20 and 5 euros")
        assertEnglish("one hundred and 200 euros", "100 and 200 euros")
        assertFrench("vingt et 30 euros", "20 et 30 euros")
        assertFrench("quatre-vingt et 1 euros", "80 et 1 euros")
        assertFrench("vingt, et 1 euros", "20, et 1 euros")
        assertEnglish("one hundred and, 5 euros", "100 and, 5 euros")
    }

    /** Digits nearby that are not part of the same number change nothing. */
    @Test
    fun testFrenchDigitsThatDoNotTouchTheSpan() {
        assertFrench("le quinze mars 2026", "le 15 mars 2026")
        assertFrench("le 15 mars deux mille vingt-six", "le 15 mars 2026")
        assertFrench("à quatorze heures 30", "à 14 heures 30")
        assertFrench("à 14 heures trente", "à 14 heures 30")
        assertFrench("3 virgule cinq pour cent", "3 virgule 5 %")
        assertFrench("le 4 à vingt pour cent", "le 4 à 20 %")
        assertFrench("J'en ai 5. Vingt-trois euros", "J'en ai 5. 23 euros")
        assertFrench("j'en ai 5, vingt-trois euros", "j'en ai 5, 23 euros")
        assertFrench("j'en ai 5\nvingt-trois euros", "j'en ai 5\n23 euros")
        assertFrench("vingt-trois, 5 euros", "23, 5 euros")
        assertFrench("5 euros vingt", "5 euros 20")
        assertFrench(
            "le 7, zéro six douze trente-quatre cinquante-six soixante-dix-huit",
            "le 7, 06 12 34 56 78")
    }

    @Test
    fun testEnglishDigitsThatDoNotTouchTheSpan() {
        // The one exception: an English day touches its digit year.
        assertEnglish("December seven 2026", "December 7 2026")
        assertEnglish("March seventh 2026", "March 7 2026")
        assertEnglish("the 15 March two thousand twenty six", "the 15 March 2026")
        assertEnglish("3 point five percent", "3 point 5%")
        assertEnglish("on the 4 at two thirty", "on the 4 at 2:30")
        assertEnglish("It was 5. Twenty three dollars", "It was 5. 23 dollars")
        assertEnglish("I have 5, twenty three dollars", "I have 5, 23 dollars")
        assertEnglish(
            "in 2026, five five five one two three four five six seven",
            "in 2026, 555 123 4567")
    }

    /**
     * The price of the rule: a whole number in words right after or before another one in
     * digits used to convert, and now stays in words.
     */
    @Test
    fun testCompleteNumberNextToDigitsStaysInWords() {
        assertFrench("en 2026 vingt personnes", "en 2026 vingt personnes")
        assertFrench(
            "06 quinze trente-quatre cinquante-six soixante-dix-huit",
            "06 quinze trente-quatre cinquante-six soixante-dix-huit")
        assertEnglish("December 7 twenty twenty six", "December 7 twenty twenty six")
    }

    /**
     * Accepted on #1221: these two converted before the rule ("06 15 34 56", "en 2026 20
     * personnes"). Leaving a whole number in words is chosen over inventing one, since the
     * pass cannot tell it from the rest of a number the engine wrote half in digits.
     */
    @Test
    fun testAcceptedTradeOffWholeNumberBesideDigitsIsNotConverted() {
        assertFrench("06 quinze trente-quatre cinquante-six", "06 quinze trente-quatre cinquante-six")
        assertFrench("en 2026 vingt personnes", "en 2026 vingt personnes")
    }

    @Test
    fun testPercentAfterDigitsStaysAsWritten() {
        assertFrench("5 pour cent", "5 pour cent")
        assertFrench("3,5 pour cent", "3,5 pour cent")
        assertFrench("5 pour cent de plus", "5 pour cent de plus")
        assertFrench("100 pour cent", "100 pour cent")
        assertFrench("5 pour cent vingt", "5 pour 120")
        assertEnglish("5 percent", "5 percent")
        assertEnglish("3.5 per cent", "3.5 per cent")
    }

    /** What follows a kept span stays with it: its decimal, its percent (#1307 review). */
    @Test
    fun testKeptSpanKeepsItsDecimalAndPercent() {
        assertFrench("12 trois virgule cinq pour cent", "12 trois virgule cinq pour cent")
        assertFrench("12 trois pour cent", "12 trois pour cent")
        assertFrench("12 trois virgule cinq kilos", "12 trois virgule cinq kilos")
        assertEnglish("12 three point five percent", "12 three point five percent")
        assertFrench("5 cent six virgule 5 pour cent", "5 cent six virgule 5 pour cent")
        assertFrench("5 cent 6 pour cent", "5 cent 6 pour cent")
        assertFrench("vingt et 1 pour cent", "vingt et 1 pour cent")
    }

    /**
     * A "virgule" with no unit or percent after it is the spoken comma: what follows it is a
     * number of its own (#1307 review).
     */
    @Test
    fun testKeptSpanStopsAtASpokenComma() {
        assertFrench("5 cent six virgule vingt et trente euros", "5 cent six virgule 20 et 30 euros")
        assertFrench(
            "le dernier numéro est 5 cent six virgule vingt personnes ont répondu",
            "le dernier numéro est 5 cent six virgule 20 personnes ont répondu")
    }

    /** An English day of any shape keeps the rule: digits after it are its year or nothing. */
    @Test
    fun testEnglishOrdinalDayTouchingDigitsStaysAsWritten() {
        assertEnglish("December seventh 5", "December seventh 5")
        assertEnglish("December twenty first 5", "December twenty first 5")
        assertEnglish("December seventh 2026", "December 7 2026")
    }

    // --- Shape of the call ---

    @Test
    fun testOtherLanguagesAreUntouched() {
        assertEquals("vingt-trois euros", SpokenNumbers.converted("vingt-trois euros", "de"))
        assertEquals("vingt-trois euros", SpokenNumbers.converted("vingt-trois euros", null))
        assertEquals("23 euros", SpokenNumbers.converted("vingt-trois euros", "fr-FR"))
    }

    @Test
    fun testEverySeparatorIsKept() {
        assertFrench("  Bonjour,\nvingt-trois euros !  ", "  Bonjour,\n23 euros !  ")
        assertFrench("", "")
    }

    /** Outside the idiom, « trente et un » is a number like any other. */
    @Test
    fun testThirtyOneOutsideTheIdiomIsConverted() {
        assertFrench("Il a trente et un ans.", "Il a 31 ans.")
        assertFrench("J'ai compté trente et un sons différents.", "J'ai compté 31 sons différents.")
        // The idiom is one phrase, opened by « sur » (#1328 review).
        assertFrench("Ils montent le son. Trente et un euros suffiront.", "Ils montent le son. 31 euros suffiront.")
        assertFrench("Il compte sur son. Trente et un euros.", "Il compte sur son. 31 euros.")
        assertFrench("Ils ont eu leur trente et un euros.", "Ils ont eu leur 31 euros.")
        // The idiom covers its own words only: a larger number starting there converts.
        assertFrench("Il compte sur son trente et un mille euros.", "Il compte sur son 31 000 euros.")
        assertFrench("Il a gagné son trente et un mille euros.", "Il a gagné son 31 000 euros.")
        assertFrench("Ils ont touché leur trente et un millions.", "Ils ont touché leur 31 millions.")
    }

    // --- What the vocabulary wrote ---

    private fun entry(term: String, vararg variants: String): VocabularyEntry =
        requireNotNull(VocabularyEntry.create(term, variants.toList()))

    private fun afterVocabulary(engine: String, vararg entries: VocabularyEntry): String {
        val vocabulary = VocabularyReplacer.outcome(engine, entries.toList())
        return SpokenNumbers.converted(vocabulary.text, "fr", vocabulary.writtenRanges)
    }

    /**
     * The review's case on iOS #1328: the spelling the user saved stays, the amount beside it
     * converts.
     */
    @Test
    fun testAVocabularySpellingIsNotConverted() {
        val studio = entry("Studio Vingt-Trois", "studio vin trois", "studio vingt-trois")
        assertEquals("Le Studio Vingt-Trois coûte 23 euros.", afterVocabulary("Le studio vin trois coûte vingt-trois euros.", studio))
        // Accents before the term move nothing.
        assertEquals(
            "Été à 32 degrés au Studio Vingt-Trois, à côté.",
            afterVocabulary("Été à trente-deux degrés au studio vin trois, à côté.", studio),
        )
        // The engine already wrote it as saved: nothing changes, and it still stays.
        assertEquals("Studio Vingt-Trois, 23 euros.", afterVocabulary("Studio Vingt-Trois, vingt-trois euros.", studio))
        // A number touching the spelling is its own number.
        assertEquals("Studio Vingt-Trois 500 euros", afterVocabulary("studio vin trois cinq cents euros", studio))
        // Without the entry, the same words are a number.
        assertEquals("Studio 23.", afterVocabulary("Studio vingt-trois."))
    }

    /**
     * The engine's é and the saved e + accent look the same with different lengths: the protected
     * ranges must measure the text they come with.
     */
    @Test
    fun testAVocabularySpellingWithDecomposedAccentsProtectsOnlyItself() {
        val cafe = entry("Cafe\u0301 Re\u0301tro", "caf\u00E9 r\u00E9tro")
        // Swift compares the two spellings of é as equal, Kotlin does not.
        fun composed(text: String) = Normalizer.normalize(text, Normalizer.Form.NFC)
        assertEquals("Caf\u00E9 R\u00E9tro 15 euros", composed(afterVocabulary("Caf\u00E9 R\u00E9tro quinze euros", cafe)))
        assertEquals("Caf\u00E9 R\u00E9tro 15 euros", composed(afterVocabulary("caf\u00E9 r\u00E9tro quinze euros", cafe)))
    }

    /** A spelling written by one scan is carried through the later scans chained rules need. */
    @Test
    fun testAVocabularySpellingSurvivesALaterScan() {
        val entries = arrayOf(entry("Vingt-Trois", "vin trois"), entry("Foo", "fuu"), entry("Baz", "foo bar"))
        assertEquals(
            "Baz au Vingt-Trois pour 23 euros",
            afterVocabulary("fuu bar au vin trois pour vingt-trois euros", *entries),
        )
    }

    /** A unit the vocabulary wrote still tells the pass that the number before it counts. */
    @Test
    fun testAVocabularyUnitStillTriggersTheNumberBeforeIt() {
        assertEquals("5 Kilos", afterVocabulary("cinq kilo s", entry("Kilos", "kilo s")))
    }

    // --- Android only ---

    @Test
    fun `an accent written as a separate character reads the same, as in Swift`() {
        assertFrench("ze\u0301ro virgule cinq kilos", "0,5 kilos")
        assertFrench("le sept de\u0301cembre", "le 7 de\u0301cembre")
    }

    /** iOS writes "20-first" and « 20-deuxième » here. */
    @Test
    fun `a compound ordinal stays in words`() {
        for (text in listOf(
            "She finished twenty-first.", "She finished twenty first.", "the thirty-fifth floor", "her twenty-second birthday",
            "the one hundred twenty-first day", "the one hundred and first time", "the two hundred fiftieth", "the fifteen hundredth",
            "the twenty thousandth visitor", "the twenty-first of May",
        )) {
            assertEnglish(text, text)
        }
        for (text in listOf(
            "la vingt-deuxième fois", "la vingt deuxième fois", "la vingt-et-unième fois", "la vingt et unième fois",
            "la trente-sixième fois", "la cent-cinquantième fois", "la deux cent cinquantième fois", "la soixante et onzième",
            "la soixante-dix-septième", "la quatre-vingt-dixième", "la cent vingt-cinquième", "le deux millième client",
            "le vingt millième client", "les vingt-cinquièmes rencontres", "la vingt-deuxie\u0300me fois",
        )) {
            assertFrench(text, text)
        }
        // The numbers around it convert.
        assertEnglish("twenty-three people, the twenty-first of fifteen", "23 people, the twenty-first of 15")
        assertFrench("vingt-trois euros la vingt-deuxième fois", "23 euros la vingt-deuxième fois")
    }

    /** Beside a number, these words are not the end of an ordinal: the same results as iOS. */
    @Test
    fun `a number before another ordinal still converts`() {
        assertFrench("les vingt premiers clients", "les 20 premiers clients")
        assertFrench("vingt centièmes de seconde", "20 centièmes de seconde")
        assertEnglish("twenty seconds", "20 seconds")
        assertEnglish("a twenty second break", "a 20 second break")
        assertEnglish("fifteen first prizes", "15 first prizes")
        assertEnglish("May twenty-first", "May 21")
        assertEnglish("May twenty second", "May 22")
        assertEnglish("May twenty-first twenty twenty-six", "May 21, 2026")
    }

    /** iOS `testANumberBeforeAHyphenatedOrdinalStillConverts`: "first-class" is one word, it ends no ordinal. */
    @Test
    fun `a number before an ordinal tied to the next word converts`() {
        assertAllEnglish(
            "We bought twenty first-class tickets." to "We bought 20 first-class tickets.",
            "twenty third-party apps" to "20 third-party apps",
            "one hundred first-class tickets" to "100 first-class tickets",
            "the first twenty third-graders" to "the first 20 third-graders",
            // The ordinal is the number's own when a hyphen ties it to the number.
            "twenty-first-century art" to "twenty-first-century art",
            "twenty-first" to "twenty-first",
            "twenty first" to "twenty first",
            // Without the hyphen, nothing tells "first class" from "twenty first".
            "twenty first class tickets" to "twenty first class tickets",
        )
        for (text in listOf("vingt-deuxième", "vingt deuxième")) assertFrench(text, text)
    }

    /** iOS `testMayOneIsAQuestionOnlyAtTheStartOfASentence`: inside a sentence the verb is written "may". */
    @Test
    fun `May one is a question only at the start of a sentence`() {
        val questions = listOf(
            "May one ask a question?", "May one ask why?", "May one of us leave?", "Thanks. May one ask why?",
            "Thanks! May one ask why?", "Really? May one ask why?", "Well… May one ask why?", "Thanks.\nMay one ask why?",
            "Thanks\nMay one ask why?", "\"May one ask why?\"", "“May one ask why?”", "Thanks. \"May one ask why?\"",
            "Thanks. “May one ask why?”", "\"Thanks.\" May one ask why?", "(May one ask why?)", "Thanks. (May one ask why?)",
            "why may one ask?",
        )
        assertAllEnglish(*questions.map { it to it }.toTypedArray())
    }

    /** iOS `testMayOneIsADateEverywhereElse`. */
    @Test
    fun `May one is a date everywhere else`() {
        assertAllEnglish(
            "on May one" to "on May 1",
            "It starts on May one at noon." to "It starts on May 1 at noon.",
            "from April two to May one" to "from April 2 to May 1",
            "The meeting is scheduled for May one." to "The meeting is scheduled for May 1.",
            "for May one" to "for May 1",
            "Through May one" to "Through May 1",
            "throughout May one" to "throughout May 1",
            "as of May one" to "as of May 1",
            "the week of May one" to "the week of May 1",
            "between May one and May five" to "between May 1 and May 5",
            "starting May one" to "starting May 1",
            "during May one" to "during May 1",
            "Monday, May one" to "Monday, May 1",
            "The deadline is May one." to "The deadline is May 1.",
            "at nine a.m., May one at the office" to "at nine a.m., May 1 at the office",
            // Accepted: after a colon or a comma.
            "He said: May one ask why?" to "He said: May 1 ask why?",
            // At the start, what follows says it: a year, a range, a verb, or nothing tied to it.
            "May one twenty twenty-six" to "May 1, 2026",
            "May one two thousand twenty-six" to "May 1, 2026",
            "May one 2026" to "May 1 2026",
            "May one, 2026" to "May 1, 2026",
            "May one to May five" to "May 1 to May 5",
            "May one through May five" to "May 1 through May 5",
            "May one until May five" to "May 1 until May 5",
            "May one till May five" to "May 1 till May 5",
            "May one and May five" to "May 1 and May 5",
            "May one is a holiday." to "May 1 is a holiday.",
            "May one was a holiday." to "May 1 was a holiday.",
            "May one will be a holiday." to "May 1 will be a holiday.",
            "May one." to "May 1.",
            "June one is a holiday" to "June 1 is a holiday",
        )
    }

    /** Written like this on purpose, the same as iOS. */
    @Test
    fun `the accepted limits around ordinals and May one`() {
        assertAllEnglish(
            "a thirty-second video" to "a thirty-second video",
            "May one at noon works for me." to "May one at noon works for me.",
            "one hundred second" to "100 second",
            // A comma starts no sentence, so these two questions read as dates.
            "So, May one ask why?" to "So, May 1 ask why?",
            "He asked, \"May one ask why?\"" to "He asked, \"May 1 ask why?\"",
        )
        assertFrench("les vingt et unièmes éditions", "les 20 et unièmes éditions")
    }

    /** Every pair at once, so a failure shows all the sentences it concerns. */
    private fun assertAllEnglish(vararg rows: Pair<String, String>) = assertEquals(
        rows.joinToString("\n") { (said, written) -> "$said -> $written" },
        rows.joinToString("\n") { (said, _) -> "$said -> ${SpokenNumbers.converted(said, "en")}" },
    )

    /** "May" opens a question as often as it names the month. */
    @Test
    fun `one after May is a day only with a sign of a date`() {
        for (text in listOf("May one ask a question?", "May one of us leave?")) {
            assertEnglish(text, text)
        }
        // Dates since "May" has to start the sentence, with a word right after "one", as on iOS.
        assertEnglish("And May one ask why?", "And May 1 ask why?")
        assertEnglish("May one, then, go?", "May 1, then, go?")
        assertEnglish("on May one", "on May 1")
        assertEnglish("It starts on May one at noon.", "It starts on May 1 at noon.")
        assertEnglish("from April two to May one", "from April 2 to May 1")
        assertEnglish("May one twenty twenty-six", "May 1, 2026")
        assertEnglish("May one two thousand twenty-six", "May 1, 2026")
        assertEnglish("May one 2026", "May 1 2026")
        // The other days and the other months are as before.
        assertEnglish("May two", "May 2")
        assertEnglish("May first", "May 1")
        assertEnglish("June one", "June 1")
    }

    /** iOS writes « des 1 millions de personnes ». */
    @Test
    fun `a plural scale word alone stays in words`() {
        for (text in listOf("des millions de personnes", "des milliards d'euros", "il y a des millions d'étoiles", "quelques milliards")) {
            assertFrench(text, text)
        }
    }

    /** iOS writes "2020-dollar bills". */
    @Test
    fun `a number that a hyphen ties to the next word is not the end of a year`() {
        assertEnglish("I have twenty twenty-dollar bills.", "I have 20 20-dollar bills.")
        assertEnglish("nineteen fifteen-minute calls", "19 15-minute calls")
    }

    /** iOS writes "3:30-page reports". */
    @Test
    fun `a number that a hyphen ties to the next word is not the minutes of a time`() {
        assertEnglish("Extract data from three thirty-page reports.", "Extract data from three 30-page reports.")
        assertEnglish("at two fifteen-minute calls", "at two 15-minute calls")
    }

    /** iOS writes « 90 et un euros ». */
    @Test
    fun `the regional tens take « et un » too`() {
        assertFrench("nonante et un euros", "91 euros")
        assertFrench("septante et un euros", "71 euros")
        assertFrench("huitante et un euros", "81 euros")
        assertFrench("octante et un euros", "81 euros")
        assertFrench("nonante et une personnes", "91 personnes")
        assertFrench("nonante-et-un euros", "91 euros")
        assertFrench("cent nonante et un euros", "191 euros")
        // The engine wrote the end in digits: kept as written, as « vingt et 1 ».
        for (tens in listOf("septante", "huitante", "octante", "nonante")) assertFrench("$tens et 1 euros", "$tens et 1 euros")
    }

    /** What the four rules above leave alone: the same results as iOS, ordinals aside. */
    @Test
    fun `scales, years, times and tens around those rules are as before`() {
        assertFrench("trois millions", "3 millions")
        assertFrench("trois millions de personnes", "3 millions de personnes")
        assertFrench("deux milliards d'euros", "2 milliards d'euros")
        assertFrench("2,5 millions", "2,5 millions")
        assertFrench("deux virgule cinq millions de personnes", "2,5 millions de personnes")
        assertEnglish("back in nineteen eighty-four", "back in 1984")
        assertEnglish("in twenty twenty-six, then", "in 2026, then")
        assertEnglish("May twenty-first twenty twenty-six", "May 21, 2026")
        assertEnglish("from three thirty", "from 3:30")
        assertEnglish("at two thirty-five", "at 2:35")
        assertEnglish("Three thirty-page reports", "Three 30-page reports")
        assertFrench("quatre-vingt et un euros", "80 et un euros")
        assertFrench("la nonante et unième fois", "la nonante et unième fois")
    }

    @Test
    fun `the largest amounts keep their value`() {
        assertFrench("neuf cent quatre-vingt-dix-neuf milliards", "999 milliards")
        assertFrench("trois milliards deux cents", "3 000 000 200")
        assertEnglish("nine hundred billion and two million", "900 billion and 2 million")
    }

    @Test
    fun `the outcome says where the vocabulary's words and the numbers are`() {
        val text = "vingt-trois fois Studio Vingt et douze mille cinq cents euros"
        val protected = text.indexOf("Studio") until text.indexOf(" et")
        val outcome = SpokenNumbers.outcome(text, "fr", listOf(protected))

        assertEquals("23 fois Studio Vingt et 12 500 euros", outcome.text)
        assertEquals("Studio Vingt", outcome.text.substring(outcome.protected.single()))
        assertEquals(listOf("23", "12 500"), outcome.written.map { outcome.text.substring(it.range) })
        assertEquals(listOf("vingt-trois", "douze"), outcome.written.map { it.firstWord })
        assertEquals(listOf("vingt-trois", "cents"), outcome.written.map { it.lastWord })
        // Another language: the ranges come back as they were.
        assertEquals(SpokenNumbers.Outcome(text, listOf(protected)), SpokenNumbers.outcome(text, "es", listOf(protected)))
    }

    /**
     * On 20,000 generated texts: no exception, and every word that is not part of a number comes
     * back in the same order, the vocabulary's word included.
     */
    @Test
    fun `nothing but numbers ever changes`() {
        var state = 574uL
        fun pick(choices: List<String>): String {
            state = state * 6_364_136_223_846_793_005uL + 1_442_695_040_888_963_407uL
            return choices[((state shr 33) % choices.size.toULong()).toInt()]
        }
        val gaps = listOf(" ", " ", " ", " ", " ", "-", ", ", ". ", "\n", "", "\u00A0", " 😀 ")
        var changed = 0
        for ((language, numbers) in listOf(
            "fr" to listOf(
                "zéro", "un", "deux", "quatre", "sept", "dix", "onze", "quinze", "vingt", "soixante", "quatre-vingts",
                "cent", "cents", "mille", "million", "milliards", "et", "virgule", "heures", "pour", "5", "2026", "premier",
            ),
            "en" to listOf(
                "zero", "one", "two", "five", "seven", "ten", "nineteen", "twenty", "thirty", "hundred", "thousand",
                "million", "billion", "and", "point", "percent", "first", "seventh", "at", "pm", "5", "2026",
            ),
        )) {
            val others = listOf("Alice", "PR", "décembre", "December", "euros", "Kilos")
            repeat(10_000) {
                val before = (0 until 5).joinToString("") { pick(numbers + numbers + others) + pick(gaps) }
                val after = (0 until 5).joinToString("") { pick(gaps) + pick(numbers + numbers + others) }
                val text = before + "Vingt" + after
                val outcome = SpokenNumbers.outcome(text, language, listOf(before.length until before.length + 5))
                if (outcome.text != text) changed++
                assertEquals(text, "Vingt", outcome.text.substring(outcome.protected.single()))
                fun kept(value: String) = Regex(others.joinToString("|")).findAll(value).map { it.value }.toList()
                assertEquals("$text → ${outcome.text}", kept(text), kept(outcome.text))
                outcome.written.forEach { assertTrue(text, outcome.text.substring(it.range).any(Char::isDigit)) }
            }
        }
        assertTrue("$changed texts changed", changed > 5_000)
    }
}
