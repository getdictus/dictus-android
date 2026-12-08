package dev.pivisolutions.dictus.ime.ui

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * The colors of the iOS light keyboard (#498): in the light theme, white keys and darker special
 * keys on a darker board, so each key stands out from the board. Off unless its debug switch is on
 * in a debuggable build ([dev.pivisolutions.dictus.core.preferences.PreferenceKeys.DEBUG_LIGHT_KEYBOARD_IOS_COLORS]).
 */
val LocalLightKeyboardIosColors = staticCompositionLocalOf { false }
