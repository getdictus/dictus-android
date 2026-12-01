package dev.pivisolutions.dictus.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

/** The NavHost picks one motion per pair of routes: tab, pushed screen or sheet. */
class ScreenMotionTest {

    private val home = AppDestination.Home.route
    private val models = AppDestination.Models.route
    private val settings = AppDestination.Settings.route
    private val history = AppDestination.History.route
    private val proHub = AppDestination.ProHub.route
    private val vocabulary = AppDestination.Vocabulary.route
    private val sounds = AppDestination.SoundSettings.route
    private val soundPicker = AppDestination.SoundPicker.route

    @Test
    fun `tabs fade through, whether the switch pushes or pops`() {
        assertEquals(ScreenMotion.FADE_THROUGH, screenMotion(home, models, popping = false))
        assertEquals(ScreenMotion.FADE_THROUGH, screenMotion(settings, home, popping = true))
        assertEquals(ScreenMotion.FADE_THROUGH, screenMotion(models, settings, popping = false))
    }

    @Test
    fun `a sheet rises over the screen it opens from`() {
        assertEquals(ScreenMotion.SHEET, screenMotion(home, history, popping = false))
        assertEquals(ScreenMotion.SHEET, screenMotion(settings, proHub, popping = false))
        assertEquals(ScreenMotion.SHEET, screenMotion(proHub, history, popping = false))
    }

    @Test
    fun `a sheet goes down when it closes`() {
        assertEquals(ScreenMotion.SHEET, screenMotion(history, home, popping = true))
        assertEquals(ScreenMotion.SHEET, screenMotion(history, proHub, popping = true))
        assertEquals(ScreenMotion.SHEET, screenMotion(proHub, settings, popping = true))
    }

    @Test
    fun `a screen pushed from a sheet slides sideways, there and back`() {
        assertEquals(ScreenMotion.PUSH, screenMotion(proHub, vocabulary, popping = false))
        assertEquals(ScreenMotion.PUSH, screenMotion(vocabulary, proHub, popping = true))
    }

    @Test
    fun `sub-screens slide sideways`() {
        assertEquals(ScreenMotion.PUSH, screenMotion(settings, sounds, popping = false))
        assertEquals(ScreenMotion.PUSH, screenMotion(sounds, soundPicker, popping = false))
        assertEquals(ScreenMotion.PUSH, screenMotion(sounds, settings, popping = true))
        assertEquals(ScreenMotion.PUSH, screenMotion(home, AppDestination.Recording.route, popping = false))
    }

    @Test
    fun `an unknown route slides sideways`() {
        assertEquals(ScreenMotion.PUSH, screenMotion(null, home, popping = false))
    }
}
