package dev.pivisolutions.dictus.ime.ui

import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.pivisolutions.dictus.core.theme.DictusTheme
import dev.pivisolutions.dictus.ime.model.KeyboardLayer
import dev.pivisolutions.dictus.ime.spatial.LocalSwipeTyping
import dev.pivisolutions.dictus.ime.spatial.SwipeTyping
import dev.pivisolutions.dictus.ime.spatial.TypingModel
import java.io.File
import java.util.concurrent.Executor
import kotlin.math.abs
import kotlin.math.ceil
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * #602: one finger types one letter, the nearest key's, at every pixel around the border between
 * two letter keys, with swipe typing on as with it off. A key narrower or shorter than 48 dp
 * answers past its own area when nothing else does (Compose's minimum touch target); sharing the
 * touch between keys let it answer beside the key under the finger too.
 *
 * AZERTY letters on the Pixel 4 screen: in portrait the letters are narrower than 48 dp and their
 * rows taller, in landscape the other way round.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PORTRAIT)
class OneFingerOneLetterUiTest {
    @get:Rule val composeRule = createComposeRule()

    private val typed = mutableListOf<String>()
    private var pxPerDp = 0f

    @Test
    fun `portrait, swipe typing on, one finger between two letters of a row types the nearest`() {
        setKeyboard(swipe = true)
        assertOneLetterAcross("r" to "t", "f" to "g", "c" to "v")
    }

    @Test
    fun `portrait, swipe typing on, one finger between two rows types the nearest letter`() {
        setKeyboard(swipe = true)
        assertOneLetterAcross("r" to "f", "f" to "x")
    }

    @Test
    @Config(qualifiers = LANDSCAPE)
    fun `landscape, swipe typing on, one finger between two letters of a row types the nearest`() {
        setKeyboard(swipe = true)
        assertOneLetterAcross("r" to "t", "f" to "g", "c" to "v")
    }

    @Test
    @Config(qualifiers = LANDSCAPE)
    fun `landscape, swipe typing on, one finger between two rows types the nearest letter`() {
        setKeyboard(swipe = true)
        assertOneLetterAcross("r" to "f", "f" to "x")
    }

    @Test
    fun `portrait, swipe typing off, one finger between two letters types the nearest`() {
        setKeyboard(swipe = false)
        assertOneLetterAcross("r" to "t", "f" to "g", "c" to "v", "r" to "f", "f" to "x")
    }

    @Test
    @Config(qualifiers = LANDSCAPE)
    fun `landscape, swipe typing off, one finger between two letters types the nearest`() {
        setKeyboard(swipe = false)
        assertOneLetterAcross("r" to "t", "f" to "g", "c" to "v", "r" to "f", "f" to "x")
    }

    @Test
    fun `two fingers landing 0 to 100 ms apart type two letters in order`() {
        setKeyboard(swipe = true)
        val r = centre("r")
        val t = centre("t")
        val border = lerp(r, t, 0.5f)
        val nearBorder = Offset(4 * pxPerDp, 0f)
        // On the middle of the two keys, then each a few dp from their border, both ways round.
        val landings = listOf(
            Triple(r, t, "rt"),
            Triple(border - nearBorder, border + nearBorder, "rt"),
            Triple(border + nearBorder, border - nearBorder, "tr"),
        )
        for ((first, second, expected) in landings) {
            for (gapMs in listOf(0L, 20L, 50L, 100L)) {
                typed.clear()
                composeRule.onNodeWithTag(GRID).performTouchInput {
                    down(0, first)
                    advanceEventTime(gapMs)
                    down(1, second)
                    advanceEventTime(60L)
                    up(0)
                    advanceEventTime(20L)
                    up(1)
                }
                composeRule.waitForIdle()
                assertEquals("$expected, $gapMs ms apart, from $first to $second", expected, typed.joinToString(""))
            }
        }
    }

    private fun setKeyboard(swipe: Boolean) {
        val inline = Executor { }
        val typing = SwipeTyping(
            openModel = { TypingModel.file(File("src/main/assets/spatial/$it.hextm"), it) },
            background = inline,
            main = inline,
        ).apply {
            language = { "fr" }
            allowsSwipes = { true }
            contextBefore = { null }
        }
        composeRule.setContent {
            pxPerDp = LocalDensity.current.density
            CompositionLocalProvider(
                LocalSwipeTyping provides typing.takeIf { swipe },
                LocalKeyboardSizing provides rememberKeyboardSizing(),
            ) {
                DictusTheme {
                    KeyboardView(
                        layer = KeyboardLayer.LETTERS,
                        isShifted = false,
                        layout = "azerty",
                        onKeyPress = { typed += it.output },
                        onAccentSelected = { typed += "accent $it" },
                        onSwipedWord = { typed += "swipe $it" },
                        modifier = Modifier.testTag(GRID).height(LocalKeyboardSizing.current.keyAreaHeight),
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    /** The middle of the key typing [letter], in the grid's coordinates, which are the touches'. */
    private fun centre(letter: String): Offset {
        val grid = composeRule.onNodeWithTag(GRID).fetchSemanticsNode().boundsInRoot.topLeft
        return composeRule.onNodeWithText(letter, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center - grid
    }

    /**
     * One tap per pixel across the border of each pair, up to 20 dp each side: further than any
     * minimum touch target reaches. A key's label is centred to the pixel, so the pixel on each
     * side of the border may type either letter, but only one.
     */
    private fun assertOneLetterAcross(vararg pairs: Pair<String, String>) {
        // Read before the taps: a key's preview shows its letter a second time.
        val centres = pairs.flatMap { it.toList() }.distinct().associateWith(::centre)
        val wrong = mutableListOf<String>()
        for ((before, after) in pairs) {
            val a = centres.getValue(before)
            val b = centres.getValue(after)
            // Two keys of one row are crossed left to right, two rows top to bottom, at the middle
            // of what the two keys have in common.
            val sameRow = abs(b.y - a.y) < 1f
            val border = lerp(a, b, 0.5f)
            val reach = ceil(minOf(20 * pxPerDp, (if (sameRow) b.x - a.x else b.y - a.y) / 2f)).toInt()
            for (px in -reach..reach) {
                typed.clear()
                val point = border + if (sameRow) Offset(px.toFloat(), 0f) else Offset(0f, px.toFloat())
                composeRule.onNodeWithTag(GRID).performTouchInput { click(point) }
                composeRule.waitForIdle()
                val expected = when {
                    abs(px) <= 1 -> listOf(listOf(before), listOf(after))
                    px < 0 -> listOf(listOf(before))
                    else -> listOf(listOf(after))
                }
                if (typed !in expected) wrong += "$before/$after ${px}px: ${typed.joinToString("+").ifEmpty { "nothing" }}"
            }
        }
        assertEquals("every pixel types one letter, the nearest key's", emptyList<String>(), wrong)
    }

    private companion object {
        const val GRID = "grid"
    }
}

private const val PORTRAIT = "w393dp-h829dp-440dpi"
private const val LANDSCAPE = "w829dp-h393dp-land-440dpi"
