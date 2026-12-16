package dev.pivisolutions.dictus.core.voicenotes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The keyboard's voice notes (#428): iOS `VoiceNoteKeyboardDelivery`'s 15 minutes after the last
 * use, and `VoiceNoteKeyboardPresentation`'s once per note. Robolectric for `org.json`.
 */
@RunWith(RobolectricTestRunner::class)
class KeyboardVoiceNoteTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val minute = 60_000L

    private fun note(id: String, sharedAt: Long = 0, transcribedAt: Long = 0) = KeyboardVoiceNote(
        id = id, transcript = "texte $id", sharedAt = sharedAt, transcribedAt = transcribedAt,
        language = "fr", durationSeconds = 102, inHistory = true,
    )

    @Test
    fun `a note never used leaves 15 minutes after its transcript`() {
        val notes = KeyboardVoiceNotes().publish(note("a", transcribedAt = 0))
        assertEquals(listOf("a"), notes.pending(15 * minute - 1).map { it.id })
        assertTrue(notes.pending(15 * minute).isEmpty())
    }

    @Test
    fun `each use restarts the 15 minutes, and a use never moves the clock back`() {
        var notes = KeyboardVoiceNotes().publish(note("a")).used("a", 10 * minute)
        assertEquals(listOf("a"), notes.pending(24 * minute).map { it.id })
        assertTrue(notes.pending(25 * minute).isEmpty())

        notes = notes.used("a", 2 * minute)
        assertEquals(25 * minute, notes.notes.single().expiresAt(notes.lastUsed["a"]))
    }

    @Test
    fun `a use after the 15 minutes ran out does not bring the note back`() {
        val notes = KeyboardVoiceNotes().publish(note("a", transcribedAt = 0)).used("a", 16 * minute)
        assertTrue(notes.pending(16 * minute).isEmpty())
        assertNull(notes.lastUsed["a"])
    }

    @Test
    fun `a use dated before the transcript, a clock change, counts as none`() {
        val notes = KeyboardVoiceNotes().publish(note("a", transcribedAt = 10 * minute)).used("a", minute)
        assertEquals(25 * minute, notes.nextExpiry(0))
    }

    @Test
    fun `newest share first, and a withdrawn note leaves with its use and presented mark but keeps its receipt`() {
        val notes = KeyboardVoiceNotes()
            .publish(note("old", sharedAt = 1))
            .publish(note("new", sharedAt = 2))
            .used("new", 1).markPresented(listOf("new")).acknowledge("new", 1)
        assertEquals(listOf("new", "old"), notes.pending(0).map { it.id })

        val withdrawn = notes.withdraw("new")
        assertEquals(listOf("old"), withdrawn.pending(0).map { it.id })
        assertNull(withdrawn.lastUsed["new"])
        assertFalse("new" in withdrawn.presented)
        assertEquals(mapOf("new" to 1L), withdrawn.receipts)
    }

    @Test
    fun `the reader opens on its own once per note, never over a dictation, the emoji picker or the panel`() {
        val pending = listOf(note("a"), note("b"))
        assertTrue(KeyboardVoiceNotePresentation.opensOnAppearance(pending, emptySet(), dictationOwnsArea = false, keysShowing = true))
        // A second note never shown still opens it.
        assertTrue(KeyboardVoiceNotePresentation.opensOnAppearance(pending, setOf("a"), dictationOwnsArea = false, keysShowing = true))
        assertFalse(KeyboardVoiceNotePresentation.opensOnAppearance(pending, setOf("a", "b"), dictationOwnsArea = false, keysShowing = true))
        assertFalse(KeyboardVoiceNotePresentation.opensOnAppearance(pending, emptySet(), dictationOwnsArea = true, keysShowing = true))
        assertFalse(KeyboardVoiceNotePresentation.opensOnAppearance(pending, emptySet(), dictationOwnsArea = false, keysShowing = false))
        assertFalse(KeyboardVoiceNotePresentation.opensOnAppearance(emptyList(), emptySet(), dictationOwnsArea = false, keysShowing = true))
    }

    @Test
    fun `the halo shows while a note is offered, shown or not`() {
        assertTrue(KeyboardVoiceNotePresentation.showsMenuHalo(listOf(note("a"))))
        assertFalse(KeyboardVoiceNotePresentation.showsMenuHalo(emptyList()))
    }

    @Test
    fun `the header reads 1-42 and FR, nothing for auto`() {
        assertEquals("1:42", note("a").durationLabel)
        assertEquals("FR", note("a").languageBadge)
        assertNull(note("a").copy(language = "auto").languageBadge)
        assertNull(note("a").copy(durationSeconds = null).durationLabel)
    }

    @Test
    fun `the store survives a restart and withdraws expired notes when it opens`() {
        var clock = 0L
        val store = KeyboardVoiceNoteStore(folder.root, now = { clock })
        store.publish(note("a", transcribedAt = 0))
        store.publish(note("b", transcribedAt = 10 * minute))
        store.markPresented(listOf("a"))
        store.acknowledge("a")

        clock = 16 * minute
        val reopened = KeyboardVoiceNoteStore(folder.root, now = { clock })
        assertEquals(listOf("b"), reopened.pending().map { it.id })
        assertEquals(listOf("b"), reopened.state.value.notes.map { it.id })
        assertEquals(mapOf("a" to 0L), reopened.state.value.receipts)
        assertEquals("texte b", reopened.pending().single().transcript)
    }

    @Test
    fun `an unreadable file offers nothing`() {
        folder.newFile("keyboard.json").writeText("{not json")
        assertTrue(KeyboardVoiceNoteStore(folder.root).state.value.notes.isEmpty())
    }
}
