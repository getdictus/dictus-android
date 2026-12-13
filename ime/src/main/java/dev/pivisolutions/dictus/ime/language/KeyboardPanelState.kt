package dev.pivisolutions.dictus.ime.language

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys

/** One row of the keyboard panel: a language, the layout it types on, and whether it is the active one. */
data class KeyboardPanelRow(
    val language: SupportedLanguage,
    val layout: KeyboardLayout,
    val isActive: Boolean,
)

/**
 * What the keyboard panel (#191) shows, read from the preferences, and the two choices it writes.
 * Ported from iOS `KeyboardPanelView` (develop): a list of languages, the active one checked, and
 * on each row one pill per [KeyboardLayout] that sets that language's layout (iOS #272).
 *
 * WHY no mirrored copy of the state, unlike iOS: iOS mirrors the App Group so the checkmark moves
 * before its ~200 ms key grid rebuild. Here the panel draws straight from the DataStore flow, which
 * emits the edit at once, and the key grid is hidden under the panel anyway.
 *
 * WHY the rows are the « Langues actives » ones (#486): with its debug switch on, the user has said
 * which languages they type in; the panel lists only those. Off, every language, as iOS does.
 * The active language is always listed, even unchecked (Réglages › « Langue du clavier » can pick
 * one), so the panel always shows which language the keyboard types in.
 */
data class KeyboardPanelState(val rows: List<KeyboardPanelRow>) {

    companion object {

        /**
         * The debug switch [PreferenceKeys.DEBUG_KEYBOARD_PANEL]: off when unset, and off in a build
         * that is not debuggable. Off, a tap on ☰ cycles the language as before #191.
         */
        fun isEnabled(preferences: Preferences, debuggable: Boolean): Boolean =
            debuggable && preferences[PreferenceKeys.DEBUG_KEYBOARD_PANEL] == true

        /** The panel as [preferences] describe it, in registry order. */
        fun of(preferences: Preferences, debuggable: Boolean): KeyboardPanelState {
            val active = KeyboardLayoutPreference.activeLanguage(preferences)
            val listed = ActiveKeyboardLanguages.cycle(preferences, debuggable)
            return KeyboardPanelState(
                SupportedLanguage.entries.filter { it in listed || it == active }.map { language ->
                    KeyboardPanelRow(
                        language = language,
                        layout = KeyboardLayoutPreference.layout(preferences, language),
                        isActive = language == active,
                    )
                },
            )
        }

        /**
         * Makes [language] the keyboard language, its own layout with it. Re-selecting the active
         * language writes nothing and returns false: iOS skips it too, a rebuild for no change.
         */
        fun selectLanguage(preferences: MutablePreferences, language: SupportedLanguage): Boolean {
            if (KeyboardLayoutPreference.activeLanguage(preferences) == language) return false
            KeyboardLayoutPreference.activate(preferences, language)
            return true
        }

        /**
         * Sets [language]'s layout, whether or not it is the active language.
         *
         * WHY written even when the pill is already filled (iOS `selectLayout`): the pill shows the
         * effective layout, which may be the inherited default. Tapping it is a choice, and it must
         * stop the language following a future change of default.
         */
        fun selectLayout(preferences: MutablePreferences, layout: KeyboardLayout, language: SupportedLanguage) {
            KeyboardLayoutPreference.setLayout(preferences, layout, language)
        }
    }
}
