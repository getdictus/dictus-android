package dev.pivisolutions.dictus.ime.spatial.bench

import dev.pivisolutions.dictus.ime.language.englishLanguageProfile
import dev.pivisolutions.dictus.ime.spatial.KeyPoint
import dev.pivisolutions.dictus.ime.spatial.SwipeDecoder
import dev.pivisolutions.dictus.ime.spatial.SwipeExtraWords
import dev.pivisolutions.dictus.ime.spatial.TypingModel
import java.io.File
import java.util.Locale
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * The swipe decoder bench (#432), a JVM port of iOS's `tools/swipe-bench` (getdictus/dictus-ios
 * develop 48acfa2c, tools/swipe-bench/Sources/swipe-bench/main.swift, #948): synthetic swipes for
 * every word of the held-out sentences, read by Android's `SwipeDecoder` as the keyboard builds it,
 * scored as Hex and iOS score theirs: the first reading right, the word among the first four (the
 * one typed and the three the bar offers), and the time each decode takes. Words of one key are
 * tapped, not swiped, and words the decoder cannot read are left out and counted.
 *
 * Skipped unless `SWIPE_BENCH` is set: run it with `tools/swipe-bench/run.sh`, which also takes
 * `SWIPE_BENCH_LANGS` (en,fr,es,de), `SWIPE_BENCH_STYLES` (clean,neat,typical,sloppy), `SWIPE_BENCH_SPLIT`
 * (test), `SWIPE_BENCH_LIMIT`, `SWIPE_BENCH_SEED` (1), `SWIPE_BENCH_CONTRACTIONS` (`autocorrect`, as
 * iOS's bench, or `keyboard`, the keyboard's longer swipe list) and `SWIPE_BENCH_OUT` (where the
 * report and one TSV per run go, default `build/swipe-bench` at the repository root).
 */
class SwipeBench {
    private val env = System.getenv()
    private val root = File("..").canonicalFile
    private val langs = env["SWIPE_BENCH_LANGS"]?.split(",") ?: listOf("en", "fr", "es", "de")
    private val styles = env["SWIPE_BENCH_STYLES"]?.split(",") ?: listOf("clean", "neat", "typical", "sloppy")
    private val split = env["SWIPE_BENCH_SPLIT"] ?: "test"
    private val limit = env["SWIPE_BENCH_LIMIT"]?.toInt() ?: Int.MAX_VALUE
    private val seed = env["SWIPE_BENCH_SEED"]?.toLong() ?: 1L
    private val out = File(env["SWIPE_BENCH_OUT"] ?: "build/swipe-bench").let { if (it.isAbsolute) it else File(root, it.path) }
    private val keyboardContractions = env["SWIPE_BENCH_CONTRACTIONS"] == "keyboard"

    private class Tally {
        var words = 0
        var swiped = 0
        var oneKey = 0
        var noKey = 0
        var unreadable = 0
        var first = 0
        var top4 = 0
        val ms = ArrayList<Double>(16_000)

        /** iOS `Tally.row`: the swipes, first right, top 4, the decode's median and p95 (index n·q of the sorted times). */
        fun row(): String {
            val sorted = ms.sorted()
            fun at(q: Double) = if (sorted.isEmpty()) 0.0 else sorted[min(sorted.size - 1, (sorted.size * q).toInt())]
            val n = max(1, swiped).toDouble()
            return "%d | %.1f%% | %.1f%% | %.2f / %.2f ms".format(Locale.ROOT, swiped, 100 * first / n, 100 * top4 / n, at(0.5), at(0.95))
        }
    }

    @Test
    fun run() {
        assumeTrue("set SWIPE_BENCH to run the swipe bench", env["SWIPE_BENCH"] != null)
        out.mkdirs()
        val table = arrayListOf(
            "| Language | Style | Words swiped | First word right | Top 4 | Decode, median / p95 |",
            "|---|---|---:|---:|---:|---:|",
        )
        val notes = ArrayList<String>()
        for (lang in langs) {
            val decoder = decoder(lang)
            val page = LetterPage(lang)
            for (style in styles) {
                val log = arrayListOf("# word\tprevious\treadings (best first)\tms")
                val tally = run(lang, style, decoder, page, log)
                table.add("| $lang | $style | ${tally.row()} |")
                notes.add(
                    "$lang $style: ${tally.words} words, ${tally.swiped} swiped, ${tally.oneKey} of one key (tapped), " +
                        "${tally.noKey} with a letter without a key, ${tally.unreadable} the decoder can't read",
                )
                File(out, "$lang-$style.tsv").writeText(log.joinToString("\n", postfix = "\n"))
            }
        }
        val report = table.joinToString("\n") + "\n\n" + notes.joinToString("\n") { "- $it" } + "\n"
        File(out, "report.md").writeText(report)
        println(report)
    }

    private fun sentences(lang: String): List<String> =
        File(root, "tools/swipe-bench/sentences/$lang-$split.tsv").readLines()
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .map { it.split("\t")[2] }

    /**
     * The decoder as iOS's bench builds it (main.swift:79-99): the language's model, and in English
     * the contractions English autocorrect knows, each at a common contraction's cost; with
     * `SWIPE_BENCH_CONTRACTIONS=keyboard`, the keyboard's longer list ([SwipeExtraWords]).
     */
    private fun decoder(lang: String): SwipeDecoder {
        val model = TypingModel.file(File(root, "ime/src/main/assets/spatial/$lang.hextm"), lang)
        return SwipeDecoder(model).apply {
            if (lang == "en") {
                extraWords = SwipeDecoder.ExtraWords().apply {
                    val words = if (keyboardContractions) SwipeExtraWords.englishContractions else englishContractions()
                    add(words, { SwipeDecoder.CONTRACTION_COST }, model, contractions = true)
                }
            }
        }
    }

    /** iOS bench `englishContractions()`: autocorrect's contractions, and the three iOS restores from context. */
    private fun englishContractions(): List<String> =
        (englishLanguageProfile.overrides.values.filter { '\'' in it } + listOf("I'll", "it's", "we're"))
            .map { if (it.startsWith("i'")) "I" + it.drop(1) else it }.toSortedSet().toList()

    /** Whether the decoder can read [word] at all: the model has it, or it's an extra word. */
    private fun readable(word: String, decoder: SwipeDecoder): Boolean =
        decoder.model.index(word) >= 0 || decoder.extraWords.texts.any { it.lowercase() == word }

    /**
     * Every word of the sentences, swiped as [style]'s finger would, one at a time (iOS `run`): each
     * path is drawn, read and dropped, so nothing but the tally outlives a swipe.
     */
    private fun run(lang: String, style: String, decoder: SwipeDecoder, page: LetterPage, log: MutableList<String>): Tally {
        val noise = Noise.named(style) ?: error("unknown style $style")
        val centres = page.capsInPitches
        val rng = SplitMix64(seed * 7919 + (SEED_OFFSET[lang] ?: 0))
        val tally = Tally()
        for (sentence in sentences(lang).take(limit)) {
            val sloppiness = exp(rng.gaussian() * noise.sloppiness)
            var previous: String? = null
            for (word in sentence.split(" ")) {
                tally.words++
                val sequence = SwipePaths.keySequence(word, centres)
                when {
                    sequence == null -> tally.noKey++
                    sequence.size < 2 -> tally.oneKey++
                    else -> {
                        val timed = SwipePaths.swipeTimed(sequence.map { centres.getValue(it) }, noise, sloppiness, rng, page::onLetter)
                        if (!readable(word, decoder)) {
                            tally.unreadable++
                        } else {
                            val points = timed.points.map { (x, y) -> KeyPoint(min(max(x * page.pitchX, 0.0), page.width), y * page.pitchY) }
                            score(word, previous, points, timed.times.toDoubleArray(), decoder, page, tally, log)
                        }
                    }
                }
                previous = word
            }
        }
        return tally
    }

    private fun score(
        word: String,
        previous: String?,
        points: List<KeyPoint>,
        times: DoubleArray,
        decoder: SwipeDecoder,
        page: LetterPage,
        tally: Tally,
        log: MutableList<String>,
    ) {
        val started = System.nanoTime()
        val readings = decoder.decode(points, times, page.keys, previous, limit = 4)
        val ms = (System.nanoTime() - started) / 1e6
        val texts = readings.map { it.text.lowercase() }
        tally.swiped++
        tally.ms.add(ms)
        if (texts.firstOrNull() == word) tally.first++
        if (word in texts) tally.top4++
        log.add("$word\t${previous.orEmpty()}\t${texts.joinToString("|")}\t${"%.3f".format(Locale.ROOT, ms)}")
    }

    private companion object {
        /** Added to seed * 7919 for the sentence loop, as Hex's generator has it. */
        val SEED_OFFSET = mapOf("en" to 0, "es" to 17, "de" to 29, "fr" to 37)
    }
}
