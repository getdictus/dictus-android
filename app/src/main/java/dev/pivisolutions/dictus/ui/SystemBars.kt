package dev.pivisolutions.dictus.ui

import android.os.Build
import android.view.Window
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat
import dev.pivisolutions.dictus.core.theme.applyDictusNavigationBar
import dev.pivisolutions.dictus.core.theme.systemBarsNeedDarkIcons

/**
 * Sets the status and navigation bars from the Dictus theme, not from Android's day / night mode.
 *
 * WHY: the window theme is `Theme.AppCompat.NoActionBar`, a dark theme with light status bar
 * icons and an opaque dark navigation bar colour. From Android 15 (targetSdk 35+, edge to edge)
 * the status bar is transparent over the app, which left white icons on the light theme's
 * background, and the navigation bar colour is turned into a grey scrim over the app. SystemUI
 * then treats the bar as opaque and keeps its own button colour, whatever the app asks (#526).
 *
 * Android 15+: the navigation bar is made transparent with no scrim, so the app's background
 * shows behind the buttons, as in Google Messages, and the icons follow the appearance set here.
 * Below 15 the window still lays out between opaque bars, so they are painted with [background]
 * and the layout does not move.
 */
internal fun Window.applyDictusSystemBars(background: Color) {
    WindowCompat.getInsetsController(this, decorView).isAppearanceLightStatusBars =
        systemBarsNeedDarkIcons(background)
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
        @Suppress("DEPRECATION")
        statusBarColor = background.toArgb()
    }
    applyDictusNavigationBar(background)
}
