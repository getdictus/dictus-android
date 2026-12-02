package dev.pivisolutions.dictus.ime.suggestion

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When the bar's row is iOS `.corrections`, the typed word quoted beside it (#458). */
class SuggestionResultCorrectsTypedWordTest {
    @Test
    fun `a typo Space corrects is a correction row`() {
        assertTrue(result("bonjout", primaryCorrection = "bonjour").correctsTypedWord)
    }

    @Test
    fun `a known word yields only to a dominant rule`() {
        assertFalse(result("bonne", primaryCorrection = "bonnes", isKnownWord = true).correctsTypedWord)
        assertTrue(
            result("a", primaryCorrection = "à", isKnownWord = true, knownInputDominance = true).correctsTypedWord,
        )
    }

    @Test
    fun `no correction, the same word or a kept word is not a correction row`() {
        assertFalse(result("bonj", primaryCorrection = null).correctsTypedWord)
        assertFalse(result("Bonjour", primaryCorrection = "Bonjour").correctsTypedWord)
        assertFalse(result("reserve", primaryCorrection = "réserve", keepsTypedWord = true).correctsTypedWord)
    }

    private fun result(
        input: String,
        primaryCorrection: String?,
        isKnownWord: Boolean = false,
        knownInputDominance: Boolean = false,
        keepsTypedWord: Boolean = false,
    ) = NativeTrieSuggestionEngine.SuggestionResult(
        requestId = 1,
        mode = NativeTrieSuggestionEngine.SuggestionMode.COMPLETION,
        input = input,
        isKnownWord = isKnownWord,
        knownInputDominance = knownInputDominance,
        primaryCorrection = primaryCorrection,
        suggestions = listOfNotNull(primaryCorrection),
        keepsTypedWord = keepsTypedWord,
    )
}
