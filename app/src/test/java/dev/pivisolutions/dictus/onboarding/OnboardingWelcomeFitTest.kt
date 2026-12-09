package dev.pivisolutions.dictus.onboarding

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.pivisolutions.dictus.core.theme.DictusTheme
import dev.pivisolutions.dictus.ui.onboarding.OnboardingShell
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The welcome step in landscape (#497). On the large-font profile of the 339-v2 audit
 * (740x342 dp, font 1.3) the scene was drawn over the headline and the subtitle was cut by
 * the bottom of the pager. The scene is now left out, the empty top row folds, and each
 * page's headline and subtitle fit above the dots. On a standard phone in landscape the
 * scene stays, shrunk above the text.
 *
 * Each window is the height the audit's emulator left the app between the status bar and
 * the navigation bar: 296 dp on `police`, 363 dp on `std` (411x914 dp). On `police` the
 * pager had 95 dp, as here before the fix.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "fr-w914dp-h411dp-420dpi")
// Real text layout: the legacy mode measures text far shorter than a device and hides the overflow.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OnboardingWelcomeFitTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `large font in landscape - every page shows its headline and subtitle above the dots`() {
        setPage(width = 740.dp, height = 296.dp, fontScale = 1.3f)

        PAGES.forEachIndexed { index, (headline, subtitle) ->
            if (index > 0) {
                composeTestRule.onAllNodesWithText(PAGES[index - 1].first).onFirst().performTouchInput { swipeLeft() }
                composeTestRule.waitForIdle()
            }
            assertFits(headline, subtitle, dots = "Page ${index + 1} sur 3", fontScale = 1.3f)
        }
    }

    @Test
    fun `standard phone in landscape - the scene stays above the text`() {
        setPage(width = 914.dp, height = 363.dp, fontScale = 1f)

        val (headline, subtitle) = PAGES.first()
        assertFits(headline, subtitle, dots = "Page 1 sur 3", fontScale = 1f)
        // The top row (8 + 32 dp), the scene (63 dp), the caption's 24 dp gap: where it was before #497.
        assertEquals(127.2f, bounds(headline).top.value, 0.5f)
    }

    /**
     * Both lines on screen, under the top of the window, and above the pager's bottom, 20 dp
     * above the dots. A subtitle the page has no room for is measured cut, its bottom on the
     * pager's: it must be as high as its 20 sp font at least.
     */
    private fun assertFits(headline: String, subtitle: String, dots: String, fontScale: Float) {
        val head = bounds(headline)
        val sub = bounds(subtitle)
        val font = 20.dp * fontScale
        assertTrue("« $subtitle » is ${sub.bottom - sub.top} high, cut under its font size ($font)", sub.bottom - sub.top >= font)
        val pagerBottom = composeTestRule.onNodeWithContentDescription(dots).getUnclippedBoundsInRoot().top - 20.dp
        assertTrue("« $headline » top ${head.top} must be in the window", head.top >= 0.dp)
        assertTrue("« $subtitle » bottom ${sub.bottom} must end above the pager's bottom $pagerBottom", sub.bottom <= pagerBottom)
    }

    @Test
    fun `the scene takes what the caption leaves, or nothing below its minimum`() {
        // Portrait or a standard landscape: the scene keeps all that is left.
        assertEquals(400, introSceneHeight(pageHeight = 600, captionHeight = 200, minSceneHeight = 32))
        assertEquals(32, introSceneHeight(pageHeight = 232, captionHeight = 200, minSceneHeight = 32))
        // Too little left: no scene, rather than a smudge or one drawn under the text.
        assertEquals(0, introSceneHeight(pageHeight = 231, captionHeight = 200, minSceneHeight = 32))
        // A caption taller than the page (#497): no scene.
        assertEquals(0, introSceneHeight(pageHeight = 150, captionHeight = 200, minSceneHeight = 32))
    }

    // The caption lays the three pages' captions out invisibly to take the tallest one's height:
    // the page's own text is there twice, at the same place.
    private fun bounds(text: String) =
        composeTestRule.onAllNodesWithText(text, useUnmergedTree = true).onFirst().getUnclippedBoundsInRoot()

    private fun setPage(width: Dp, height: Dp, fontScale: Float) {
        composeTestRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                DictusTheme {
                    Box(modifier = Modifier.size(width = width, height = height)) {
                        OnboardingShell(step = OnboardingStep.Welcome, onBack = {}, onSkip = {}) {
                            OnboardingWelcomeScreen(onNext = {})
                        }
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
    }

    private companion object {
        val PAGES = listOf(
            "Parlez. Dictus écrit." to "Dans toutes vos apps, depuis le clavier.",
            "Même sans réseau." to "Dans le métro ou en avion, Dictus écrit quand même. Tout se passe sur votre téléphone.",
            "Dans votre clavier." to "Dans vos notes, messages ou e-mails\u00a0: touchez le micro, parlez, le texte arrive.",
        )
    }
}
