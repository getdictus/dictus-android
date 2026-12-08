package dev.pivisolutions.dictus.core.preferences

import androidx.datastore.preferences.core.Preferences

/**
 * The number row setting as the keyboard and Réglages read it (#135), after iOS
 * `NumberRowPreference` (getdictus/dictus-ios develop d526f3bf,
 * DictusCore/Sources/DictusCore/NumberRowPreference.swift:27-43): one value for every language and
 * layout, off when unset, so an install that never saw the feature keeps its keyboard.
 *
 * This says whether the user asked for the row, not whether it is drawn: landscape never draws it,
 * as on iOS. That half lives with the geometry, in the keyboard's `KeyboardSizing`.
 *
 * WHY behind [PreferenceKeys.DEBUG_NUMBER_ROW_VISIBLE]: the row waits for Pierre to try it on his
 * phone. Until that switch is on, there is no row in Réglages and no row on the keyboard, whatever
 * [PreferenceKeys.KEYBOARD_NUMBER_ROW] holds. Release builds read neither.
 */
object NumberRowSetting {
    /** iOS: `UserDefaults.bool` of a missing key, false. */
    const val DEFAULT = false

    /** Whether Réglages › Clavier shows the switch, and it acts. Debuggable builds only. */
    fun settingVisible(prefs: Preferences, debuggable: Boolean): Boolean =
        debuggable && prefs[PreferenceKeys.DEBUG_NUMBER_ROW_VISIBLE] == true

    /** The « Rangée de chiffres » switch as stored: off when unset. */
    fun stored(prefs: Preferences): Boolean = prefs[PreferenceKeys.KEYBOARD_NUMBER_ROW] ?: DEFAULT

    /** Whether the user asked for the row (iOS `NumberRowPreference.isEnabled`). */
    fun isEnabled(prefs: Preferences, debuggable: Boolean): Boolean =
        settingVisible(prefs, debuggable) && stored(prefs)
}
