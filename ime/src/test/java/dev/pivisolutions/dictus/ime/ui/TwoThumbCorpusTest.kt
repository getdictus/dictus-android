package dev.pivisolutions.dictus.ime.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import dev.pivisolutions.dictus.core.theme.DictusTheme
import java.io.File
import java.text.Normalizer
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The keyboard bench's sentences (`tools/keyboard-bench/corpus`, 20 French and 20 English) typed
 * on the whole [KeyboardScreen] with the #443 switch off and on (#443). Accents are dropped: the
 * letter page has no key for them. Each sentence is typed two ways: one tap after another, as the
 * bench replays it, and as an overlapping roll, each finger landing before the previous one lifts.
 *
 * Writes `build/reports/443/<test task>/two-thumb-corpus.tsv` (path set by build.gradle.kts): for
 * each sentence and way, the words typed wrong with the switch off and on.
 */
@RunWith(RobolectricTestRunner::class)
class TwoThumbCorpusTest {
    @get:Rule val composeRule = createComposeRule()

    private val committed = mutableListOf<String>()
    private var fingerOwned by mutableStateOf(false)
    private val centres = HashMap<Char, Offset>()

    private fun centre(key: Char): Offset = centres.getOrPut(key) {
        val label = if (key == ' ') "espace" else key.toString()
        composeRule.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center
    }

    private fun type(sentence: String, rolled: Boolean): String {
        composeRule.runOnIdle { committed.clear() }
        val keys = sentence.map(::centre)
        composeRule.onRoot().performTouchInput {
            keys.forEachIndexed { index, key ->
                if (rolled) {
                    down(index % 3, key)
                    if (index > 0) up((index - 1) % 3)
                } else {
                    down(0, key)
                    up(0)
                }
            }
            if (rolled) up(keys.lastIndex % 3)
        }
        composeRule.waitForIdle()
        return composeRule.runOnIdle { committed.joinToString("") }
    }

    private fun wrongWords(meant: String, typed: String): Int {
        val a = meant.split(' ')
        val b = typed.split(' ')
        return (0 until maxOf(a.size, b.size)).count { a.getOrNull(it) != b.getOrNull(it) }
    }

    @Test
    fun `the bench corpus loses no word with the switch on`() {
        composeRule.setContent {
            CompositionLocalProvider(LocalIosTypingFixes provides fingerOwned) {
                DictusTheme {
                    KeyboardScreen(onCommitText = { committed += it }, onDeleteBackward = {}, onSendReturn = {})
                }
            }
        }
        composeRule.waitForIdle()

        val sentences = listOf("fr", "en").flatMap { lang ->
            File("../tools/keyboard-bench/corpus/$lang.txt").readLines().filter { it.isNotBlank() }.map { lang to plain(it) }
        }
        val rows = mutableListOf("lang\tway\tsentence\twrong_words_off\twrong_words_on\ttyped_off\ttyped_on")
        val totals = HashMap<String, IntArray>()
        for ((lang, sentence) in sentences) {
            for (rolled in listOf(false, true)) {
                composeRule.runOnIdle { fingerOwned = false }
                val off = type(sentence, rolled)
                composeRule.runOnIdle { fingerOwned = true }
                val on = type(sentence, rolled)
                val way = if (rolled) "roll" else "taps"
                val counts = totals.getOrPut("$lang\t$way") { IntArray(3) }
                counts[0] += wrongWords(sentence, off)
                counts[1] += wrongWords(sentence, on)
                counts[2] += sentence.split(' ').size
                rows += "$lang\t$way\t$sentence\t${wrongWords(sentence, off)}\t${wrongWords(sentence, on)}\t$off\t$on"
            }
        }
        rows += ""
        rows += "lang\tway\twords\twrong_words_off\twrong_words_on"
        totals.toSortedMap().forEach { (key, c) -> rows += "$key\t${c[2]}\t${c[0]}\t${c[1]}" }
        val report = File(System.getProperty("dictus.twoThumbReport")!!).apply { parentFile.mkdirs() }
        report.writeText(rows.joinToString("\n") + "\n")

        // With the switch on, every way types every sentence exactly; taps type the same either way.
        for ((key, c) in totals) {
            assertEquals("$key wrong words with the switch on", 0, c[1])
            if (key.endsWith("taps")) assertEquals("$key wrong words with the switch off", 0, c[0])
        }
    }

    private fun plain(sentence: String): String =
        Normalizer.normalize(sentence.lowercase(), Normalizer.Form.NFD).filter { it in 'a'..'z' || it == ' ' }
}
