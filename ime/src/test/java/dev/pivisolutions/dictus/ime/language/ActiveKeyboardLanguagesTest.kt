package dev.pivisolutions.dictus.ime.language

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** « Langues actives » (#486): which languages a tap on ☰ cycles through. */
class ActiveKeyboardLanguagesTest {

    @Test
    fun `every language is checked when nothing is stored`() {
        val preferences = mutablePreferencesOf()

        assertEquals(SupportedLanguage.entries, ActiveKeyboardLanguages.checked(preferences))
    }

    @Test
    fun `an empty or unreadable stored set still reads as every language`() {
        val empty = mutablePreferencesOf(PreferenceKeys.KEYBOARD_ACTIVE_LANGUAGES to emptySet<String>())
        val garbage = mutablePreferencesOf(PreferenceKeys.KEYBOARD_ACTIVE_LANGUAGES to setOf("xx", ""))

        assertEquals(SupportedLanguage.entries, ActiveKeyboardLanguages.checked(empty))
        assertEquals(SupportedLanguage.entries, ActiveKeyboardLanguages.checked(garbage))
    }

    @Test
    fun `the last checked language cannot be unchecked`() {
        val preferences = pickerOn()
        SupportedLanguage.entries.forEach { ActiveKeyboardLanguages.setChecked(preferences, it, checked = false) }

        assertEquals(listOf(SupportedLanguage.GERMAN), ActiveKeyboardLanguages.checked(preferences))
        assertEquals(setOf("de"), preferences[PreferenceKeys.KEYBOARD_ACTIVE_LANGUAGES])
    }

    @Test
    fun `checking a language back keeps registry order`() {
        val preferences = pickerOn()
        ActiveKeyboardLanguages.setChecked(preferences, SupportedLanguage.ENGLISH, checked = false)
        ActiveKeyboardLanguages.setChecked(preferences, SupportedLanguage.ENGLISH, checked = true)

        assertEquals(SupportedLanguage.entries, ActiveKeyboardLanguages.checked(preferences))
    }

    @Test
    fun `the cycle visits only the checked languages`() {
        val preferences = pickerOn(language = "fr")
        ActiveKeyboardLanguages.setChecked(preferences, SupportedLanguage.ENGLISH, checked = false)
        ActiveKeyboardLanguages.setChecked(preferences, SupportedLanguage.SPANISH, checked = false)

        val visited = (1..4).map {
            val next = ActiveKeyboardLanguages.next(preferences, DEBUGGABLE)!!
            KeyboardLayoutPreference.activate(preferences, next)
            next
        }

        assertEquals(
            listOf(SupportedLanguage.GERMAN, SupportedLanguage.FRENCH, SupportedLanguage.GERMAN, SupportedLanguage.FRENCH),
            visited,
        )
    }

    @Test
    fun `a single checked language leaves nothing to move to`() {
        val preferences = pickerOn(language = "en")
        listOf(SupportedLanguage.FRENCH, SupportedLanguage.SPANISH, SupportedLanguage.GERMAN)
            .forEach { ActiveKeyboardLanguages.setChecked(preferences, it, checked = false) }

        assertNull(ActiveKeyboardLanguages.next(preferences, DEBUGGABLE))
    }

    @Test
    fun `unchecking the active language moves the keyboard to the first checked one`() {
        val preferences = pickerOn(language = "fr")
        ActiveKeyboardLanguages.setChecked(preferences, SupportedLanguage.ENGLISH, checked = false)
        ActiveKeyboardLanguages.setChecked(preferences, SupportedLanguage.FRENCH, checked = false)

        assertEquals(SupportedLanguage.SPANISH, KeyboardLayoutPreference.activeLanguage(preferences))
        // The legacy mirror follows, as for any language change (#134).
        assertEquals("qwerty", preferences[PreferenceKeys.KEYBOARD_LAYOUT])
    }

    @Test
    fun `unchecking another language leaves the active one alone`() {
        val preferences = pickerOn(language = "de")
        ActiveKeyboardLanguages.setChecked(preferences, SupportedLanguage.FRENCH, checked = false)

        assertEquals(SupportedLanguage.GERMAN, KeyboardLayoutPreference.activeLanguage(preferences))
    }

    @Test
    fun `switch off - the stored list has no effect and the cycle is develop's`() {
        SupportedLanguage.entries.forEach { language ->
            val preferences = mutablePreferencesOf(
                PreferenceKeys.KEYBOARD_LANGUAGE to language.code,
                PreferenceKeys.KEYBOARD_ACTIVE_LANGUAGES to setOf(language.code),
            )

            assertFalse(ActiveKeyboardLanguages.pickerVisible(preferences, DEBUGGABLE))
            assertEquals(SupportedLanguage.entries, ActiveKeyboardLanguages.cycle(preferences, DEBUGGABLE))
            // develop: SupportedLanguage.next(), whatever the list holds.
            assertEquals(language.next(), ActiveKeyboardLanguages.next(preferences, DEBUGGABLE))
        }
    }

    @Test
    fun `a release build reads neither the switch nor the list`() {
        val preferences = pickerOn(language = "fr")
        preferences[PreferenceKeys.KEYBOARD_ACTIVE_LANGUAGES] = setOf("fr")

        assertFalse(ActiveKeyboardLanguages.pickerVisible(preferences, debuggable = false))
        assertEquals(SupportedLanguage.ENGLISH, ActiveKeyboardLanguages.next(preferences, debuggable = false))
        assertTrue(ActiveKeyboardLanguages.pickerVisible(preferences, DEBUGGABLE))
    }

    private fun pickerOn(language: String = "fr"): MutablePreferences = mutablePreferencesOf(
        PreferenceKeys.DEBUG_LAYOUT_PICKER_VISIBLE to true,
        PreferenceKeys.KEYBOARD_LANGUAGE to language,
    )

    private companion object {
        const val DEBUGGABLE = true
    }
}
