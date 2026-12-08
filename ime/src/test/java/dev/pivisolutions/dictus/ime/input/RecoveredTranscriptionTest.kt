package dev.pivisolutions.dictus.ime.input

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The paste pill's text and its ten-minute window (#439, iOS `RecoveredTranscriptionChannel`). */
class RecoveredTranscriptionTest {

    private var now = 1_000_000L
    private val recovered = RecoveredTranscription { now }

    @Test
    fun `nothing waiting, no pill`() {
        assertFalse(recovered.isOffered.value)
        assertNull(recovered.remainingMs())
        assertNull(recovered.take())
    }

    @Test
    fun `a stored dictation is offered for ten minutes`() {
        recovered.store("Bonjour Pierre.")
        assertTrue(recovered.isOffered.value)
        assertEquals(RecoveredTranscription.PASTE_WINDOW_MS, recovered.remainingMs())
        now += RecoveredTranscription.PASTE_WINDOW_MS - 1
        recovered.refresh()
        assertTrue(recovered.isOffered.value)
    }

    @Test
    fun `a tap takes the text once`() {
        recovered.store("Bonjour Pierre.")
        assertEquals("Bonjour Pierre.", recovered.take())
        assertFalse(recovered.isOffered.value)
        assertNull(recovered.take())
    }

    @Test
    fun `past the window the pill goes and a tap types nothing`() {
        recovered.store("Bonjour Pierre.")
        now += RecoveredTranscription.PASTE_WINDOW_MS
        recovered.refresh()
        assertFalse(recovered.isOffered.value)
        assertNull(recovered.take())
        assertNull(recovered.remainingMs())
    }

    @Test
    fun `a late tap on an expired pill types nothing`() {
        recovered.store("Bonjour Pierre.")
        now += RecoveredTranscription.PASTE_WINDOW_MS + 1
        assertNull(recovered.take())
        assertFalse(recovered.isOffered.value)
    }

    @Test
    fun `a newer refused dictation replaces the older one and restarts the window`() {
        recovered.store("Premier.")
        now += 60_000
        recovered.store("Second.")
        assertEquals(RecoveredTranscription.PASTE_WINDOW_MS, recovered.remainingMs())
        assertEquals("Second.", recovered.take())
    }

    @Test
    fun `a new dictation clears the pill`() {
        recovered.store("Bonjour Pierre.")
        recovered.clear()
        assertFalse(recovered.isOffered.value)
        assertNull(recovered.take())
    }

    @Test
    fun `an empty text is never offered`() {
        recovered.store("")
        assertFalse(recovered.isOffered.value)
    }
}
