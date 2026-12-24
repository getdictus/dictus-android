package dev.pivisolutions.dictus.ui.models

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pivisolutions.dictus.core.theme.DictusTheme
import dev.pivisolutions.dictus.model.ModelCatalog
import dev.pivisolutions.dictus.models.ModelPreparationTarget
import dev.pivisolutions.dictus.service.ModelInstallState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The wait for a model on a phone in landscape (#339): the screen is taller than the window, and
 * the download card, « Réessayer » and « Fermer » were below its bottom edge, out of reach. On a
 * 360 dp phone in portrait, two of its lines ended in « … »; wrapped, they pushed « Réessayer » off
 * the smallest screens, so they shrink as on iOS.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-w914dp-h914dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ModelPreparationFitTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `in landscape the buttons after a failure can be scrolled to`() {
        setScreen(width = 914.dp, height = 411.dp)

        composeTestRule.onNodeWithText("Réessayer").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Fermer").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `with the room for it the screen stays centred, as before`() {
        setScreen(width = 411.dp, height = 914.dp)
        val title = composeTestRule.onNodeWithText("Le modèle vocal n’a pas pu être préparé").getUnclippedBoundsInRoot()

        assertEquals(TITLE_BOTTOM_IN_PORTRAIT, title.bottom.value, 0.5f)
    }

    @Test
    @Config(qualifiers = "fr-w914dp-h914dp-hdpi")
    fun `on a 360 dp phone the download stays on its lines, none cut`() {
        setScreen(width = 360.dp, height = 640.dp, install = ModelInstallState.Downloading(49))

        assertOnOneWholeLine("Préparation pour ce téléphone")
        assertOnOneWholeLine("Le téléchargement continue si vous quittez l’app.")
    }

    @Test
    fun `with a large font the failure title is whole`() {
        setScreen(width = 341.dp, height = 740.dp, fontScale = 1.3f)

        assertWhole("Le modèle vocal n’a pas pu être préparé")
    }

    @Test
    @Config(qualifiers = "fr-w914dp-h914dp-hdpi")
    fun `a line that wraps anyway with a large font keeps its size`() {
        setScreen(width = 341.dp, height = 740.dp, install = ModelInstallState.Downloading(49), fontScale = 1.3f)

        val caption = layoutOf("Le téléchargement continue si vous quittez l’app.")
        assertEquals(2, caption.lineCount)
        assertEquals(13.sp, caption.layoutInput.style.fontSize)
    }

    private fun assertOnOneWholeLine(text: String) {
        assertEquals("lines of « $text »", 1, layoutOf(text).lineCount)
        assertWhole(text)
    }

    /** Not cut, with or without a « … ». Not `hasVisualOverflow`: true for a line narrower than the room it had. */
    private fun assertWhole(text: String) {
        val layout = layoutOf(text)
        assertFalse("« $text » is cut below", layout.didOverflowHeight)
        repeat(layout.lineCount) {
            assertTrue("line $it of « $text » is cut at the side", layout.getLineRight(it) - layout.getLineLeft(it) <= layout.size.width)
        }
        assertEquals("last character of « $text »", text.length, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
    }

    private fun layoutOf(text: String): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        composeTestRule.onNodeWithText(text).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single()
    }

    private fun setScreen(
        width: Dp,
        height: Dp,
        install: ModelInstallState = ModelInstallState.Failed,
        fontScale: Float = 1f,
    ) {
        composeTestRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                DictusTheme {
                    Box(modifier = Modifier.size(width, height)) {
                        ModelPreparationScreen(
                            target = ModelPreparationTarget(
                                info = ModelCatalog.findByKey("base")!!,
                                install = install,
                            ),
                            engine = null,
                            context = ModelPreparationContext.ModelSelection,
                            onRetryInstall = {},
                            onLoadEngine = {},
                            onFinished = {},
                            onClose = {},
                        )
                    }
                }
            }
        }
    }

    private companion object {
        /** Measured on develop before #339's fix, on this configuration. */
        const val TITLE_BOTTOM_IN_PORTRAIT = 468.5f
    }
}
