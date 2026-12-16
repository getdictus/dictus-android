package dev.pivisolutions.dictus.voicenotes

import androidx.datastore.preferences.core.mutablePreferencesOf
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import dev.pivisolutions.dictus.core.voicenotes.KeyboardVoiceNoteStore
import dev.pivisolutions.dictus.core.voicenotes.SharedAudioDecoding
import dev.pivisolutions.dictus.core.voicenotes.SharedAudioFormat
import dev.pivisolutions.dictus.core.voicenotes.VoiceNote
import dev.pivisolutions.dictus.core.voicenotes.VoiceNoteQueueStore
import dev.pivisolutions.dictus.debug.TranscriptionDebugStore
import dev.pivisolutions.dictus.history.HistoryClearViewModel
import dev.pivisolutions.dictus.history.HistoryFailure
import dev.pivisolutions.dictus.history.HistoryViewModel
import dev.pivisolutions.dictus.history.TranscriptionHistoryEntry
import dev.pivisolutions.dictus.history.TranscriptionHistoryRepository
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * #544: a voice note deleted from History stays deleted, even when the queue write that should
 * have dropped it failed after History saved it. The real queue on disk, the real recorder, the
 * real History screens; a new queue store and processor stand for the process restart.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class VoiceNoteDeletionTest {

    @get:Rule val queueFolder = TemporaryFolder()
    @get:Rule val otherFolder = TemporaryFolder()

    private val dispatcher = StandardTestDispatcher()
    private val repository = InMemoryHistory()
    private val recorder = VoiceNoteHistoryRecorder(
        repository,
        preferences = { mutablePreferencesOf(PreferenceKeys.PRO_PAID to true, PreferenceKeys.PRO_HISTORY_ENABLED to true) },
        debugBuild = true,
    )
    private val keyboard by lazy { KeyboardVoiceNoteStore(otherFolder.newFolder("keyboard")) }
    private val debugStore by lazy { TranscriptionDebugStore(File(otherFolder.root, TranscriptionDebugStore.FILE_NAME)) }

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private val engine = object : VoiceNoteEngine {
        override suspend fun awaitNoDictation() = Unit
        override suspend fun transcribeChunk(samples: FloatArray) = VoiceNoteChunk("bonjour", VoiceNoteReading("tiny", "fr"))
    }

    private fun TestScope.processor(store: VoiceNoteQueueStore, save: suspend (VoiceNote, String, Long, VoiceNoteReading) -> TranscriptionHistoryEntry? = recorder::save) =
        VoiceNoteProcessor(
            store, engine, mayTranscribe = { true },
            decode = { FloatArray(SharedAudioDecoding.SAMPLE_RATE) { if (it % 2 == 0) 0.3f else -0.3f } },
            saveToHistory = save, keyboard = keyboard,
            progress = object : VoiceNoteProgress { override fun show() = Unit; override fun hide() = Unit },
            scope = this,
        )

    /**
     * One shared note, transcribed and saved in History, whose queue write then fails (storage
     * full). The queue on disk still holds it, left transcribing. Storage is free again afterwards.
     */
    private suspend fun TestScope.noteSavedWhoseQueueWriteFailed(): Pair<VoiceNoteQueueStore, VoiceNote> {
        val store = VoiceNoteQueueStore(queueFolder.root)
        val incoming = store.incomingFile().apply { writeText("ogg") }
        val note = store.admit(listOf(incoming to VoiceNote(receivedAt = 1, audioFileName = null, format = SharedAudioFormat.OGG))).single()
        try {
            processor(store, save = { n, text, millis, readWith ->
                recorder.save(n, text, millis, readWith).also { queueFolder.root.setWritable(false) }
            }).kick().join()
        } finally {
            queueFolder.root.setWritable(true)
        }
        assertEquals("History took the note", listOf(note.id.toString()), repository.rows.value.map { it.voiceNoteId })
        assertTrue("the failed write left the note queued", File(queueFolder.root, "queue.json").readText().contains(note.id.toString()))
        return store to note
    }

    /** The next process: the queue read from disk, a new processor run. */
    private suspend fun TestScope.restartAndRun(): VoiceNoteQueueStore {
        val restarted = VoiceNoteQueueStore(queueFolder.root)
        processor(restarted).kick().join()
        return restarted
    }

    private fun TestScope.assertGoneForGood(note: VoiceNote) {
        val restarted = VoiceNoteQueueStore(queueFolder.root)
        assertEquals("the deleted note came back in History", emptyList<String?>(), repository.rows.value.map { it.voiceNoteId })
        assertNull(restarted.queue.value.note(note.id))
        assertTrue("the keyboard offers the deleted note", keyboard.pending().none { it.id == note.id.toString() })
    }

    @Test
    fun `a voice note deleted from History after a failed queue write does not come back after a restart`() = runTest(dispatcher) {
        val (store, note) = noteSavedWhoseQueueWriteFailed()

        val history = HistoryViewModel(repository, debugStore, dispatcher, forgetVoiceNotes = store::forget)
        advanceUntilIdle()
        history.requestDelete(repository.rows.value.single().id)
        history.confirmDelete()
        advanceUntilIdle()
        assertEquals(emptyList<TranscriptionHistoryEntry>(), repository.rows.value)

        restartAndRun()
        assertGoneForGood(note)
    }

    @Test
    fun `a voice note removed by Clear history after a failed queue write does not come back after a restart`() = runTest(dispatcher) {
        val (store, note) = noteSavedWhoseQueueWriteFailed()

        val history = HistoryViewModel(repository, debugStore, dispatcher, forgetVoiceNotes = store::forget)
        advanceUntilIdle()
        history.requestClear()
        history.confirmClear()
        advanceUntilIdle()

        restartAndRun()
        assertGoneForGood(note)
    }

    @Test
    fun `a voice note removed by the Settings clear row after a failed queue write does not come back after a restart`() = runTest(dispatcher) {
        val (store, note) = noteSavedWhoseQueueWriteFailed()

        HistoryClearViewModel(repository, debugStore, dispatcher, forgetVoiceNotes = store::forget).clear()
        advanceUntilIdle()

        restartAndRun()
        assertGoneForGood(note)
    }

    /** Storage still full: deleting the row alone would let the note come back, so nothing goes. */
    @Test
    fun `when the queue still cannot be written the row stays and the deletion reports a failure`() = runTest(dispatcher) {
        val (store, note) = noteSavedWhoseQueueWriteFailed()

        val history = HistoryViewModel(repository, debugStore, dispatcher, forgetVoiceNotes = store::forget)
        advanceUntilIdle()
        queueFolder.root.setWritable(false)
        try {
            history.requestDelete(repository.rows.value.single().id)
            history.confirmDelete()
            advanceUntilIdle()
        } finally {
            queueFolder.root.setWritable(true)
        }
        assertEquals(HistoryFailure.DELETE, history.uiState.value.failure)
        assertEquals(listOf(note.id.toString()), repository.rows.value.map { it.voiceNoteId })
    }

    @Test
    fun `a note whose row is deleted while it is transcribed again is not saved`() = runTest(dispatcher) {
        val (store, note) = noteSavedWhoseQueueWriteFailed()
        // The row goes in the middle of the next run, between the last chunk and the save.
        var deletedMidRun = false
        val midRunEngine = object : VoiceNoteEngine {
            override suspend fun awaitNoDictation() = Unit
            override suspend fun transcribeChunk(samples: FloatArray): VoiceNoteChunk {
                if (!deletedMidRun) {
                    deletedMidRun = true
                    assertTrue(store.forget(listOf(note.id.toString())))
                    repository.rows.value = emptyList()
                }
                return VoiceNoteChunk("bonjour", VoiceNoteReading("tiny", "fr"))
            }
        }
        VoiceNoteProcessor(
            store, midRunEngine, mayTranscribe = { true },
            decode = { FloatArray(SharedAudioDecoding.SAMPLE_RATE) { if (it % 2 == 0) 0.3f else -0.3f } },
            saveToHistory = recorder::save, keyboard = keyboard,
            progress = object : VoiceNoteProgress { override fun show() = Unit; override fun hide() = Unit },
            scope = this,
        ).kick().join()

        assertTrue(deletedMidRun)
        assertGoneForGood(note)
    }

    @Test
    fun `saving the same voice note to History twice keeps a single row`() = runTest(dispatcher) {
        val note = VoiceNote(receivedAt = 1, audioFileName = null, format = SharedAudioFormat.OGG)
        val reading = VoiceNoteReading("tiny", "fr")
        val first = recorder.save(note, "premier passage", 1_000, reading)
        val second = recorder.save(note, "second passage", 1_000, reading)

        assertEquals(1, repository.rows.value.size)
        assertEquals(first, second)
        assertEquals("premier passage", repository.rows.value.single().text)
    }

    /** History with Room's contract for what these tests touch: ids from 1, newest last. */
    private class InMemoryHistory : TranscriptionHistoryRepository {
        val rows = MutableStateFlow<List<TranscriptionHistoryEntry>>(emptyList())
        private var nextId = 1L
        override suspend fun insert(entry: TranscriptionHistoryEntry): Long =
            nextId++.also { id -> rows.value = rows.value + entry.copy(id = id) }
        override fun observeAll(): Flow<List<TranscriptionHistoryEntry>> = rows
        override suspend fun deleteById(id: Long): Boolean {
            val before = rows.value
            rows.value = before.filter { it.id != id }
            return rows.value.size != before.size
        }
        override suspend fun clear() { rows.value = emptyList() }
        override suspend fun markOpened(id: Long, atMillis: Long): Boolean = false
    }
}
