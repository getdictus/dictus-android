package dev.pivisolutions.dictus.core.preferences

import androidx.datastore.preferences.core.preferencesOf
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The number row setting as the keyboard reads it (#135). */
class NumberRowSettingTest {
    private val visible = PreferenceKeys.DEBUG_NUMBER_ROW_VISIBLE to true

    /** Switch off: no row in Réglages and no row on the keyboard, even with the setting stored on. */
    @Test
    fun `with the debug switch off there is no row`() {
        assertFalse(NumberRowSetting.settingVisible(preferencesOf(), debuggable = true))
        assertFalse(NumberRowSetting.isEnabled(preferencesOf(), debuggable = true))
        assertFalse(
            "the setting is not read while hidden",
            NumberRowSetting.isEnabled(preferencesOf(PreferenceKeys.KEYBOARD_NUMBER_ROW to true), debuggable = true),
        )
    }

    /** Switch on: the setting decides, off when unset as on iOS. */
    @Test
    fun `with the debug switch on the setting decides, off by default`() {
        assertTrue(NumberRowSetting.settingVisible(preferencesOf(visible), debuggable = true))
        assertFalse("iOS's default", NumberRowSetting.isEnabled(preferencesOf(visible), debuggable = true))
        assertTrue(
            NumberRowSetting.isEnabled(preferencesOf(visible, PreferenceKeys.KEYBOARD_NUMBER_ROW to true), debuggable = true),
        )
    }

    /** A release build reads neither. */
    @Test
    fun `a release build never draws the row yet`() {
        val all = preferencesOf(visible, PreferenceKeys.KEYBOARD_NUMBER_ROW to true)
        assertFalse(NumberRowSetting.settingVisible(all, debuggable = false))
        assertFalse(NumberRowSetting.isEnabled(all, debuggable = false))
    }
}
