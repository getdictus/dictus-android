package dev.pivisolutions.dictus.ime.ui

import android.view.inputmethod.EditorInfo
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import dev.pivisolutions.dictus.core.theme.DictusColorScheme
import dev.pivisolutions.dictus.core.theme.dictusExtraColors
import dev.pivisolutions.dictus.ime.input.ReturnKeyStyle
import dev.pivisolutions.dictus.ime.model.KeyType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The return and shift keys of the iOS light keyboard (#498), switch on, light theme: return is
 * blue only for a field that acts (iOS `KeyView.restingColor`, `ReturnKeyStyle.isAction`), white
 * with a black glyph otherwise; shift and caps lock on are a white key with a filled black arrow
 * (iOS `shiftActive`, `shiftTint`), caps lock without Android's underline; labels black, every
 * pressed key `#E7E8EC` (iOS `activeColor`), no shadow. Off, all keep develop's.
 */
class LightKeyboardIosKeyColorsTest {

    private val on = dictusExtraColors(useDark = false, iosLightKeyboard = true)
    private val off = dictusExtraColors(useDark = false, iosLightKeyboard = false)
    private val labelColor = Color(0xFF1C1C1E)
    private val iosLabel = Color.Black
    private val iosPressed = Color(0xFFE7E8EC)
    private val systemBlue = Color(0xFF007AFF)

    // The Android actions iOS draws on a plain key: newline (no action, none, unspecified, a
    // multi-line field), next, and previous, which iOS has no glyph for.
    private val plainActions = mapOf(
        "unspecified" to EditorInfo.IME_ACTION_UNSPECIFIED,
        "none" to EditorInfo.IME_ACTION_NONE,
        "next" to EditorInfo.IME_ACTION_NEXT,
        "previous" to EditorInfo.IME_ACTION_PREVIOUS,
        "multi-line send" to (EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_ENTER_ACTION),
    )

    // The Android actions iOS draws on the blue key: send, go, search, done.
    private val blueActions = mapOf(
        "send" to EditorInfo.IME_ACTION_SEND,
        "go" to EditorInfo.IME_ACTION_GO,
        "search" to EditorInfo.IME_ACTION_SEARCH,
        "done" to EditorInfo.IME_ACTION_DONE,
    )

    private fun returnBackground(imeOptions: Int, colors: DictusColorScheme) =
        releasedKeyBackground(KeyType.RETURN, false, false, ReturnKeyStyle.forEditor(imeOptions).role, colors)

    private fun returnGlyph(imeOptions: Int, colors: DictusColorScheme) =
        returnGlyphColor(ReturnKeyStyle.forEditor(imeOptions).role, colors)

    private fun contrast(a: Color, b: Color): Float {
        val (light, dark) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (light + 0.05f) / (dark + 0.05f)
    }

    @Test
    fun `on, return is white with a black glyph for a field that does not act`() {
        for ((name, options) in plainActions) {
            assertEquals(name, Color.White, returnBackground(options, on))
            assertEquals(name, iosLabel, returnGlyph(options, on))
        }
    }

    @Test
    fun `on, return is the iOS system blue with a white glyph for a field that acts`() {
        for ((name, options) in blueActions) {
            assertEquals(name, systemBlue, returnBackground(options, on))
            assertEquals(name, Color.White, returnGlyph(options, on))
        }
    }

    @Test
    fun `on, shift and caps lock on are a white key with a filled black arrow`() {
        assertEquals(Color.White, releasedKeyBackground(KeyType.SHIFT, true, false, ReturnKeyStyle.NEWLINE.role, on))
        assertEquals(Color.White, releasedKeyBackground(KeyType.SHIFT, true, true, ReturnKeyStyle.NEWLINE.role, on))
        assertEquals(Color.White, releasedKeyBackground(KeyType.SHIFT, false, false, ReturnKeyStyle.NEWLINE.role, on))
        assertEquals(Color.Black, on.shiftOnGlyph)
        val ratio = contrast(Color.Black, Color.White)
        assertTrue("arrow/key contrast $ratio", ratio > 20f)
    }

    @Test
    fun `on, labels are black and every pressed key is E7E8EC with its label kept black`() {
        assertEquals(iosLabel, on.keyLabel)
        val restingOn = listOf(
            releasedKeyBackground(KeyType.CHARACTER, false, false, ReturnKeyStyle.NEWLINE.role, on),
            releasedKeyBackground(KeyType.DELETE, false, false, ReturnKeyStyle.NEWLINE.role, on),
            releasedKeyBackground(KeyType.SHIFT, true, true, ReturnKeyStyle.NEWLINE.role, on),
            returnBackground(EditorInfo.IME_ACTION_NONE, on),
            returnBackground(EditorInfo.IME_ACTION_SEND, on),
        )
        for (resting in restingOn) {
            assertEquals(iosPressed, pressedKeyBackground(resting, on, isPressed = true))
            assertEquals(resting, pressedKeyBackground(resting, on, isPressed = false))
        }
        val ratio = contrast(iosLabel, iosPressed)
        assertTrue("label/pressed key contrast $ratio", ratio > 15f)
    }

    @Test
    fun `on, keys cast no shadow and caps lock draws no underline`() {
        assertEquals(false, on.keyShadow)
        assertEquals(false, on.capsLockUnderline)
    }

    @Test
    fun `off, labels, pressed keys, shadow and caps lock underline keep develop's`() {
        assertEquals(labelColor, off.keyLabel)
        val letter = Color(0xFFE8E8ED)
        assertEquals(pressedKeyBackground(letter, labelColor, isPressed = true), pressedKeyBackground(letter, off, isPressed = true))
        assertEquals(true, off.keyShadow)
        assertEquals(true, off.capsLockUnderline)
        val dark = dictusExtraColors(useDark = true, iosLightKeyboard = true)
        assertEquals(dictusExtraColors(useDark = true, iosLightKeyboard = false), dark)
    }

    @Test
    fun `off, return and shift keep develop's colors`() {
        for ((name, options) in plainActions) {
            assertEquals(name, Color(0xFFD4D4DA), returnBackground(options, off))
            assertEquals(name, labelColor, returnGlyph(options, off))
        }
        for ((name, options) in blueActions) {
            assertEquals(name, systemBlue, returnBackground(options, off))
            assertEquals(name, Color.White, returnGlyph(options, off))
        }
        assertEquals(Color(0xFF3D7EFF), releasedKeyBackground(KeyType.SHIFT, true, false, ReturnKeyStyle.NEWLINE.role, off))
        assertEquals(Color(0xFF6BA3FF), releasedKeyBackground(KeyType.SHIFT, true, true, ReturnKeyStyle.NEWLINE.role, off))
        assertNull(off.shiftOnGlyph)
        assertNull(dictusExtraColors(useDark = true, iosLightKeyboard = true).shiftOnGlyph)
    }
}
