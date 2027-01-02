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
import androidx.compose.ui.unit.dp
import dev.pivisolutions.dictus.core.theme.DictusTheme
import dev.pivisolutions.dictus.ime.spatial.LocalSwipeTyping
import dev.pivisolutions.dictus.ime.spatial.SwipeTyping
import dev.pivisolutions.dictus.ime.spatial.TypingModel
import java.io.File
import java.text.Normalizer
import java.util.concurrent.Executor
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The keyboard bench's sentences (`tools/keyboard-bench/corpus`, 20 French on AZERTY and 20 English
 * on QWERTY) typed on the whole [KeyboardScreen] without a letter doubled, lost or read as a swipe
 * (#443), in portrait and in landscape, swipe typing off and on. Accents are dropped: the letter
 * page has no key for them. Each sentence is typed two ways: one tap after another, as the bench
 * replays it, and as an overlapping two-thumb roll, each thumb landing before the other lifts and
 * moving a little while it is down.
 *
 * Writes `build/reports/443/<test task>/<screen>-swipe-<on|off>.tsv` (folder set by
 * build.gradle.kts): what each sentence typed, then the letters typed twice or lost per way.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w393dp-h829dp-440dpi")
class TwoThumbCorpusTest {
    @get:Rule val composeRule = createComposeRule()

    private val committed = mutableListOf<String>()
    private var swiped = 0
    private var lang by mutableStateOf("fr")
    private val centres = HashMap<Pair<String, Char>, Offset>()

    @Test
    fun `portrait, swipe typing off, the bench corpus is typed as meant`() = typesTheCorpus("portrait", swipe = false)

    @Test
    fun `portrait, swipe typing on, the bench corpus is typed as meant`() = typesTheCorpus("portrait", swipe = true)

    @Test
    @Config(qualifiers = "w829dp-h393dp-land-440dpi")
    fun `landscape, swipe typing off, the bench corpus is typed as meant`() = typesTheCorpus("landscape", swipe = false)

    @Test
    @Config(qualifiers = "w829dp-h393dp-land-440dpi")
    fun `landscape, swipe typing on, the bench corpus is typed as meant`() = typesTheCorpus("landscape", swipe = true)

    private fun centre(key: Char): Offset = centres.getOrPut(lang to key) {
        val label = if (key == ' ') "espace" else key.toString()
        composeRule.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center
    }

    private fun type(sentence: String, rolled: Boolean): String {
        composeRule.runOnIdle { committed.clear() }
        val keys = sentence.map(::centre)
        composeRule.onRoot().performTouchInput {
            val drift = Offset(3.dp.toPx(), 2.dp.toPx())
            keys.forEachIndexed { index, key ->
                if (rolled) {
                    down(index % 2, key)
                    advanceEventTime(30)
                    if (index > 0) up((index - 1) % 2)
                    moveBy(index % 2, drift)
                    advanceEventTime(30)
                } else {
                    down(0, key)
                    advanceEventTime(45)
                    up(0)
                    advanceEventTime(60)
                }
            }
            if (rolled) up(keys.lastIndex % 2)
        }
        composeRule.waitForIdle()
        return composeRule.runOnIdle { committed.joinToString("") }
    }

    private fun typesTheCorpus(screen: String, swipe: Boolean) {
        val inline = Executor { }
        val typing = SwipeTyping(
            openModel = { TypingModel.file(File("src/main/assets/spatial/$it.hextm"), it) },
            background = inline,
            main = inline,
        ).apply {
            language = { lang }
            allowsSwipes = { true }
            contextBefore = { null }
        }
        composeRule.setContent {
            CompositionLocalProvider(
                LocalSwipeTyping provides typing.takeIf { swipe },
                LocalKeyboardSizing provides rememberKeyboardSizing(),
            ) {
                DictusTheme {
                    KeyboardScreen(
                        onCommitText = { committed += it },
                        onDeleteBackward = {},
                        onSendReturn = { committed += "⏎" },
                        onSwipedWord = { _, _, _ -> swiped++ },
                        keyboardLayout = if (lang == "fr") "azerty" else "qwerty",
                    )
                }
            }
        }
        composeRule.waitForIdle()

        val rows = mutableListOf("lang\tway\tsentence\tdoubled\tlost\ttyped")
        val totals = sortedMapOf<String, IntArray>()
        for (language in listOf("fr", "en")) {
            composeRule.runOnIdle { lang = language }
            composeRule.waitForIdle()
            val sentences = File("../tools/keyboard-bench/corpus/$language.txt").readLines().filter { it.isNotBlank() }.map(::plain)
            for (sentence in sentences) {
                for (way in listOf("taps", "roll")) {
                    val typed = type(sentence, rolled = way == "roll")
                    val kept = common(sentence, typed)
                    val counts = totals.getOrPut("$language\t$way") { IntArray(3) }
                    counts[0] += sentence.length
                    counts[1] += typed.length - kept
                    counts[2] += sentence.length - kept
                    rows += "$language\t$way\t$sentence\t${typed.length - kept}\t${sentence.length - kept}\t$typed"
                }
            }
        }
        rows += ""
        rows += "lang\tway\tkeys\tdoubled\tlost"
        totals.forEach { (key, c) -> rows += "$key\t${c.joinToString("\t")}" }
        rows += "swipes read\t$swiped"
        val folder = File(System.getProperty("dictus.twoThumbReports")!!).apply { mkdirs() }
        File(folder, "$screen-swipe-${if (swipe) "on" else "off"}.tsv").writeText(rows.joinToString("\n") + "\n")

        assertEquals(
            "letters doubled and lost, per language and way",
            totals.keys.associateWith { "0 doubled, 0 lost" },
            totals.mapValues { (_, c) -> "${c[1]} doubled, ${c[2]} lost" },
        )
        assertEquals("taps read as swipes", 0, swiped)
    }

    /** How many letters of [meant] are in [typed], in order: what [typed] has beyond them is doubled, what [meant] has is lost. */
    private fun common(meant: String, typed: String): Int {
        var above = IntArray(typed.length + 1)
        for (a in meant) {
            val row = IntArray(typed.length + 1)
            typed.forEachIndexed { i, b -> row[i + 1] = if (a == b) above[i] + 1 else maxOf(above[i + 1], row[i]) }
            above = row
        }
        return above.last()
    }

    private fun plain(sentence: String): String =
        Normalizer.normalize(sentence.lowercase(), Normalizer.Form.NFD).filter { it in 'a'..'z' || it == ' ' }
}
