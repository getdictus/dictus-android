package dev.pivisolutions.dictus.core.preferences

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The number row setting as the keyboard and Réglages read it, in every build (#135). */
class NumberRowSettingTest {

    @Test
    fun `off when unset, as on iOS, then the stored value decides`() {
        assertEquals("keyboard_number_row", PreferenceKeys.KEYBOARD_NUMBER_ROW.name)
        assertFalse(NumberRowSetting.isEnabled(preferencesOf()))
        assertTrue(NumberRowSetting.isEnabled(preferencesOf(PreferenceKeys.KEYBOARD_NUMBER_ROW to true)))
        assertFalse(NumberRowSetting.isEnabled(preferencesOf(PreferenceKeys.KEYBOARD_NUMBER_ROW to false)))
    }

    /** The debug switch of earlier builds, spelled out as they stored it. */
    @Test
    fun `the retired debug switch changes nothing`() {
        val retired = booleanPreferencesKey("debug_number_row_visible")
        assertFalse(NumberRowSetting.isEnabled(preferencesOf(retired to true)))
        assertTrue(NumberRowSetting.isEnabled(preferencesOf(retired to false, PreferenceKeys.KEYBOARD_NUMBER_ROW to true)))
    }
}
