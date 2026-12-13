package dev.pivisolutions.dictus.ui

import android.os.Build
import android.view.Window
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat

/**
 * Whether the system bars need dark icons over [background], the screen colour of the Dictus
 * theme: dark icons on a light screen, light icons on a dark one (#526).
 */
internal fun systemBarsNeedDarkIcons(background: Color): Boolean = background.luminance() > 0.5f

/**
 * Sets the status and navigation bars from the Dictus theme, not from Android's day / night mode.
 *
 * WHY: the window theme is `Theme.AppCompat.NoActionBar`, a dark theme, so Android drew light
 * status bar icons and a dark 3-button scrim whatever the Dictus theme was. From Android 15
 * (targetSdk 35+, edge to edge) the bars are transparent over the app, which left white icons on
 * the light theme's background (#526).
 *
 * Android 15+: only the icon appearance is set; the system ignores bar colours there and draws
 * its own 3-button scrim, light or dark to match the icons. Below 15 the window still lays out
 * between opaque bars, so they are painted with [background] and the layout does not move.
 */
internal fun Window.applyDictusSystemBars(background: Color) {
    val darkIcons = systemBarsNeedDarkIcons(background)
    WindowCompat.getInsetsController(this, decorView).apply {
        isAppearanceLightStatusBars = darkIcons
        isAppearanceLightNavigationBars = darkIcons
    }
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
        @Suppress("DEPRECATION")
        statusBarColor = background.toArgb()
        @Suppress("DEPRECATION")
        navigationBarColor = background.toArgb()
    }
}
