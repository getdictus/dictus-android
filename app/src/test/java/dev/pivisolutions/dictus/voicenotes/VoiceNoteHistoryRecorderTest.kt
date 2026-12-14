package dev.pivisolutions.dictus.voicenotes

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import dev.pivisolutions.dictus.core.voicenotes.SharedAudioFormat
import dev.pivisolutions.dictus.core.voicenotes.VoiceNote
import dev.pivisolutions.dictus.history.RoomTranscriptionHistoryRepository
import dev.pivisolutions.dictus.history.TranscriptionHistoryDatabase
import dev.pivisolutions.dictus.history.TranscriptionSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.UUID

/**
 * A transcribed voice note reaches the history (#429) only behind the debug switch and only when
 * the history is available, iOS `TranscriptionHistoryStore.append`'s gate. Against Room, so the
 * source is read back as stored.
 */
@RunWith(RobolectricTestRunner::class)
class VoiceNoteHistoryRecorderTest {

    private lateinit var database: TranscriptionHistoryDatabase
    private lateinit var repository: RoomTranscriptionHistoryRepository

    private val note = VoiceNote(receivedAt = 1_700_000_000_000, audioFileName = null, format = SharedAudioFormat.OGG)

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            TranscriptionHistoryDatabase::class.java,
        ).allowMainThreadQueries().build()
        repository = RoomTranscriptionHistoryRepository(database.transcriptionHistoryDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun prefs(switchOn: Boolean = true, pro: Boolean = true, historyOn: Boolean = true): Preferences = mutablePreferencesOf(
        PreferenceKeys.DEBUG_VOICE_NOTES_IN_HISTORY to switchOn,
        PreferenceKeys.PRO_PAID to pro,
        PreferenceKeys.PRO_HISTORY_ENABLED to historyOn,
        PreferenceKeys.ACTIVE_MODEL to "small-q5_1",
    )

    private val reading = VoiceNoteReading(modelKey = "small-q5_1", language = "fr")

    private fun recorder(preferences: Preferences, debugBuild: Boolean = true) =
        VoiceNoteHistoryRecorder(repository, preferences = { preferences }, debugBuild = debugBuild)

    @Test
    fun `switch on and history available, the note is saved as a shared file dated when it was shared`() = runBlocking {
        assertNotNull(recorder(prefs()).save(note, "rappelle-moi demain", durationMillis = 42_000, readWith = reading))

        val saved = repository.observeAll().first().single()
        assertEquals(TranscriptionSource.SHARED_FILE, saved.source)
        assertEquals("rappelle-moi demain", saved.text)
        assertEquals(note.receivedAt, saved.createdAtEpochMillis)
        assertEquals(42_000L, saved.durationMillis)
        assertEquals("small-q5_1", saved.modelKey)
        assertEquals("WHISPER", saved.provider)
        assertEquals("fr", saved.requestedLanguage)
        assertEquals(note.id.toString(), saved.voiceNoteId)
        assertNull(saved.openedAtEpochMillis)
        assertTrue(saved.isUnreadVoiceNote)
    }

    @Test
    fun `switch off, nothing is saved`() = runBlocking {
        assertNull(recorder(prefs(switchOn = false)).save(note, "texte", durationMillis = 1_000, readWith = reading))
        assertTrue(repository.observeAll().first().isEmpty())
    }

    @Test
    fun `switch unset, nothing is saved`() = runBlocking {
        val unset = mutablePreferencesOf(PreferenceKeys.PRO_PAID to true)
        assertNull(recorder(unset).save(note, "texte", durationMillis = 1_000, readWith = reading))
        assertTrue(repository.observeAll().first().isEmpty())
    }

    @Test
    fun `history switched off, nothing is saved`() = runBlocking {
        assertNull(recorder(prefs(historyOn = false)).save(note, "texte", durationMillis = 1_000, readWith = reading))
        assertTrue(repository.observeAll().first().isEmpty())
    }

    @Test
    fun `without Pro, nothing is saved`() = runBlocking {
        assertNull(recorder(prefs(pro = false)).save(note, "texte", durationMillis = 1_000, readWith = reading))
        assertTrue(repository.observeAll().first().isEmpty())
    }

    @Test
    fun `a release build ignores the debug switch`() = runBlocking {
        assertNull(recorder(prefs(), debugBuild = false).save(note, "texte", durationMillis = 1_000, readWith = reading))
        assertTrue(repository.observeAll().first().isEmpty())
    }

    @Test
    fun `the model and language saved are those that read the note, not the settings at save time`() = runBlocking {
        // Switched to English and Parakeet while the last chunk ran on Small in French.
        val changed = prefs().toMutablePreferences()
        changed[PreferenceKeys.ACTIVE_MODEL] = "parakeet-ctc-110m-int8"
        changed[PreferenceKeys.TRANSCRIPTION_LANGUAGE] = "en"

        assertNotNull(recorder(changed).save(note, "texte", durationMillis = 1_000, readWith = reading))

        val saved = repository.observeAll().first().single()
        assertEquals("small-q5_1", saved.modelKey)
        assertEquals("WHISPER", saved.provider)
        assertEquals("fr", saved.requestedLanguage)
    }

    @Test
    fun `a note saved again, after its queue write failed, keeps a single row`() = runBlocking {
        val recorder = recorder(prefs())
        assertNotNull(recorder.save(note, "premier passage", durationMillis = 1_000, readWith = reading))
        // The row kept is returned, so the keyboard offers the text the history shows.
        assertEquals("premier passage", recorder.save(note, "second passage", durationMillis = 1_000, readWith = reading)?.text)

        assertEquals(listOf("premier passage"), repository.observeAll().first().map { it.text })

        // Another note shared at the same instant is another row.
        val sibling = note.copy(id = UUID.randomUUID())
        assertNotNull(recorder.save(sibling, "autre note", durationMillis = 1_000, readWith = reading))
        assertEquals(2, repository.observeAll().first().size)
    }

    @Test
    fun `an unreadable preferences file keeps the note in the queue rather than ending the run`() = runBlocking {
        val unreadable = VoiceNoteHistoryRecorder(repository, preferences = { throw java.io.IOException("corrupt") }, debugBuild = true)

        assertNull(unreadable.save(note, "texte", durationMillis = 1_000, readWith = reading))
        assertTrue(repository.observeAll().first().isEmpty())
    }
}
