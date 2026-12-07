package dev.pivisolutions.dictus.ime.suggestion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The system spell checker's cache (#456): Space reads it and never waits. */
class SystemSpellingCacheTest {
    /** A spell checker that answers only when the test says so. */
    private class FakeChecker : SystemSpellChecker {
        val asked = mutableListOf<List<String>>()
        private val answers = mutableListOf<(List<Boolean>?) -> Unit>()
        var closed = false

        override fun ask(words: List<String>, answer: (List<Boolean>?) -> Unit) {
            asked += words
            answers += answer
        }

        fun answer(index: Int, result: List<Boolean>?) = answers[index](result)

        override fun close() {
            closed = true
        }
    }

    private var now = 0L
    private val checker = FakeChecker()
    private val answered = mutableListOf<List<String>>()
    private val cache = SystemSpellingCache(checker, { answered += it }, { now })

    @Test
    fun `a miss answers null at once and asks the word with its capital, once`() {
        assertNull(cache.isWord("venmo"))
        assertNull(cache.isWord("venmo"))
        assertNull(cache.isWord("Venmo"))
        assertEquals(listOf(listOf("venmo", "Venmo")), checker.asked)
    }

    @Test
    fun `the answer is read from the cache afterwards`() {
        cache.isWord("venmo")
        checker.answer(0, listOf(false, true))
        assertEquals(false, cache.isWord("venmo"))
        assertEquals(true, cache.isWord("Venmo"))
        assertEquals(1, checker.asked.size)
        assertEquals(listOf(listOf("venmo", "Venmo")), answered)
        assertEquals(SystemDictionaryWords.Verdict.Spelling("Venmo"), SystemDictionaryWords.verdict("venmo", cache, true))
    }

    @Test
    fun `an answer without any word does not ask for a new lookup`() {
        cache.isWord("teh")
        checker.answer(0, listOf(false, false))
        assertTrue(answered.isEmpty())
        assertNull(SystemDictionaryWords.verdict("teh", cache, true))
    }

    @Test
    fun `no spell checker answers null for good and asks nothing more`() {
        cache.isWord("texted")
        checker.answer(0, null)
        assertNull(cache.isWord("texted"))
        assertNull(cache.isWord("coworker"))
        assertEquals(1, checker.asked.size)
        assertNull(SystemDictionaryWords.verdict("texted", cache, true))
    }

    @Test
    fun `a request left without answer is asked again after the timeout`() {
        cache.isWord("texted")
        now += SystemSpellingCache.PENDING_TIMEOUT_NANOS - 1
        cache.isWord("texted")
        assertEquals(1, checker.asked.size)
        now += 1
        cache.isWord("texted")
        assertEquals(2, checker.asked.size)
    }

    @Test
    fun `latency is the time from the ask to its answer, without any word`() {
        for (index in 0 until 20) {
            cache.isWord("word$index".filter(Char::isLetter) + "abcdefghijklmnopqrst"[index])
            now += (index + 1) * 1_000_000L
            checker.answer(index, listOf(true, false))
        }
        val summary = requireNotNull(cache.latencySummary())
        assertEquals("requests=20 p50=10.0 ms p95=19.0 ms max=20.0 ms hits=0 misses=20", summary)
    }

    @Test
    fun `closed, it asks nothing and closes the checker`() {
        cache.close()
        assertNull(cache.isWord("texted"))
        assertTrue(checker.asked.isEmpty())
        assertTrue(checker.closed)
        assertFalse(answered.isNotEmpty())
    }
}
