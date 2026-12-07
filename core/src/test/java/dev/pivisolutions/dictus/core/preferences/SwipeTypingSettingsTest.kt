package dev.pivisolutions.dictus.core.preferences

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.preferencesOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Swipe typing's settings as the keyboard reads them (#432, PR 8). */
class SwipeTypingSettingsTest {
    private fun typing(prefs: Preferences, debuggable: Boolean = true) = SwipeTypingSettings.swipeTyping(prefs, debuggable)
    private fun trail(prefs: Preferences, debuggable: Boolean = true) = SwipeTypingSettings.swipeTrail(prefs, debuggable)

    /** Switch off: develop's keyboard, the developer's switches alone deciding, off when unset. */
    @Test
    fun `with the setting hidden the debug switches decide as before`() {
        assertFalse(typing(preferencesOf()))
        assertFalse(trail(preferencesOf()))
        assertFalse(SwipeTypingSettings.settingVisible(preferencesOf(), debuggable = true))
        assertTrue(typing(preferencesOf(PreferenceKeys.DEBUG_SWIPE_TYPING to true)))
        assertTrue(trail(preferencesOf(PreferenceKeys.DEBUG_SWIPE_TRAIL to true)))
        assertFalse(
            "the settings are not read while hidden",
            typing(preferencesOf(PreferenceKeys.KEYBOARD_SWIPE_TYPING to true)),
        )
        assertFalse(trail(preferencesOf(PreferenceKeys.KEYBOARD_SWIPE_TRAIL to true)))
    }

    /** Switch on: the rows decide, on when unset as on iOS, and the debug switches no longer count. */
    @Test
    fun `with the setting visible the rows decide, on by default`() {
        val visible = PreferenceKeys.DEBUG_SWIPE_SETTING_VISIBLE to true
        assertTrue(SwipeTypingSettings.settingVisible(preferencesOf(visible), debuggable = true))
        assertTrue("iOS's default", typing(preferencesOf(visible)))
        assertTrue("iOS's default", trail(preferencesOf(visible)))
        assertFalse(typing(preferencesOf(visible, PreferenceKeys.KEYBOARD_SWIPE_TYPING to false)))
        assertFalse(trail(preferencesOf(visible, PreferenceKeys.KEYBOARD_SWIPE_TRAIL to false)))
        assertFalse(
            "the developer's switch no longer turns it on",
            typing(preferencesOf(visible, PreferenceKeys.KEYBOARD_SWIPE_TYPING to false, PreferenceKeys.DEBUG_SWIPE_TYPING to true)),
        )
        assertTrue(
            "nor off",
            typing(preferencesOf(visible, PreferenceKeys.DEBUG_SWIPE_TYPING to false)),
        )
    }

    /** A release build reads neither the debug switches nor, for now, the rows. */
    @Test
    fun `a release build never swipes yet`() {
        val all = preferencesOf(
            PreferenceKeys.DEBUG_SWIPE_SETTING_VISIBLE to true,
            PreferenceKeys.KEYBOARD_SWIPE_TYPING to true,
            PreferenceKeys.DEBUG_SWIPE_TYPING to true,
            PreferenceKeys.DEBUG_SWIPE_TRAIL to true,
        )
        assertFalse(SwipeTypingSettings.settingVisible(all, debuggable = false))
        assertFalse(typing(all, debuggable = false))
        assertFalse(trail(all, debuggable = false))
    }

    /** The rows as stored: on when unset (iOS `KeyboardFeatureSettings.Defaults`). */
    @Test
    fun `the stored rows read on when unset`() {
        assertEquals(true, SwipeTypingSettings.swipeTypingSetting(preferencesOf()))
        assertEquals(true, SwipeTypingSettings.swipeTrailSetting(preferencesOf()))
        assertEquals(false, SwipeTypingSettings.swipeTypingSetting(preferencesOf(PreferenceKeys.KEYBOARD_SWIPE_TYPING to false)))
    }
}
