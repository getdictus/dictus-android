package dev.pivisolutions.dictus.ime.model

import dev.pivisolutions.dictus.ime.input.AutoCapSignal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which finger a one-shot shift serves (#614). Each letter's case is read as its key does, while it is typed. */
class LetterShiftTest {
    private var signal: AutoCapSignal? = null
    private val shift = LetterShift { signal }
    private val typed = StringBuilder()

    private fun decide(shouldCapitalize: Boolean, everyLetter: Boolean = false) {
        signal = AutoCapSignal(shouldCapitalize, (signal?.sequence ?: 0) + 1, everyLetter)
    }

    private fun lift(letter: String, landing: LetterShift.Landing?) = shift.type(landing) {
        typed.append(if (shift.typesCapital) letter.uppercase() else letter)
    }

    @Test
    fun `an automatic shift serves the first finger down and stays shown until it types`() {
        decide(shouldCapitalize = true)
        val b = shift.land()
        val o = shift.land()
        assertTrue(shift.state.isShifted)
        lift("b", b)
        assertFalse(shift.state.isShifted)
        lift("o", o)
        lift("n", shift.land())
        assertEquals("Bon", typed.toString())
    }

    @Test
    fun `a finger that typed nothing hands its capital to the oldest finger down, once`() {
        decide(shouldCapitalize = true)
        val b = shift.land()
        val o = shift.land()
        val n = shift.land()
        shift.end(b)
        assertTrue(o.shifted)
        assertFalse(n.shifted)
        shift.end(b)
        lift("o", o)
        lift("n", n)
        lift("j", shift.land())
        assertEquals("Onj", typed.toString())
    }

    @Test
    fun `a finger that typed nothing leaves the capital to the next one to land`() {
        decide(shouldCapitalize = true)
        shift.end(shift.land())
        lift("o", shift.land())
        lift("n", shift.land())
        assertEquals("On", typed.toString())
    }

    @Test
    fun `a second finger that typed nothing takes nothing from the first`() {
        decide(shouldCapitalize = true)
        val b = shift.land()
        shift.end(shift.land())
        lift("b", b)
        lift("o", shift.land())
        assertEquals("Bo", typed.toString())
    }

    @Test
    fun `a capital withdrawn under a finger is not handed on`() {
        decide(shouldCapitalize = true)
        val b = shift.land()
        val o = shift.land()
        decide(shouldCapitalize = false)
        shift.applySignal()
        shift.end(b)
        lift("o", o)
        assertEquals("o", typed.toString())
    }

    @Test
    fun `the decision is applied once, by the finger or by its composition`() {
        decide(shouldCapitalize = true)
        lift("b", shift.land())
        shift.applySignal()
        assertFalse(shift.state.isShifted)
    }

    @Test
    fun `a shift tapped over a held letter goes to the next one`() {
        val b = shift.land()
        shift.onShiftTap(isDoubleTap = false)
        val o = shift.land()
        lift("b", b)
        lift("o", o)
        lift("n", shift.land())
        assertEquals("bOn", typed.toString())
    }

    @Test
    fun `caps lock and a field all in capitals serve every finger`() {
        decide(shouldCapitalize = true, everyLetter = true)
        val b = shift.land()
        val o = shift.land()
        lift("b", b)
        lift("o", o)
        decide(shouldCapitalize = false)
        shift.applySignal()
        assertFalse(shift.state.isShifted)
        shift.onShiftTap(isDoubleTap = true)
        val n = shift.land()
        val j = shift.land()
        lift("n", n)
        lift("j", j)
        assertEquals("BONJ", typed.toString())
    }

    @Test
    fun `a letter no finger landed for takes shift as it is`() {
        decide(shouldCapitalize = true)
        shift.applySignal()
        lift("b", landing = null)
        lift("o", landing = null)
        assertEquals("Bo", typed.toString())
    }
}
