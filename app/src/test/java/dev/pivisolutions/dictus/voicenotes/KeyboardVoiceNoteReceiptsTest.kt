package dev.pivisolutions.dictus.voicenotes

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.pivisolutions.dictus.core.voicenotes.KeyboardVoiceNote
import dev.pivisolutions.dictus.core.voicenotes.KeyboardVoiceNoteStore
import dev.pivisolutions.dictus.history.RoomTranscriptionHistoryRepository
import dev.pivisolutions.dictus.history.TranscriptionHistoryDatabase
import dev.pivisolutions.dictus.history.TranscriptionHistoryEntry
import dev.pivisolutions.dictus.history.TranscriptionHistoryRepository
import dev.pivisolutions.dictus.history.TranscriptionSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A voice note shown or inserted in the keyboard is read in the history (#428), iOS `VoiceNoteKeyboardReceipts`. */
@RunWith(RobolectricTestRunner::class)
class KeyboardVoiceNoteReceiptsTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val database = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(),
        TranscriptionHistoryDatabase::class.java,
    ).allowMainThreadQueries().build()
    private val history = RoomTranscriptionHistoryRepository(database.transcriptionHistoryDao())

    @After
    fun close() = database.close()

    @Test
    fun `a receipt marks the history row read with its date, then is dropped, and one for a queue note is dropped too`() = runTest {
        history.insert(
            TranscriptionHistoryEntry(
                text = "t", requestedLanguage = "fr", durationMillis = 1_000, modelKey = "tiny", provider = "WHISPER",
                createdAtEpochMillis = 1, source = TranscriptionSource.SHARED_FILE, voiceNoteId = "in-history",
            ),
        )
        var clock = 42L
        val keyboard = KeyboardVoiceNoteStore(folder.root, now = { clock })
        for (id in listOf("in-history", "queue-only")) {
            keyboard.publish(KeyboardVoiceNote(id, "t", 1, 1, "fr", 1, inHistory = id == "in-history"))
            keyboard.acknowledge(id)
        }

        KeyboardVoiceNoteReceipts(keyboard, history).apply(keyboard.state.value.receipts)

        assertEquals(42L, history.observeAll().first().single().openedAtEpochMillis)
        assertTrue(keyboard.state.value.receipts.isEmpty())
        // The notes stay in the keyboard: reading one does not take it out.
        assertEquals(2, keyboard.pending().size)
        assertNull(history.observeAll().first().firstOrNull { it.voiceNoteId == "queue-only" })
    }

    @Test
    fun `a receipt the history refused is tried again at the next change of the keyboard's notes`() = runTest {
        history.insert(
            TranscriptionHistoryEntry(
                text = "t", requestedLanguage = "fr", durationMillis = 1_000, modelKey = "tiny", provider = "WHISPER",
                createdAtEpochMillis = 1, source = TranscriptionSource.SHARED_FILE, voiceNoteId = "a",
            ),
        )
        var clock = 42L
        val keyboard = KeyboardVoiceNoteStore(folder.root, now = { clock })
        keyboard.publish(KeyboardVoiceNote("a", "t", 1, 1, "fr", 1, inHistory = true))
        var refusals = 1
        val flaky = object : TranscriptionHistoryRepository by history {
            override suspend fun markOpened(id: Long, atMillis: Long): Boolean {
                if (refusals-- > 0) throw IllegalStateException("database locked")
                return history.markOpened(id, atMillis)
            }
        }
        val run = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { KeyboardVoiceNoteReceipts(keyboard, flaky).run() }

        keyboard.acknowledge("a")
        assertEquals(setOf("a"), keyboard.state.value.receipts.keys)
        assertNull(history.observeAll().first().single().openedAtEpochMillis)

        // No new receipt: a use of the page is enough to try again.
        clock = 50L
        keyboard.noteUsed("a")

        // Room answers on its own thread: wait for the row, not for the test's clock.
        val read = withContext(Dispatchers.Default) {
            withTimeout(5_000) { history.observeAll().first { it.single().openedAtEpochMillis != null } }
        }
        assertEquals(42L, read.single().openedAtEpochMillis)
        withContext(Dispatchers.Default) { withTimeout(5_000) { keyboard.state.first { it.receipts.isEmpty() } } }
        run.cancel()
    }
}
