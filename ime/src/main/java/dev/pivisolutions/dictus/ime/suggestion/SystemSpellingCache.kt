package dev.pivisolutions.dictus.ime.suggestion

import java.io.Closeable
import java.util.Locale
import timber.log.Timber

/** The platform's spell checker, asked in the background ([AndroidSystemSpellChecker]). */
interface SystemSpellChecker : Closeable {
    /**
     * Asks whether each of [words] is in the dictionary. [answer] is called once, on any thread,
     * with one Boolean per word, or with null when there is no spell checker or the system refused
     * the session.
     */
    fun ask(words: List<String>, answer: (List<Boolean>?) -> Unit)
}

/**
 * The system spell checker's answers, kept per word, as [SystemDictionaryWords] reads them (#456).
 *
 * WHY a cache: the spell checker answers by callback, and Space must never wait. A word not
 * answered yet reads null, which leaves it to the trie as on develop, and is asked once; the
 * suggestion lookup runs at every letter, so the word is usually answered before Space. A word
 * typed lowercase is asked with its capitalised form in the same request: the rule's second
 * question (`venmo`, then `Venmo`) then costs no second round trip.
 *
 * [onAnswer] receives the words of a request whose answer holds a word, so the caller can look the
 * current word up again: its verdict has changed. A request without answer is asked again after
 * [PENDING_TIMEOUT_NANOS]. With no spell checker, nothing is asked again until [close].
 */
class SystemSpellingCache(
    private val checker: SystemSpellChecker,
    private val onAnswer: (List<String>) -> Unit,
    private val nanoTime: () -> Long = System::nanoTime,
) : SystemSpelling, Closeable {
    private val lock = Any()
    private val answers = object : LinkedHashMap<String, Boolean>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?) = size > MAX_WORDS
    }
    private val pending = HashMap<String, Long>()
    private val latenciesMs = ArrayDeque<Double>()
    private var unavailable = false
    private var closed = false
    private var requests = 0
    private var hits = 0
    private var misses = 0

    override fun isWord(word: String): Boolean? {
        val toAsk = synchronized(lock) {
            if (unavailable || closed) return null
            answers[word]?.let {
                hits++
                return it
            }
            misses++
            val now = nanoTime()
            SystemDictionaryWords.asked(word)
                .filter { it !in answers && pending[it]?.let { asked -> now - asked >= PENDING_TIMEOUT_NANOS } != false }
                .onEach { pending[it] = now }
        }
        if (toAsk.isNotEmpty()) {
            val start = nanoTime()
            checker.ask(toAsk) { answered(toAsk, start, it) }
        }
        return null
    }

    private fun answered(words: List<String>, start: Long, result: List<Boolean>?) {
        val summary = synchronized(lock) {
            if (closed) return
            words.forEach(pending::remove)
            if (result == null) {
                if (!unavailable) Timber.i("System spell checker: none, the English list decides alone")
                unavailable = true
                return
            }
            words.zip(result).forEach { (word, known) -> answers[word] = known }
            latenciesMs.addLast((nanoTime() - start) / 1_000_000.0)
            if (latenciesMs.size > MAX_SAMPLES) latenciesMs.removeFirst()
            requests++
            if (requests % LOG_EVERY == 0) summaryLocked() else null
        }
        // Timings and counts only: never a word of the user's text.
        summary?.let { Timber.d("System spell checker: %s", it) }
        if (result?.any { it } == true) onAnswer(words)
    }

    /**
     * The answer time of the last requests, from the ask to its callback, and the cache's hits and
     * misses: `requests=… p50=… ms p95=… ms max=… ms hits=… misses=…`. No word, for the log.
     */
    fun latencySummary(): String? = synchronized(lock) { summaryLocked() }

    private fun summaryLocked(): String? {
        if (latenciesMs.isEmpty()) return null
        val sorted = latenciesMs.sorted()
        return String.format(
            Locale.ROOT,
            "requests=%d p50=%.1f ms p95=%.1f ms max=%.1f ms hits=%d misses=%d",
            requests, percentile(sorted, 0.50), percentile(sorted, 0.95), sorted.last(), hits, misses,
        )
    }

    override fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            answers.clear()
            pending.clear()
        }
        checker.close()
    }

    companion object {
        /** Words kept: a few days of typing, a few hundred KB at most. */
        const val MAX_WORDS = 4_096
        /** A request left without answer this long is asked again. */
        const val PENDING_TIMEOUT_NANOS = 2_000_000_000L
        private const val MAX_SAMPLES = 512
        private const val LOG_EVERY = 25

        /** Nearest-rank percentile of [sorted], which is not empty. */
        internal fun percentile(sorted: List<Double>, fraction: Double): Double =
            sorted[(Math.ceil(fraction * sorted.size).toInt() - 1).coerceIn(0, sorted.lastIndex)]
    }
}
