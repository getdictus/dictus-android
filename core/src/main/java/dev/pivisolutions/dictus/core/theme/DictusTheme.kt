package dev.pivisolutions.dictus.core.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Theme modes supported by Dictus.
 *
 * - DARK: Always use the dark color scheme (default, matches iOS original behavior).
 * - LIGHT: Always use the light color scheme.
 * - AUTO: Follow the system dark/light preference (isSystemInDarkTheme).
 */
enum class ThemeMode { DARK, LIGHT, AUTO }

/**
 * Custom Dictus color tokens that have no direct Material 3 equivalent.
 *
 * These colors vary between dark and light themes and are provided via
 * [LocalDictusColors] so that all UI composables respond to theme changes.
 *
 * WHY a separate data class (not more Material slots): Material 3 has a fixed
 * set of semantic color roles. Keyboard-specific colors (KeyBackground, KeyText)
 * and design-specific tokens (TextSecondary, BorderSubtle) don't map cleanly to
 * any Material role. A CompositionLocal keeps custom colors theme-aware without
 * misusing Material slots.
 */
@Immutable
data class DictusColorScheme(
    val textSecondary: Color,
    val borderSubtle: Color,
    val keyBackground: Color,
    val keyText: Color,
    val keySpecialBackground: Color,
    val iconBackground: Color,
    val returnActionBackground: Color,
    /** The shift key while shift is on, and while caps lock is on. */
    val shiftOnBackground: Color = DictusColors.Accent,
    val capsLockBackground: Color = DictusColors.AccentHighlight,
    /**
     * The color of a filled arrow drawn on the shift key while shift or caps lock is on, as iOS
     * draws `shift.fill`; null keeps the key's own label.
     */
    val shiftOnGlyph: Color? = null,
    /** The labels and glyphs on the keys and their popups; [keyText] unless the theme says otherwise. */
    val keyLabel: Color = keyText,
    /** A pressed key's background; null blends the resting color toward [keyText]. */
    val keyPressedBackground: Color? = null,
    /** Whether the keys cast a shadow. */
    val keyShadow: Boolean = true,
    /** Whether caps lock draws a line under the shift arrow. */
    val capsLockUnderline: Boolean = true,
)

/** Dark variant of custom Dictus colors. */
private val DictusDarkExtraColors = DictusColorScheme(
    textSecondary = DictusColors.TextSecondary,
    borderSubtle = DictusColors.BorderSubtle,
    keyBackground = DictusColors.KeyBackground,
    keyText = DictusColors.KeyText,
    keySpecialBackground = DictusColors.KeySpecialBackground,
    iconBackground = DictusColors.IconBackground,
    returnActionBackground = DictusColors.ReturnActionBlue,
)

/** Light variant of custom Dictus colors. */
private val DictusLightExtraColors = DictusColorScheme(
    textSecondary = DictusColors.LightTextSecondary,
    borderSubtle = DictusColors.LightBorderSubtle,
    keyBackground = DictusColors.LightKeyBackground,
    keyText = DictusColors.LightOnSurface,
    keySpecialBackground = DictusColors.LightKeySpecialBackground,
    iconBackground = DictusColors.LightBackground,
    returnActionBackground = DictusColors.LightReturnActionBlue,
)

/**
 * Light variant with the keys of the iOS light keyboard (#498): every key white, as on iOS, the
 * shift key included while shift or caps lock is on, with a filled black arrow; black labels;
 * `#E7E8EC` under a finger; no shadow; caps lock drawn as shift is, as on the iPhone.
 */
private val DictusLightIosKeyboardExtraColors = DictusLightExtraColors.copy(
    keyBackground = DictusColors.IosLightKeyBackground,
    keySpecialBackground = DictusColors.IosLightKeyBackground,
    shiftOnBackground = DictusColors.IosLightKeyBackground,
    capsLockBackground = DictusColors.IosLightKeyBackground,
    shiftOnGlyph = DictusColors.IosLightShiftGlyph,
    keyLabel = DictusColors.IosLightKeyLabel,
    keyPressedBackground = DictusColors.IosLightKeyPressedBackground,
    keyShadow = false,
    capsLockUnderline = false,
)

/**
 * CompositionLocal providing the current [DictusColorScheme].
 *
 * Access via `LocalDictusColors.current` inside any composable within [DictusTheme].
 */
val LocalDictusColors = staticCompositionLocalOf { DictusDarkExtraColors }

/**
 * Dictus dark color scheme using Material 3.
 *
 * Maps Dictus brand colors to Material 3 semantic roles:
 * - primary/onPrimary: accent blue for interactive elements
 * - background/surface: dark navy tones from the iOS design
 * - error: red used for recording state indicator
 * - tertiary: the highlight blue, so Material defaults that read it stay on the brand
 *   (Android has no smart mode, and no colour of its own for one)
 */
private val DictusDarkColorScheme = darkColorScheme(
    primary = DictusColors.Accent,
    onPrimary = Color.White,
    primaryContainer = DictusColors.AccentHighlight,
    background = DictusColors.Background,
    surface = DictusColors.Surface,
    onBackground = DictusColors.OnBackground,
    onSurface = DictusColors.OnSurface,
    error = DictusColors.Recording,
    tertiary = DictusColors.AccentHighlight,
)

/**
 * Dictus light color scheme using Material 3.
 *
 * Maps Dictus light palette tokens to Material 3 semantic roles.
 * Accent blue remains the same to preserve brand identity.
 */
private val DictusLightColorScheme = lightColorScheme(
    primary = DictusColors.Accent,
    onPrimary = Color.White,
    primaryContainer = DictusColors.AccentHighlight,
    background = DictusColors.LightBackground,
    surface = DictusColors.LightSurface,
    onBackground = DictusColors.LightOnBackground,
    onSurface = DictusColors.LightOnSurface,
    error = DictusColors.Recording,
    tertiary = DictusColors.AccentHighlight,
)

/** Light scheme on the board of the iOS light keyboard (#498), under the white keys. */
private val DictusLightIosKeyboardColorScheme = DictusLightColorScheme.copy(
    background = DictusColors.IosLightKeyboardBackground,
)

/**
 * The custom colors of a theme. [iosLightKeyboard] changes the light theme only, and only on the
 * keyboard: its keys and board take the iOS light keyboard's colors (#498).
 */
fun dictusExtraColors(useDark: Boolean, iosLightKeyboard: Boolean): DictusColorScheme = when {
    useDark -> DictusDarkExtraColors
    iosLightKeyboard -> DictusLightIosKeyboardExtraColors
    else -> DictusLightExtraColors
}

/** The Material scheme of a theme, with the same [iosLightKeyboard] rule as [dictusExtraColors]. */
internal fun dictusColorScheme(useDark: Boolean, iosLightKeyboard: Boolean): ColorScheme = when {
    useDark -> DictusDarkColorScheme
    iosLightKeyboard -> DictusLightIosKeyboardColorScheme
    else -> DictusLightColorScheme
}

/**
 * Dictus application theme.
 *
 * Wraps content in Material 3 theming with the appropriate color scheme
 * based on the requested ThemeMode. Also provides [LocalDictusColors] so
 * custom Dictus color tokens respond to theme changes.
 *
 * @param themeMode The desired theme mode. Defaults to DARK for backward compatibility.
 * @param iosLightKeyboard The keyboard's debug switch for the iOS light keyboard colors (#498).
 *   Acts in the light theme only; the app's screens never pass it.
 * @param content The composable content to wrap with the theme.
 */
@Composable
fun DictusTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    iosLightKeyboard: Boolean = false,
    content: @Composable () -> Unit,
) {
    val useDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.AUTO -> isSystemInDarkTheme()
    }

    CompositionLocalProvider(LocalDictusColors provides dictusExtraColors(useDark, iosLightKeyboard)) {
        MaterialTheme(
            colorScheme = dictusColorScheme(useDark, iosLightKeyboard),
            typography = DictusTypography,
            content = content,
        )
    }
}
