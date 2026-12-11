package dev.pivisolutions.dictus.ime.language

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class KeyboardLanguageCyclerTest {
    @get:Rule val tempFolder = TemporaryFolder()

    @Test
    fun `cycle persists registry order while preserving transcription language`() = runTest {
        val store = store("cycle")
        store.edit { preferences ->
            preferences[PreferenceKeys.KEYBOARD_LANGUAGE] = "fr"
            preferences[PreferenceKeys.KEYBOARD_LAYOUT] = "azerty"
            preferences[PreferenceKeys.TRANSCRIPTION_LANGUAGE] = "de"
        }

        assertEquals(SupportedLanguage.ENGLISH, cycleKeyboardLanguage(store))
        assertEquals(SupportedLanguage.SPANISH, cycleKeyboardLanguage(store))
        assertEquals(SupportedLanguage.GERMAN, cycleKeyboardLanguage(store))
        assertEquals(SupportedLanguage.FRENCH, cycleKeyboardLanguage(store))

        val persisted = store.data.first()
        assertEquals("fr", persisted[PreferenceKeys.KEYBOARD_LANGUAGE])
        assertEquals("azerty", persisted[PreferenceKeys.KEYBOARD_LAYOUT])
        assertEquals("de", persisted[PreferenceKeys.TRANSCRIPTION_LANGUAGE])
    }

    /** #134: each step of the bar's cycle lands on that language's own layout. */
    @Test
    fun `cycle applies each language's layout and mirrors it to the legacy key`() = runTest {
        val store = store("layouts")
        store.edit { preferences ->
            preferences[PreferenceKeys.KEYBOARD_LANGUAGE] = "fr"
            preferences[PreferenceKeys.KEYBOARD_LAYOUT] = "azerty"
            preferences[PreferenceKeys.HAS_COMPLETED_ONBOARDING] = true
        }
        val seen = mutableListOf<Pair<SupportedLanguage, KeyboardLayout>>()
        repeat(4) {
            val language = cycleKeyboardLanguage(store)
            val preferences = store.data.first()
            val layout = KeyboardLayoutPreference.activeLayout(preferences)
            seen += language to layout
            assertEquals(layout.persistedValue, preferences[PreferenceKeys.KEYBOARD_LAYOUT])
        }

        assertEquals(
            listOf(
                SupportedLanguage.ENGLISH to KeyboardLayout.QWERTY,
                SupportedLanguage.SPANISH to KeyboardLayout.QWERTY,
                SupportedLanguage.GERMAN to KeyboardLayout.QWERTZ,
                SupportedLanguage.FRENCH to KeyboardLayout.AZERTY,
            ),
            seen,
        )
    }

    /** The freeze belongs to the language the user was typing on, not the one they switch to. */
    @Test
    fun `cycle migrates before moving the language`() = runTest {
        val store = store("migrate")
        store.edit { preferences ->
            preferences[PreferenceKeys.KEYBOARD_LANGUAGE] = "fr"
            preferences[PreferenceKeys.KEYBOARD_LAYOUT] = "qwerty"
        }

        cycleKeyboardLanguage(store)

        val preferences = store.data.first()
        assertEquals(
            KeyboardLayout.QWERTY,
            KeyboardLayoutPreference.explicitLayout(preferences, SupportedLanguage.FRENCH),
        )
        assertTrue(KeyboardLayoutPreference.isInherited(preferences, SupportedLanguage.ENGLISH))
    }

    /** #486: with « Langues actives » visible, ☰ skips the unchecked languages. */
    @Test
    fun `cycle visits only the active languages once the list is visible`() = runTest {
        val store = store("active")
        store.edit { preferences ->
            preferences[PreferenceKeys.DEBUG_LAYOUT_PICKER_VISIBLE] = true
            preferences[PreferenceKeys.KEYBOARD_LANGUAGE] = "fr"
            preferences[PreferenceKeys.KEYBOARD_ACTIVE_LANGUAGES] = setOf("fr", "de")
        }

        assertEquals(SupportedLanguage.GERMAN, cycleKeyboardLanguage(store, debuggable = true))
        assertEquals("qwertz", store.data.first()[PreferenceKeys.KEYBOARD_LAYOUT])
        assertEquals(SupportedLanguage.FRENCH, cycleKeyboardLanguage(store, debuggable = true))
    }

    /** #486: a single active language, and a tap on ☰ changes nothing. */
    @Test
    fun `cycle with a single active language leaves the language and layout alone`() = runTest {
        val store = store("single")
        store.edit { preferences ->
            preferences[PreferenceKeys.DEBUG_LAYOUT_PICKER_VISIBLE] = true
            preferences[PreferenceKeys.KEYBOARD_LANGUAGE] = "en"
            preferences[PreferenceKeys.KEYBOARD_LAYOUT] = "qwerty"
            preferences[PreferenceKeys.KEYBOARD_ACTIVE_LANGUAGES] = setOf("en")
        }
        val before = store.data.first()

        assertEquals(SupportedLanguage.ENGLISH, cycleKeyboardLanguage(store, debuggable = true))
        assertEquals(before, store.data.first())
    }

    /** #486, switch off: the stored list is ignored and the cycle is develop's, every language. */
    @Test
    fun `cycle ignores the active languages while the debug switch is off`() = runTest {
        val store = store("switchOff")
        store.edit { preferences ->
            preferences[PreferenceKeys.KEYBOARD_LANGUAGE] = "fr"
            preferences[PreferenceKeys.KEYBOARD_ACTIVE_LANGUAGES] = setOf("fr")
        }

        val visited = (1..4).map { cycleKeyboardLanguage(store, debuggable = true) }

        assertEquals(
            listOf(SupportedLanguage.ENGLISH, SupportedLanguage.SPANISH, SupportedLanguage.GERMAN, SupportedLanguage.FRENCH),
            visited,
        )
    }

    private fun TestScope.store(name: String) = PreferenceDataStoreFactory.create(
        scope = TestScope(UnconfinedTestDispatcher(testScheduler)),
        produceFile = { File(tempFolder.root, "$name.preferences_pb") },
    )
}
