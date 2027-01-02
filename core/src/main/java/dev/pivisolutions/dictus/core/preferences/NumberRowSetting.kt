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
 */
object NumberRowSetting {
    /** iOS: `UserDefaults.bool` of a missing key, false. */
    const val DEFAULT = false

    /** Whether the user asked for the row (iOS `NumberRowPreference.isEnabled`): off when unset. */
    fun isEnabled(prefs: Preferences): Boolean = prefs[PreferenceKeys.KEYBOARD_NUMBER_ROW] ?: DEFAULT
}
