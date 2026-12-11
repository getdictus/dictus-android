package dev.pivisolutions.dictus.ime.language

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys

/**
 * Atomically advances the keyboard language. The layout follows the new language's own one
 * (#134) through [KeyboardLayoutPreference.activate]; ASR remains independent.
 *
 * Only the active languages take part (#486, [ActiveKeyboardLanguages]); with a single one the
 * language stays where it is. [debuggable] gates that list, as every debug switch.
 */
suspend fun cycleKeyboardLanguage(
    dataStore: DataStore<Preferences>,
    debuggable: Boolean = false,
): SupportedLanguage {
    var selected = SupportedLanguage.FRENCH
    dataStore.edit { preferences ->
        val next = ActiveKeyboardLanguages.next(preferences, debuggable)
        selected = next ?: SupportedLanguage.fromCodeOrDefault(preferences[PreferenceKeys.KEYBOARD_LANGUAGE])
        if (next != null) KeyboardLayoutPreference.activate(preferences, next)
    }
    return selected
}
