package dev.pivisolutions.dictus.ime.language

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys

/**
 * The keyboard languages a tap on ☰ cycles through (#486), chosen in Réglages › Clavier ›
 * « Langues actives ». No iOS counterpart: iOS develop (45717ecd) picks the language and the layout
 * from the ☰ panel and has no list of active languages.
 *
 * WHY languages, not layouts: ☰ cycles keyboard languages and each language brings its own layout
 * (#134), so two languages may share QWERTY. Checking languages is what decides what ☰ shows.
 *
 * WHY absence means every language: an install that never opened the list keeps the full cycle.
 *
 * WHY behind [PreferenceKeys.DEBUG_LAYOUT_PICKER_VISIBLE]: the list waits for Pierre to try it on
 * his phone. Until that switch is on, ☰ cycles every language whatever
 * [PreferenceKeys.KEYBOARD_ACTIVE_LANGUAGES] holds. Release builds read neither.
 */
object ActiveKeyboardLanguages {

    /** Whether Réglages › Clavier shows « Langues actives », and the list acts. Debuggable builds only. */
    fun pickerVisible(preferences: Preferences, debuggable: Boolean): Boolean =
        debuggable && preferences[PreferenceKeys.DEBUG_LAYOUT_PICKER_VISIBLE] == true

    /**
     * The checked languages as stored, in registry order. Every language when unset, and when
     * nothing stored is readable, so the list never reads as empty.
     */
    fun checked(preferences: Preferences): List<SupportedLanguage> {
        val codes = preferences[PreferenceKeys.KEYBOARD_ACTIVE_LANGUAGES] ?: return SupportedLanguage.entries
        return SupportedLanguage.entries.filter { it.code in codes }.ifEmpty { SupportedLanguage.entries }
    }

    /** The languages ☰ cycles through: the checked ones once the list is visible, else all of them. */
    fun cycle(preferences: Preferences, debuggable: Boolean): List<SupportedLanguage> =
        if (pickerVisible(preferences, debuggable)) checked(preferences) else SupportedLanguage.entries

    /**
     * The language a tap on ☰ moves to: the next one of [cycle] after the active language, in
     * registry order, wrapping. Null when there is none to move to (a single active language).
     */
    fun next(preferences: Preferences, debuggable: Boolean): SupportedLanguage? {
        val cycle = cycle(preferences, debuggable)
        val current = KeyboardLayoutPreference.activeLanguage(preferences)
        val entries = SupportedLanguage.entries
        return (1 until entries.size)
            .map { step -> entries[(current.ordinal + step) % entries.size] }
            .firstOrNull { it in cycle }
    }

    /**
     * Checks or unchecks [language]. The last checked language cannot be unchecked: the call does
     * nothing. Unchecking the active language moves the keyboard to the first checked one.
     */
    fun setChecked(preferences: MutablePreferences, language: SupportedLanguage, checked: Boolean) {
        val current = checked(preferences)
        val updated = if (checked) {
            SupportedLanguage.entries.filter { it in current || it == language }
        } else {
            current - language
        }
        if (updated.isEmpty()) return
        preferences[PreferenceKeys.KEYBOARD_ACTIVE_LANGUAGES] = updated.map { it.code }.toSet()
        if (KeyboardLayoutPreference.activeLanguage(preferences) !in updated) {
            KeyboardLayoutPreference.activate(preferences, updated.first())
        }
    }
}
