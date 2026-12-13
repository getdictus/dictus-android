package dev.pivisolutions.dictus.ime.language

import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.preferencesOf
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The keyboard panel's state and choices (#191), iOS `KeyboardPanelView`. */
class KeyboardPanelStateTest {

    @Test
    fun `the switch is off when unset, and in a build that is not debuggable`() {
        assertFalse(KeyboardPanelState.isEnabled(preferencesOf(), debuggable = true))
        val on = preferencesOf(PreferenceKeys.DEBUG_KEYBOARD_PANEL to true)
        assertFalse(KeyboardPanelState.isEnabled(on, debuggable = false))
        assertTrue(KeyboardPanelState.isEnabled(on, debuggable = true))
    }

    @Test
    fun `every language is listed with its layout and only the active one is checked`() {
        val preferences = preferencesOf(
            PreferenceKeys.KEYBOARD_LANGUAGE to "es",
            PreferenceKeys.KEYBOARD_LAYOUTS_BY_LANGUAGE to setOf("fr=qwerty"),
        )

        val state = KeyboardPanelState.of(preferences, debuggable = true)

        assertEquals(
            listOf(
                KeyboardPanelRow(SupportedLanguage.FRENCH, KeyboardLayout.QWERTY, isActive = false),
                KeyboardPanelRow(SupportedLanguage.ENGLISH, KeyboardLayout.QWERTY, isActive = false),
                KeyboardPanelRow(SupportedLanguage.SPANISH, KeyboardLayout.QWERTY, isActive = true),
                KeyboardPanelRow(SupportedLanguage.GERMAN, KeyboardLayout.QWERTZ, isActive = false),
            ),
            state.rows,
        )
    }

    /** #486: with « Langues actives » on, the panel lists the checked languages only. */
    @Test
    fun `with the active languages list on, only the checked languages are listed`() {
        val preferences = preferencesOf(
            PreferenceKeys.DEBUG_LAYOUT_PICKER_VISIBLE to true,
            PreferenceKeys.KEYBOARD_ACTIVE_LANGUAGES to setOf("fr", "de"),
            PreferenceKeys.KEYBOARD_LANGUAGE to "fr",
        )

        val listed = KeyboardPanelState.of(preferences, debuggable = true).rows.map { it.language }

        assertEquals(listOf(SupportedLanguage.FRENCH, SupportedLanguage.GERMAN), listed)
        // Its switch off, or a release build: the stored list is ignored.
        assertEquals(SupportedLanguage.entries, KeyboardPanelState.of(preferences, debuggable = false).rows.map { it.language })
    }

    /** Réglages can activate an unchecked language: the panel still shows it, checked. */
    @Test
    fun `an unchecked active language is still listed and checked`() {
        val preferences = preferencesOf(
            PreferenceKeys.DEBUG_LAYOUT_PICKER_VISIBLE to true,
            PreferenceKeys.KEYBOARD_ACTIVE_LANGUAGES to setOf("fr", "de"),
            PreferenceKeys.KEYBOARD_LANGUAGE to "en",
        )

        val rows = KeyboardPanelState.of(preferences, debuggable = true).rows

        assertEquals(listOf(SupportedLanguage.FRENCH, SupportedLanguage.ENGLISH, SupportedLanguage.GERMAN), rows.map { it.language })
        assertEquals(SupportedLanguage.ENGLISH, rows.single { it.isActive }.language)
    }

    @Test
    fun `choosing a language moves the check and applies that language's layout`() {
        val preferences = mutablePreferencesOf(
            PreferenceKeys.KEYBOARD_LANGUAGE to "fr",
            PreferenceKeys.KEYBOARD_LAYOUT to "azerty",
            PreferenceKeys.HAS_COMPLETED_ONBOARDING to true,
        )

        assertTrue(KeyboardPanelState.selectLanguage(preferences, SupportedLanguage.GERMAN))

        assertEquals("de", preferences[PreferenceKeys.KEYBOARD_LANGUAGE])
        assertEquals("qwertz", preferences[PreferenceKeys.KEYBOARD_LAYOUT])
        val checked = KeyboardPanelState.of(preferences, debuggable = true).rows.single { it.isActive }
        assertEquals(SupportedLanguage.GERMAN, checked.language)
    }

    @Test
    fun `choosing the active language again writes nothing`() {
        val preferences = mutablePreferencesOf(PreferenceKeys.KEYBOARD_LANGUAGE to "en")
        val before = preferences.toPreferences()

        assertFalse(KeyboardPanelState.selectLanguage(preferences, SupportedLanguage.ENGLISH))
        assertEquals(before, preferences.toPreferences())
    }

    @Test
    fun `a pill on another row changes that language's layout and leaves the keyboard alone`() {
        val preferences = mutablePreferencesOf(
            PreferenceKeys.KEYBOARD_LANGUAGE to "fr",
            PreferenceKeys.KEYBOARD_LAYOUT to "azerty",
            PreferenceKeys.HAS_COMPLETED_ONBOARDING to true,
        )

        KeyboardPanelState.selectLayout(preferences, KeyboardLayout.AZERTY, SupportedLanguage.ENGLISH)

        assertEquals("fr", preferences[PreferenceKeys.KEYBOARD_LANGUAGE])
        assertEquals("azerty", preferences[PreferenceKeys.KEYBOARD_LAYOUT])
        val english = KeyboardPanelState.of(preferences, debuggable = true).rows.single { it.language == SupportedLanguage.ENGLISH }
        assertEquals(KeyboardLayout.AZERTY, english.layout)
        // The next time English is chosen, it comes with AZERTY.
        KeyboardPanelState.selectLanguage(preferences, SupportedLanguage.ENGLISH)
        assertEquals("azerty", preferences[PreferenceKeys.KEYBOARD_LAYOUT])
    }

    @Test
    fun `a pill on the active row redraws the keyboard on that layout`() {
        val preferences = mutablePreferencesOf(PreferenceKeys.KEYBOARD_LANGUAGE to "de")

        KeyboardPanelState.selectLayout(preferences, KeyboardLayout.QWERTY, SupportedLanguage.GERMAN)

        assertEquals("qwerty", preferences[PreferenceKeys.KEYBOARD_LAYOUT])
        assertEquals(KeyboardLayout.QWERTY, KeyboardLayoutPreference.activeLayout(preferences))
    }

    /** iOS: tapping the filled pill still records the choice, so a new default does not move it. */
    @Test
    fun `tapping the inherited layout's pill stores it as a choice`() {
        val preferences = mutablePreferencesOf(PreferenceKeys.KEYBOARD_LANGUAGE to "fr")
        assertTrue(KeyboardLayoutPreference.isInherited(preferences, SupportedLanguage.GERMAN))

        KeyboardPanelState.selectLayout(preferences, KeyboardLayout.QWERTZ, SupportedLanguage.GERMAN)

        assertEquals(KeyboardLayout.QWERTZ, KeyboardLayoutPreference.explicitLayout(preferences, SupportedLanguage.GERMAN))
    }
}
