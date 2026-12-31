package dev.pivisolutions.dictus.ime.bilingual

import androidx.datastore.preferences.core.mutablePreferencesOf
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import dev.pivisolutions.dictus.ime.language.KeyboardLayout
import dev.pivisolutions.dictus.ime.language.KeyboardLayoutPreference
import dev.pivisolutions.dictus.ime.language.SupportedLanguage.ENGLISH
import dev.pivisolutions.dictus.ime.language.SupportedLanguage.FRENCH
import dev.pivisolutions.dictus.ime.language.SupportedLanguage.GERMAN
import dev.pivisolutions.dictus.ime.language.SupportedLanguage.SPANISH
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The setting and its partner rule (#433 part 5), after iOS `KeyboardFeatureSettingsTests` (#1144). */
class BilingualAutocorrectSettingTest {

    /** iOS `testOnByDefaultFrenchIsBilingualFreshEnglishSpanishAndGermanAreNot`. */
    @Test
    fun `on by default, French is bilingual, a fresh English, Spanish and German are not`() {
        val preferences = mutablePreferencesOf()
        assertTrue(BilingualAutocorrectSetting.isEffective(preferences, FRENCH))
        assertFalse(BilingualAutocorrectSetting.isEffective(preferences, ENGLISH))
        assertFalse(BilingualAutocorrectSetting.isEffective(preferences, SPANISH))
        assertFalse(BilingualAutocorrectSetting.isEffective(preferences, GERMAN))
    }

    @Test
    fun `switched off, a French keyboard is monolingual`() {
        val preferences = mutablePreferencesOf(PreferenceKeys.KEYBOARD_BILINGUAL_AUTOCORRECT to false)
        assertFalse(BilingualAutocorrectSetting.isEffective(preferences, FRENCH))
    }

    @Test
    fun `a French keyboard's English needs no sign, Spanish and German have no partner`() {
        val preferences = mutablePreferencesOf()
        assertEquals(ENGLISH, BilingualAutocorrectSetting.partnerLanguage(preferences, FRENCH))
        assertNull(BilingualAutocorrectSetting.partnerLanguage(preferences, SPANISH))
        assertNull(BilingualAutocorrectSetting.partnerLanguage(preferences, GERMAN))
    }

    @Test
    fun `an English keyboard takes French only on a sign of French`() {
        assertNull(BilingualAutocorrectSetting.partnerLanguage(mutablePreferencesOf(), ENGLISH))

        val chosen = mutablePreferencesOf(PreferenceKeys.KEYBOARD_PARTNER_LANGUAGE to "fr")
        assertEquals(FRENCH, BilingualAutocorrectSetting.partnerLanguage(chosen, ENGLISH))

        val dictation = mutablePreferencesOf(PreferenceKeys.TRANSCRIPTION_LANGUAGE to "fr")
        assertEquals(FRENCH, BilingualAutocorrectSetting.partnerLanguage(dictation, ENGLISH))

        val layout = mutablePreferencesOf()
        KeyboardLayoutPreference.setLayout(layout, KeyboardLayout.AZERTY, FRENCH)
        assertEquals(FRENCH, BilingualAutocorrectSetting.partnerLanguage(layout, ENGLISH))
    }

    @Test
    fun `dictation that follows the keyboard is no sign, nor a partner equal to the keyboard`() {
        val preferences = mutablePreferencesOf(
            PreferenceKeys.TRANSCRIPTION_LANGUAGE to "follow",
            PreferenceKeys.KEYBOARD_PARTNER_LANGUAGE to "en",
        )
        assertNull(BilingualAutocorrectSetting.partnerLanguage(preferences, ENGLISH))
    }

    @Test
    fun `on an English keyboard with no sign the switch shows off, and turning it on chooses French`() {
        val preferences = mutablePreferencesOf()
        assertFalse(BilingualAutocorrectSetting.isEffective(preferences, ENGLISH))
        BilingualAutocorrectSetting.set(preferences, on = true, keyboard = ENGLISH)
        assertTrue(BilingualAutocorrectSetting.isEffective(preferences, ENGLISH))
        assertEquals("fr", preferences[PreferenceKeys.KEYBOARD_PARTNER_LANGUAGE])
    }

    @Test
    fun `turned on from a French keyboard, no partner is stored`() {
        val preferences = mutablePreferencesOf(PreferenceKeys.KEYBOARD_BILINGUAL_AUTOCORRECT to false)
        BilingualAutocorrectSetting.set(preferences, on = true, keyboard = FRENCH)
        assertTrue(BilingualAutocorrectSetting.isEffective(preferences, FRENCH))
        assertNull(preferences[PreferenceKeys.KEYBOARD_PARTNER_LANGUAGE])
    }
}
