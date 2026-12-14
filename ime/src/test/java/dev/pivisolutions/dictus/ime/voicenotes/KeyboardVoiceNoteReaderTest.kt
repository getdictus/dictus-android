package dev.pivisolutions.dictus.ime.voicenotes

import dev.pivisolutions.dictus.core.voicenotes.KeyboardVoiceNote
import dev.pivisolutions.dictus.core.voicenotes.KeyboardVoiceNoteStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The keyboard's voice note reader (#428), iOS `KeyboardVoiceNoteState`. Robolectric for `org.json`. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class KeyboardVoiceNoteReaderTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val minute = 60_000L
    private var clock = 0L
    private val store by lazy { KeyboardVoiceNoteStore(folder.root, now = { clock }) }
    private val written = mutableListOf<String>()

    private fun note(id: String, sharedAt: Long = 0) = KeyboardVoiceNote(
        id = id, transcript = "texte $id", sharedAt = sharedAt, transcribedAt = clock,
        language = "fr", durationSeconds = 4, inHistory = true,
    )

    private fun TestScope.reader(): KeyboardVoiceNoteReader =
        KeyboardVoiceNoteReader(store, backgroundScope, now = { clock }).also {
            it.start()
            runCurrent()
        }

    private fun KeyboardVoiceNoteReader.shown() = keyboardShown(dictationOwnsArea = false, keysShowing = true)

    @Test
    fun `the reader opens by itself once per note, at the next appearance`() = runTest {
        val reader = reader()
        store.publish(note("a"))
        runCurrent()
        // Landed while the keyboard was hidden: nothing opens until it appears.
        assertNull(reader.reader.value)

        reader.shown()
        assertEquals(listOf("a"), reader.reader.value!!.pages.map { it.id })
        reader.close("close")

        reader.shown()
        assertNull(reader.reader.value)
        // ☰ still glows: the note is in the keyboard, shown or not.
        assertTrue(reader.showsMenuHalo)
    }

    @Test
    fun `never during a dictation, nor over the emoji picker or the panel, and the note waits for the next appearance`() = runTest {
        val reader = reader()
        store.publish(note("a"))
        runCurrent()

        reader.keyboardShown(dictationOwnsArea = true, keysShowing = true)
        assertNull(reader.reader.value)
        reader.keyboardShown(dictationOwnsArea = false, keysShowing = false)
        assertNull(reader.reader.value)

        reader.shown()
        assertNotNull(reader.reader.value)
    }

    @Test
    fun `a note that lands on a visible keyboard lights the menu and buzzes, it never takes the keys`() = runTest {
        val reader = reader()
        reader.shown()
        reader.isKeyboardVisible = true
        var buzzes = 0
        reader.arrivals.onEach { buzzes++ }.launchIn(backgroundScope)
        runCurrent()

        store.publish(note("a"))
        runCurrent()
        assertNull(reader.reader.value)
        assertTrue(reader.showsMenuHalo)
        assertEquals(1, buzzes)

        reader.openFromTap()
        assertEquals(listOf("a"), reader.reader.value!!.pages.map { it.id })
    }

    @Test
    fun `nothing is inserted until Insert, which writes once and closes, and the note stays`() = runTest {
        val reader = reader()
        store.publish(note("a"))
        runCurrent()
        reader.shown()
        assertTrue(written.isEmpty())

        reader.insert("a") { written += it; true }
        reader.insert("a") { written += it; true }
        assertEquals(listOf("texte a"), written)
        assertNull(reader.reader.value)
        assertEquals(listOf("a"), reader.waiting.value.map { it.id })
        assertTrue("a" in store.state.value.receipts)
    }

    @Test
    fun `a page shown restarts its 15 minutes, then the note leaves the keyboard and the halo goes`() = runTest {
        val reader = reader()
        store.publish(note("a"))
        runCurrent()

        clock = 10 * minute
        reader.shown()
        reader.close("close")
        assertEquals(10 * minute, store.state.value.lastUsed["a"])

        clock = 24 * minute
        reader.shown()
        assertTrue(reader.showsMenuHalo)

        clock = 25 * minute
        advanceTimeBy(15 * minute + 2_000)
        runCurrent()
        assertFalse(reader.showsMenuHalo)
    }

    @Test
    fun `Insert on a note whose window ran out while the reader sat open writes nothing`() = runTest {
        val reader = reader()
        store.publish(note("a"))
        runCurrent()
        reader.shown()

        clock = 16 * minute
        reader.insert("a") { written += it; true }
        assertTrue(written.isEmpty())
        assertNull(reader.reader.value)
    }

    @Test
    fun `the bin takes the note out of the keyboard only, the reader stays on the next page, then on its empty state`() = runTest {
        val reader = reader()
        store.publish(note("old", sharedAt = 1))
        store.publish(note("new", sharedAt = 2))
        runCurrent()
        reader.shown()
        assertEquals(listOf("new", "old"), reader.reader.value!!.pages.map { it.id })

        reader.deleteFromKeyboard("new")
        assertEquals(listOf("old"), reader.reader.value!!.pages.map { it.id })
        reader.deleteFromKeyboard("old")
        assertEquals(emptyList<String>(), reader.reader.value!!.pages.map { it.id })
        assertFalse(reader.showsMenuHalo)
    }

    @Test
    fun `a note that lands while the reader is open joins it as the last page`() = runTest {
        val reader = reader()
        store.publish(note("a", sharedAt = 1))
        runCurrent()
        // The service says the keyboard is on screen before it reports the appearance.
        reader.isKeyboardVisible = true
        reader.shown()

        store.publish(note("b", sharedAt = 2))
        runCurrent()
        assertEquals(listOf("a", "b"), reader.reader.value!!.pages.map { it.id })
        // Shown in the open reader: it will not open on its own for it.
        reader.close("close")
        reader.shown()
        assertNull(reader.reader.value)
    }

    @Test
    fun `a note that lands behind a hidden keyboard opens the reader at the next appearance`() = runTest {
        val reader = reader()
        store.publish(note("a", sharedAt = 1))
        runCurrent()
        reader.isKeyboardVisible = true
        reader.shown()
        // Hidden with the reader still open, then a second note lands.
        reader.isKeyboardVisible = false
        store.publish(note("b", sharedAt = 2))
        runCurrent()

        reader.isKeyboardVisible = true
        reader.shown()

        assertEquals(listOf("b", "a"), reader.reader.value!!.pages.map { it.id })
    }

    @Test
    fun `a page whose 15 minutes ran out while the reader sat open is neither renewed nor read`() = runTest {
        val reader = reader()
        store.publish(note("a", sharedAt = 1))
        store.publish(note("b", sharedAt = 2))
        runCurrent()
        reader.isKeyboardVisible = true
        reader.shown()
        // The reader opened on "b"; "a" was never on screen.
        clock += 16 * minute

        reader.pageShown("a")

        assertNull(store.state.value.lastUsed["a"])
        assertFalse("a" in store.state.value.receipts)
        reader.insert("a") { written += it; true }
        assertTrue(written.isEmpty())
    }
}
