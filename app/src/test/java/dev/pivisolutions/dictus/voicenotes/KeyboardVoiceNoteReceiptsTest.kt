package dev.pivisolutions.dictus.voicenotes

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.pivisolutions.dictus.core.voicenotes.KeyboardVoiceNote
import dev.pivisolutions.dictus.core.voicenotes.KeyboardVoiceNoteStore
import dev.pivisolutions.dictus.history.RoomTranscriptionHistoryRepository
import dev.pivisolutions.dictus.history.TranscriptionHistoryDatabase
import dev.pivisolutions.dictus.history.TranscriptionHistoryEntry
import dev.pivisolutions.dictus.history.TranscriptionSource
import kotlinx.coroutines.flow.first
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
}
