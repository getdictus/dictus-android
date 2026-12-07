package dev.pivisolutions.dictus.ime.bilingual

import dev.pivisolutions.dictus.ime.suggestion.CorrectionProposal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private val french = ShippedDictionaries.french
private val english = ShippedDictionaries.english

private fun fix(word: String) = CorrectionProposal.Autocorrect(word, emptyList())

private val BilingualCheck.Decision.written: String?
    get() = (proposal as? CorrectionProposal.Autocorrect)?.correction

/** One decision with fixed proposals from each language's engine: iOS `decide(own:theirs:)` in the tests. */
private fun decide(
    word: String,
    before: String = "",
    active: LanguageEvidenceSource = french,
    other: LanguageEvidenceSource? = english,
    own: CorrectionProposal? = null,
    theirs: CorrectionProposal? = null,
) = BilingualCheck.decide(word, before, active, other, own = { own }, theirs = { theirs })

/** What each language's engine proposes for a word, as tables, and what was asked of it. iOS `Engines`. */
private class Engines {
    val ownFixes = mutableMapOf<String, String>()
    val theirFixes = mutableMapOf<String, String>()
    var otherWasAsked = false
        private set
    var ownSawOtherKnows: Boolean? = null
        private set

    fun decide(
        word: String,
        before: String = "",
        active: StubEvidence = french,
        other: StubEvidence? = english,
    ): BilingualCheck.Decision = BilingualCheck.decide(
        word, before, active, other,
        own = { knows ->
            ownSawOtherKnows = knows
            ownFixes[word]?.let(::fix)
        },
        theirs = {
            otherWasAsked = true
            theirFixes[word]?.let(::fix)
        },
    )
}

/** iOS `BilingualCheckTests` (dictus-ios #1020, #1116). */
class BilingualCheckTest {

    @Test
    fun `a word the other language likes better stays as typed`() {
        val engines = Engines().apply { ownFixes["call"] = "camp" }
        val decision = engines.decide("call")
        assertNull(decision.proposal)
        assertEquals(BilingualCheck.Rule.KEPT_FOR_OTHER, decision.rule)
    }

    /** Where Hex's rule ("the other language knows it, so it stays") loses the accents. */
    @Test
    fun `an accent the active language puts back is kept`() {
        val engines = Engines().apply { ownFixes["telephone"] = "téléphone" }
        val decision = engines.decide("telephone")
        assertEquals("téléphone", decision.written)
        assertEquals(BilingualCheck.Rule.ACTIVE, decision.rule)
    }

    @Test
    fun `a typo only the other language fixes gets its fix`() {
        val engines = Engines().apply { theirFixes["teh"] = "the" }
        val decision = engines.decide("teh")
        assertEquals("the", decision.written)
        assertEquals(BilingualCheck.Rule.OTHER_FIXES, decision.rule)
    }

    @Test
    fun `a word the active language has is never sent to the other`() {
        val engines = Engines().apply { theirFixes["matin"] = "latin" }
        assertNull(engines.decide("matin").proposal)
        assertFalse(engines.otherWasAsked)
    }

    @Test
    fun `a word only the other language has is left alone`() {
        val engines = Engines().apply { theirFixes["meeting"] = "meetings" }
        assertNull(engines.decide("meeting", active = english, other = french).proposal)
        assertFalse(engines.otherWasAsked)
    }

    @Test
    fun `the active engine hears that the other language knows the word`() {
        val engines = Engines()
        engines.decide("call")
        assertEquals(true, engines.ownSawOtherKnows)
        engines.decide("qzxjvkq")
        assertEquals(false, engines.ownSawOtherKnows)
    }

    @Test
    fun `one-letter words stay the active language's`() {
        val engines = Engines().apply { theirFixes["z"] = "a" }
        assertNull(engines.decide("z").proposal)
        assertFalse(engines.otherWasAsked)
    }

    // Both languages fix the typo

    @Test
    fun `the words before choose the other language's fix`() {
        val engines = Engines().apply {
            ownFixes["jusge"] = "juste"
            theirFixes["jusge"] = "judge"
        }
        val decision = engines.decide("jusge", before = "see you tomorrow jusge")
        assertEquals("judge", decision.written)
        assertEquals(BilingualCheck.Rule.OTHER_BY_LEAN, decision.rule)
    }

    @Test
    fun `without a lean the active language keeps its fix`() {
        val engines = Engines().apply {
            ownFixes["jusge"] = "juste"
            theirFixes["jusge"] = "judge"
        }
        // "table" and "client" are words of both: no lean.
        val decision = engines.decide("jusge", before = "table client ")
        assertEquals("juste", decision.written)
        assertEquals(BilingualCheck.Rule.ACTIVE, decision.rule)
        // The partner's correction costs a second engine: not asked without a lean to it.
        assertFalse(engines.otherWasAsked)
    }

    /** iOS device session of 2026-11-23: `Oji` began a paragraph under an English line and became `Oki`. */
    @Test
    fun `a word starting a paragraph keeps the active language's fix`() {
        val engines = Engines().apply {
            ownFixes["Oji"] = "Oui"
            theirFixes["Oji"] = "Oki"
        }
        val decision = engines.decide("Oji", before = "see you tomorrow \n\nOji")
        assertEquals("Oui", decision.written)
        assertEquals(BilingualCheck.Rule.ACTIVE, decision.rule)
    }

    @Test
    fun `French words before keep the French fix`() {
        val engines = Engines().apply {
            ownFixes["jusge"] = "juste"
            theirFixes["jusge"] = "judge"
        }
        assertEquals("juste", engines.decide("jusge", before = "demain matin ").written)
    }

    @Test
    fun `the same fix in both languages is the active one's`() {
        val engines = Engines().apply {
            ownFixes["Cmap"] = "camp"
            theirFixes["Cmap"] = "CAMP"
        }
        assertEquals(BilingualCheck.Rule.ACTIVE, engines.decide("Cmap", before = "see you tomorrow ").rule)
    }

    // Without a partner

    @Test
    fun `without a partner the active language decides alone`() {
        val engines = Engines().apply { ownFixes["call"] = "camp" }
        val decision = engines.decide("call", other = null)
        assertEquals("camp", decision.written)
        assertEquals(BilingualCheck.Rule.ALONE, decision.rule)
        assertEquals(false, engines.ownSawOtherKnows)
    }

    @Test
    fun `a dictionary that takes any letters is no partner`() {
        assertTrue(BilingualCheck.isWorking(english))
        assertFalse(BilingualCheck.isWorking(english.with("qzxjvkq" to -12.0)))
    }

    // Knowing a word

    @Test
    fun `an elision of the language is known with its word`() {
        assertTrue(BilingualCheck.knows("C'est", french))
        assertTrue(BilingualCheck.knows("C’est", french))
        assertFalse(BilingualCheck.knows("c'est", english))
        assertFalse(BilingualCheck.knows("j'zz", french))
    }

    // iOS BilingualCheckAccentTests

    /** `avons reserve`: English `reserve` is likelier than French `réservé`, but not by the accent margin. */
    @Test
    fun `an accent-only fix needs the margin to be undone`() {
        val decision = decide(
            "reserve", before = "nous avons ",
            active = french.with("réservé" to -7.67), other = english.with("reserve" to -6.48),
            own = fix("réservé"),
        )
        assertEquals("réservé", decision.written)
    }

    @Test
    fun `a word far likelier in the other language beats the accents`() {
        val decision = decide("the", own = fix("thé"))
        assertNull(decision.proposal)
        assertEquals(BilingualCheck.Rule.KEPT_FOR_OTHER, decision.rule)
    }

    /** French offers `déclare` for `decalee` without writing it: English `declare` must not be written either. */
    @Test
    fun `the partner does not write what the active language found too unsure`() {
        val offered = CorrectionProposal.Suggest(listOf("déclare", "décale"))
        val decision = decide("decalee", own = offered, theirs = fix("declare"))
        assertEquals(offered, decision.proposal)
        assertEquals(BilingualCheck.Rule.ACTIVE, decision.rule)
    }

    // iOS BilingualCheckKnownWordTests

    /** English has `je`, rarely: English active must not turn it into `Be`. */
    @Test
    fun `a word both know but the other far better stays`() {
        val decision = decide("Je", active = english.with("be" to -3.0), other = french, own = fix("Be"))
        assertNull(decision.proposal)
        assertEquals(BilingualCheck.Rule.KEPT_FOR_OTHER, decision.rule)
    }

    /** `on` is common in both: the active language's fix stands when it likes it better. */
    @Test
    fun `a word both know as well is the active language's`() {
        assertEquals("in", decide("on", active = english, other = french, own = fix("in")).written)
    }

    // iOS BilingualCheckOtherWordTests

    private fun afraid(before: String) = decide(
        "afraid", before,
        active = french.with("aurais" to -4.52),
        other = english.with("afraid" to -7.66, "im" to -6.43),
        own = fix("aurais"),
    )

    /** iOS device session: after a misread `Im`, French changed English `afraid` into `aurais`. */
    @Test
    fun `a word of the other language after words of it stays`() {
        val decision = afraid("Im ")
        assertNull(decision.proposal)
        assertEquals(BilingualCheck.Rule.KEPT_OTHER_WORD, decision.rule)
    }

    /** Without words before, the word starts its sentence and stays (iOS #1077). */
    @Test
    fun `at a sentence start a word of the other language stays`() {
        val decision = afraid("")
        assertNull(decision.proposal)
        assertEquals(BilingualCheck.Rule.KEPT_AT_SENTENCE_START, decision.rule)
    }

    /** `boue` for `hour`, inside an English sentence, which Hex's rule kept. */
    @Test
    fun `a typo that is a rare word of the other language is fixed in context`() {
        val decision = decide(
            "boue", before = "see you in an ",
            active = english.with("hour" to -6.20), other = french.with("boue" to -9.10),
            own = fix("hour"),
        )
        assertEquals("hour", decision.written)
    }

    /** Hex's exception: after English words, English fixes French `le` ("fine for me"). */
    @Test
    fun `a two-letter word is fixed when the words before lean the active language`() {
        val decision = decide("le", before = "sounds good see you ", active = english, other = french, own = fix("me"))
        assertEquals("me", decision.written)
    }

    @Test
    fun `a two-letter word stays without English words before`() {
        val decision = decide("le", active = english.with("me" to -2.90), other = french, own = fix("me"))
        assertNull(decision.proposal)
    }

    /** An apostrophe makes another word: `s'hé` is no accent of `she`. */
    @Test
    fun `an elision is not an accent`() {
        val decision = decide("she", before = "see you ", other = english.with("she" to -4.22), own = fix("s'hé"))
        assertNull(decision.proposal)
        assertEquals(BilingualCheck.Rule.KEPT_OTHER_WORD, decision.rule)
    }

    /** The English trie holds French words from books: a French correction of `fait` is French's. */
    @Test
    fun `a word the active language has more is the active language's`() {
        assertEquals("faut", decide("fait", own = fix("faut")).written)
    }

    // iOS BilingualCheckOwnSpellingsTests

    /** `j'ai rate`: English `rate`, common, does not overrule a choice between two French spellings. */
    @Test
    fun `an accent choice between two words of the active language stands`() {
        val decision = decide(
            "rate", before = "j'ai ",
            active = french.with("rate" to -8.38, "raté" to -7.02), other = english.with("rate" to -4.71),
            own = fix("raté"),
        )
        assertEquals("raté", decision.written)
    }

    // iOS BilingualCheckHex2186Tests

    @Test
    fun `the other language's guess of a name is no fix`() {
        val decision = decide("ziri", active = english, other = french, theirs = fix("Zuri"))
        assertNull(decision.proposal)
        assertEquals(BilingualCheck.Rule.ACTIVE, decision.rule)
    }

    @Test
    fun `a capital the typist typed is no name guess`() {
        assertEquals("The", decide("Teh", theirs = fix("The")).written)
    }
}

/** iOS `LanguageLeanTests` and the lean half of `BilingualCheckHex2186Tests`. */
class LanguageLeanTest {

    @Test
    fun `words only the other language knows lean to it`() {
        assertEquals(3, LanguageLean.lean("see you tomorrow ", "x", french, english))
        assertEquals(-2, LanguageLean.lean("demain matin ", "x", french, english))
    }

    @Test
    fun `only the last four words count`() {
        assertEquals(4, LanguageLean.lean("demain matin demain matin sounds good see you ", "x", french, english))
    }

    @Test
    fun `only the sentence being typed counts`() {
        for (before in listOf("see you tomorrow\n\n", "see you tomorrow. ", "see you tomorrow! ", "see you tomorrow?")) {
            assertEquals(before, 0, LanguageLean.lean(before, "x", french, english))
        }
        assertEquals(3, LanguageLean.lean("oui. see you tomorrow ", "x", french, english))
    }

    @Test
    fun `the word being decided is left out`() {
        assertEquals(1, LanguageLean.lean("see tomorrow", "tomorrow", french, english))
    }

    @Test
    fun `words both or neither know and one-letter words count for nothing`() {
        assertEquals(0, LanguageLean.lean("table client zzkq a ", "x", french, english))
    }

    /** The English trie has `le`, `projet` and `est` from books, 3.9 to 5.5 nats below French. */
    @Test
    fun `a word both have counts for the one that has it far more`() {
        assertEquals(-3, LanguageLean.lean("le projet est ", "x", french, english))
        assertEquals(3, LanguageLean.lean("le projet est ", "x", english, french))
    }
}
