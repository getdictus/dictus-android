package dev.pivisolutions.dictus.ime.ui

import android.graphics.Color
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.WindowCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.pivisolutions.dictus.core.theme.DictusColors
import dev.pivisolutions.dictus.core.theme.DictusTheme
import dev.pivisolutions.dictus.core.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The navigation bar under the keyboard follows the keyboard's theme (#339). */
@RunWith(AndroidJUnit4::class)
class KeyboardNavigationBandTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var theme by mutableStateOf(ThemeMode.LIGHT)

    private fun showBand(): Window {
        val window = compose.activity.window
        compose.setContent {
            DictusTheme(themeMode = theme) { KeyboardNavigationBand(window) }
        }
        compose.waitForIdle()
        return window
    }

    private fun Window.hasDarkButtons() =
        WindowCompat.getInsetsController(this, decorView).isAppearanceLightNavigationBars

    @Test
    @Config(sdk = [30])
    @Suppress("DEPRECATION")
    fun `below Android 15 the bar takes the keyboard's colour, and follows a theme change`() {
        val window = showBand()
        assertEquals(DictusColors.LightBackground.toArgb(), window.navigationBarColor)
        assertTrue(window.hasDarkButtons())

        theme = ThemeMode.DARK
        compose.waitForIdle()

        assertEquals(DictusColors.Background.toArgb(), window.navigationBarColor)
        assertFalse(window.hasDarkButtons())
    }

    @Test
    @Config(sdk = [35])
    @Suppress("DEPRECATION")
    fun `from Android 15 the bar is clear over the keyboard's own band`() {
        val window = showBand()

        assertEquals(Color.TRANSPARENT, window.navigationBarColor)
        assertFalse(window.isNavigationBarContrastEnforced)
        assertTrue(window.hasDarkButtons())
    }
}
