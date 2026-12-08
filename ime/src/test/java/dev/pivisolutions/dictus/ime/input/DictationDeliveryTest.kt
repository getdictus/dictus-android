package dev.pivisolutions.dictus.ime.input

import dev.pivisolutions.dictus.ime.input.DictationDelivery.Decision
import dev.pivisolutions.dictus.ime.input.DictationDelivery.Reason
import org.junit.Assert.assertEquals
import org.junit.Test

/** Where a finished keyboard dictation goes (#439, iOS `KeyboardPolishCoordinator` l. 307-321). */
class DictationDeliveryTest {

    private fun decide(
        enabled: Boolean = true,
        hasEditor: Boolean = true,
        isKeyboardShown: Boolean = true,
        startedIn: Int = 3,
        now: Int = 3,
    ) = DictationDelivery.decide(enabled, hasEditor, isKeyboardShown, startedIn, now)

    @Test
    fun `the field the dictation started in, keyboard shown, types it`() {
        assertEquals(Decision.Insert, decide())
    }

    @Test
    fun `switch off, every dictation is typed as before`() {
        val flags = listOf(false, true)
        for (editor in flags) for (shown in flags) for (now in listOf(3, 4)) {
            assertEquals(Decision.Insert, decide(enabled = false, hasEditor = editor, isKeyboardShown = shown, now = now))
        }
    }

    @Test
    fun `another field, or the same one focused again, is never typed into`() {
        assertEquals(Decision.Offer(Reason.DIFFERENT_FIELD), decide(now = 4))
    }

    @Test
    fun `a hidden keyboard is never typed through, as iOS off-screen`() {
        assertEquals(Decision.Offer(Reason.OFF_SCREEN), decide(isKeyboardShown = false))
    }

    @Test
    fun `no editor bound offers it rather than losing it`() {
        assertEquals(Decision.Offer(Reason.NO_EDITOR), decide(hasEditor = false, isKeyboardShown = false, now = 4))
    }

    @Test
    fun `log names follow iOS polishInsertionRefused`() {
        assertEquals(listOf("no-editor", "off-screen", "different-field"), Reason.entries.map { it.logName })
    }
}
