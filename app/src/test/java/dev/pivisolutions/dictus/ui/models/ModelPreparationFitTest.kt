package dev.pivisolutions.dictus.ui.models

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.pivisolutions.dictus.core.theme.DictusTheme
import dev.pivisolutions.dictus.model.ModelCatalog
import dev.pivisolutions.dictus.models.ModelPreparationTarget
import dev.pivisolutions.dictus.service.ModelInstallState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The wait for a model on a phone in landscape (#339): the screen is taller than the window, and
 * the download card, « Réessayer » and « Fermer » were below its bottom edge, out of reach.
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

    private fun setScreen(width: Dp, height: Dp) {
        composeTestRule.setContent {
            DictusTheme {
                Box(modifier = Modifier.size(width, height)) {
                    ModelPreparationScreen(
                        target = ModelPreparationTarget(
                            info = ModelCatalog.findByKey("base")!!,
                            install = ModelInstallState.Failed,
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

    private companion object {
        /** Measured on develop before #339's fix, on this configuration. */
        const val TITLE_BOTTOM_IN_PORTRAIT = 468.5f
    }
}
