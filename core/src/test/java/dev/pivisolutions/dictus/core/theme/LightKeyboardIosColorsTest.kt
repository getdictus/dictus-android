package dev.pivisolutions.dictus.core.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The iOS light keyboard colors (#498): off, every theme keeps the colors of develop; on, the
 * light theme's keys and board take the iOS 26+ values, about 1.28:1 between a key and the board.
 */
class LightKeyboardIosColorsTest {

    // WCAG contrast ratio between two opaque colors.
    private fun contrast(a: Color, b: Color): Float {
        val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (light + 0.05f) / (dark + 0.05f)
    }

    @Test
    fun `off, the light theme keeps the colors of develop`() {
        val extra = dictusExtraColors(useDark = false, iosLightKeyboard = false)
        assertEquals(Color(0xFFE8E8ED), extra.keyBackground)
        assertEquals(Color(0xFFD4D4DA), extra.keySpecialBackground)
        assertEquals(Color(0xFF1C1C1E), extra.keyText)
        assertEquals(Color(0xFF007AFF), extra.returnActionBackground)
        assertEquals(Color(0xFFF2F2F7), dictusColorScheme(useDark = false, iosLightKeyboard = false).background)
    }

    @Test
    fun `off, the dark theme keeps the colors of develop`() {
        val extra = dictusExtraColors(useDark = true, iosLightKeyboard = false)
        assertEquals(Color(0xFF1E2538), extra.keyBackground)
        assertEquals(Color(0xFF2A3347), extra.keySpecialBackground)
        assertEquals(Color(0xFF0A1628), dictusColorScheme(useDark = true, iosLightKeyboard = false).background)
    }

    @Test
    fun `on, the light theme takes the iOS light keyboard colors`() {
        val extra = dictusExtraColors(useDark = false, iosLightKeyboard = true)
        assertEquals(Color.White, extra.keyBackground)
        assertEquals(Color.White, extra.keySpecialBackground)
        assertEquals(Color(0xFFE2E3E8), dictusColorScheme(useDark = false, iosLightKeyboard = true).background)
        // Shift and caps lock on: a white key with a filled black arrow (iOS shiftActive, shiftTint).
        assertEquals(Color.White, extra.shiftOnBackground)
        assertEquals(Color.White, extra.capsLockBackground)
        assertEquals(Color.Black, extra.shiftOnGlyph)
        // Black labels, kept under a finger; every pressed key #E7E8EC; no shadow; caps lock
        // drawn as shift (Theme.swift text, activeKeyColor, keyShadow; KeyView setupShift).
        assertEquals(Color.Black, extra.keyLabel)
        assertEquals(Color(0xFFE7E8EC), extra.keyPressedBackground)
        assertEquals(false, extra.keyShadow)
        assertEquals(false, extra.capsLockUnderline)
        // The key text of other surfaces, the action return key and the other tokens stay those of
        // the light theme.
        assertEquals(
            dictusExtraColors(useDark = false, iosLightKeyboard = false).copy(
                keyBackground = extra.keyBackground,
                keySpecialBackground = extra.keySpecialBackground,
                shiftOnBackground = extra.shiftOnBackground,
                capsLockBackground = extra.capsLockBackground,
                shiftOnGlyph = extra.shiftOnGlyph,
                keyLabel = extra.keyLabel,
                keyPressedBackground = extra.keyPressedBackground,
                keyShadow = extra.keyShadow,
                capsLockUnderline = extra.capsLockUnderline,
            ),
            extra,
        )
    }

    @Test
    fun `on, a letter key stands out from the board at about 1_28 to 1`() {
        val key = dictusExtraColors(useDark = false, iosLightKeyboard = true).keyBackground
        val board = dictusColorScheme(useDark = false, iosLightKeyboard = true).background
        val ratio = contrast(key, board)
        assertTrue("key/board contrast $ratio", ratio in 1.25f..1.31f)
        val before = contrast(Color(0xFFE8E8ED), Color(0xFFF2F2F7))
        assertTrue("develop's key/board contrast $before", before < 1.1f)
    }

    @Test
    fun `on, a special key stands out from the board too`() {
        val special = dictusExtraColors(useDark = false, iosLightKeyboard = true).keySpecialBackground
        val board = dictusColorScheme(useDark = false, iosLightKeyboard = true).background
        val ratio = contrast(special, board)
        assertTrue("special key/board contrast $ratio", ratio in 1.25f..1.31f)
    }

    @Test
    fun `on, the dark theme does not change`() {
        assertEquals(
            dictusExtraColors(useDark = true, iosLightKeyboard = false),
            dictusExtraColors(useDark = true, iosLightKeyboard = true),
        )
        assertEquals(
            dictusColorScheme(useDark = true, iosLightKeyboard = false).toString(),
            dictusColorScheme(useDark = true, iosLightKeyboard = true).toString(),
        )
    }
}
