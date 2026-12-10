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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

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

    private fun recorder(preferences: Preferences, debugBuild: Boolean = true) =
        VoiceNoteHistoryRecorder(repository, preferences = { preferences }, debugBuild = debugBuild)

    @Test
    fun `switch on and history available, the note is saved as a shared file dated when it was shared`() = runBlocking {
        assertTrue(recorder(prefs()).save(note, "rappelle-moi demain", durationMillis = 42_000))

        val saved = repository.observeAll().first().single()
        assertEquals(TranscriptionSource.SHARED_FILE, saved.source)
        assertEquals("rappelle-moi demain", saved.text)
        assertEquals(note.receivedAt, saved.createdAtEpochMillis)
        assertEquals(42_000L, saved.durationMillis)
        assertEquals("small-q5_1", saved.modelKey)
        assertEquals("WHISPER", saved.provider)
        assertNull(saved.openedAtEpochMillis)
        assertTrue(saved.isUnreadVoiceNote)
    }

    @Test
    fun `switch off, nothing is saved`() = runBlocking {
        assertFalse(recorder(prefs(switchOn = false)).save(note, "texte", durationMillis = 1_000))
        assertTrue(repository.observeAll().first().isEmpty())
    }

    @Test
    fun `switch unset, nothing is saved`() = runBlocking {
        val unset = mutablePreferencesOf(PreferenceKeys.PRO_PAID to true)
        assertFalse(recorder(unset).save(note, "texte", durationMillis = 1_000))
        assertTrue(repository.observeAll().first().isEmpty())
    }

    @Test
    fun `history switched off, nothing is saved`() = runBlocking {
        assertFalse(recorder(prefs(historyOn = false)).save(note, "texte", durationMillis = 1_000))
        assertTrue(repository.observeAll().first().isEmpty())
    }

    @Test
    fun `without Pro, nothing is saved`() = runBlocking {
        assertFalse(recorder(prefs(pro = false)).save(note, "texte", durationMillis = 1_000))
        assertTrue(repository.observeAll().first().isEmpty())
    }

    @Test
    fun `a release build ignores the debug switch`() = runBlocking {
        assertFalse(recorder(prefs(), debugBuild = false).save(note, "texte", durationMillis = 1_000))
        assertTrue(repository.observeAll().first().isEmpty())
    }
}
