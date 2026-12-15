package dev.pivisolutions.dictus.voicenotes

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import dev.pivisolutions.dictus.core.premium.ProFeatureSwitches
import dev.pivisolutions.dictus.core.voicenotes.VoiceNoteQueueStore
import dev.pivisolutions.dictus.debug.TranscriptionDebugStore
import dev.pivisolutions.dictus.history.HistoryClearViewModel
import dev.pivisolutions.dictus.history.TranscriptionHistoryEntry
import dev.pivisolutions.dictus.history.TranscriptionHistoryRepository
import dev.pivisolutions.dictus.history.TranscriptionSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * « Messages vocaux » with voice notes in the history (#429): it shows the notes not yet read,
 * reading one there keeps it in the history only, and deleting the history takes it off this
 * screen too. Robolectric for `org.json`, which the queue and the debug log write with.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class VoiceNotesViewModelHistoryTest {

    @get:Rule val folder = TemporaryFolder()

    private val dispatcher = StandardTestDispatcher()
    private val history = InMemoryHistory()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(historyOn: Boolean = true): VoiceNotesViewModel {
        val dataStore = PrefsStore(
            mutablePreferencesOf(PreferenceKeys.PRO_PAID to true, PreferenceKeys.PRO_HISTORY_ENABLED to historyOn),
        )
        val store = VoiceNoteQueueStore(File(folder.root, "voice_notes"))
        val engine = object : VoiceNoteEngine {
            override suspend fun awaitNoDictation() = Unit
            override suspend fun transcribeChunk(samples: FloatArray): VoiceNoteChunk? = null
        }
        val processor = VoiceNoteProcessor(store, engine, { false }, { FloatArray(0) }, { _, _, _, _ -> false }, this)
        return VoiceNotesViewModel(
            store = store,
            processor = processor,
            switches = ProFeatureSwitches(dataStore, debugBuild = true),
            history = history,
            dataStore = dataStore,
            debugBuild = true,
            nowMillis = { 5_000 },
        )
    }

    private fun voiceNote(id: Long, text: String = "message $id", openedAt: Long? = null) = TranscriptionHistoryEntry(
        id = id,
        text = text,
        requestedLanguage = "fr",
        durationMillis = 3_000,
        modelKey = "small-q5_1",
        provider = "WHISPER",
        createdAtEpochMillis = id * 100,
        source = TranscriptionSource.SHARED_FILE,
        openedAtEpochMillis = openedAt,
    )

    private fun dictation(id: Long) = voiceNote(id).copy(source = TranscriptionSource.DICTATION)

    @Test
    fun `only unread voice notes show, and showing one reads it`() = runTest(dispatcher) {
        history.entries.value = listOf(voiceNote(3), dictation(2), voiceNote(1, openedAt = 150))

        val viewModel = viewModel()
        advanceUntilIdle()
        assertTrue(viewModel.historyAvailable.value)

        assertEquals(listOf(3L), viewModel.historyNotes.value.map { it.id })
        // Read now, and still on screen until it closes.
        assertEquals(5_000L, history.entries.value.first { it.id == 3L }.openedAtEpochMillis)
        assertEquals(listOf(3L), viewModel.historyNotes.value.map { it.id })

        // Opened again, the screen no longer lists it: a read note lives in the history only.
        val reopened = viewModel()
        advanceUntilIdle()
        assertTrue(reopened.historyNotes.value.isEmpty())
    }

    @Test
    fun `clear history takes the voice note off the voice notes screen`() = runTest(dispatcher) {
        history.entries.value = listOf(voiceNote(1))
        val viewModel = viewModel()
        advanceUntilIdle()
        assertEquals(listOf(1L), viewModel.historyNotes.value.map { it.id })

        // Settings' « Effacer l'historique ».
        HistoryClearViewModel(history, TranscriptionDebugStore(File(folder.root, TranscriptionDebugStore.FILE_NAME)), dispatcher).clear()
        advanceUntilIdle()

        assertTrue(viewModel.historyNotes.value.isEmpty())
    }

    @Test
    fun `deleting the history row takes the voice note off the voice notes screen`() = runTest(dispatcher) {
        history.entries.value = listOf(voiceNote(1), voiceNote(2))
        val viewModel = viewModel()
        advanceUntilIdle()

        history.deleteById(1)
        advanceUntilIdle()

        assertEquals(listOf(2L), viewModel.historyNotes.value.map { it.id })
    }

    @Test
    fun `history switched off, unread notes already saved still show, and the screen knows the history is off`() =
        runTest(dispatcher) {
            history.entries.value = listOf(voiceNote(1))
            val viewModel = viewModel(historyOn = false)
            advanceUntilIdle()

            // Turning the history off never takes away what it saved, as for dictations.
            assertEquals(listOf(1L), viewModel.historyNotes.value.map { it.id })
            assertFalse(viewModel.historyAvailable.value)
        }

    @Test
    fun `a read mark that failed is written again at the next change of the history`() = runTest(dispatcher) {
        history.failReadMarks = 1
        history.entries.value = listOf(voiceNote(1))
        val viewModel = viewModel()
        advanceUntilIdle()
        assertEquals(null, history.entries.value.single().openedAtEpochMillis)
        assertEquals(listOf(1L), viewModel.historyNotes.value.map { it.id })

        // Another note arrives: the first one is marked read this time, and both stay on screen.
        history.insert(voiceNote(2))
        advanceUntilIdle()

        assertEquals(listOf(5_000L, 5_000L), history.entries.value.map { it.openedAtEpochMillis })
        assertEquals(setOf(1L, 2L), viewModel.historyNotes.value.map { it.id }.toSet())
    }

    private class InMemoryHistory : TranscriptionHistoryRepository {
        val entries = MutableStateFlow<List<TranscriptionHistoryEntry>>(emptyList())
        override suspend fun insert(entry: TranscriptionHistoryEntry): Long {
            entries.value = listOf(entry) + entries.value
            return entry.id
        }
        override fun observeAll(): Flow<List<TranscriptionHistoryEntry>> = entries
        override suspend fun deleteById(id: Long): Boolean {
            val before = entries.value
            entries.value = before.filter { it.id != id }
            return entries.value.size != before.size
        }
        override suspend fun clear() {
            entries.value = emptyList()
        }
        var failReadMarks = 0
        override suspend fun markOpened(id: Long, atMillis: Long): Boolean {
            if (failReadMarks > 0) {
                failReadMarks--
                throw android.database.sqlite.SQLiteFullException("database or disk is full")
            }
            val target = entries.value.firstOrNull { it.id == id && it.openedAtEpochMillis == null } ?: return false
            entries.value = entries.value.map { if (it === target) it.copy(openedAtEpochMillis = atMillis) else it }
            return true
        }
    }

    private class PrefsStore(initial: Preferences) : DataStore<Preferences> {
        private val state = MutableStateFlow(initial)
        override val data: Flow<Preferences> = state
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
            transform(state.value).also { state.value = it }
    }
}
