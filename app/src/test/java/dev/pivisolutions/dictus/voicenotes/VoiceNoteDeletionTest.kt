package dev.pivisolutions.dictus.voicenotes

import androidx.datastore.preferences.core.mutablePreferencesOf
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import dev.pivisolutions.dictus.core.voicenotes.KeyboardVoiceNoteStore
import dev.pivisolutions.dictus.core.voicenotes.SharedAudioDecoding
import dev.pivisolutions.dictus.core.voicenotes.SharedAudioFormat
import dev.pivisolutions.dictus.core.voicenotes.VoiceNote
import dev.pivisolutions.dictus.core.voicenotes.VoiceNoteQueueStore
import dev.pivisolutions.dictus.debug.LanguageResolution
import dev.pivisolutions.dictus.debug.Timings
import dev.pivisolutions.dictus.debug.TranscriptionDebugEntry
import dev.pivisolutions.dictus.debug.TranscriptionDebugMetrics
import dev.pivisolutions.dictus.debug.TranscriptionDebugStore
import dev.pivisolutions.dictus.history.HistoryClearViewModel
import dev.pivisolutions.dictus.history.HistoryFailure
import dev.pivisolutions.dictus.history.HistoryViewModel
import dev.pivisolutions.dictus.history.TranscriptionHistoryEntry
import dev.pivisolutions.dictus.history.TranscriptionHistoryRepository
import dev.pivisolutions.dictus.history.VoiceNoteHistoryLock
import kotlinx.coroutines.CompletableDeferred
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
    private val debugStore by lazy { TranscriptionDebugStore(File(otherFolder.root, TranscriptionDebugStore.FILE_NAME), otherFolder.root) }

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private val engine = object : VoiceNoteEngine {
        override suspend fun awaitNoDictation() = Unit
        override suspend fun transcribeChunk(samples: FloatArray) = VoiceNoteChunk("bonjour", VoiceNoteReading("tiny", "fr"))
    }

    /** The app's one lock between History deletions and the processor's save ([VoiceNoteHistoryLock]). */
    private val lock = VoiceNoteHistoryLock().mutex

    private fun TestScope.processor(store: VoiceNoteQueueStore, save: suspend (VoiceNote, String, Long, VoiceNoteReading) -> TranscriptionHistoryEntry? = recorder::save) =
        VoiceNoteProcessor(
            store, engine, mayTranscribe = { true },
            decode = { FloatArray(SharedAudioDecoding.SAMPLE_RATE) { if (it % 2 == 0) 0.3f else -0.3f } },
            saveToHistory = save, keyboard = keyboard,
            progress = object : VoiceNoteProgress { override fun show() = Unit; override fun hide() = Unit },
            scope = this,
            historyLock = lock,
        )

    private fun history(store: VoiceNoteQueueStore) =
        HistoryViewModel(repository, debugStore, dispatcher, withdrawFromKeyboard = { keyboard.withdraw(it) }, forgetVoiceNotes = store::forget, lock = lock)

    private fun settingsClear(store: VoiceNoteQueueStore) =
        HistoryClearViewModel(repository, debugStore, dispatcher, forgetVoiceNotes = store::forget, lock = lock)

    private fun admitOne(store: VoiceNoteQueueStore): VoiceNote {
        val incoming = store.incomingFile().apply { writeText("ogg") }
        return store.admit(listOf(incoming to VoiceNote(receivedAt = 2, audioFileName = null, format = SharedAudioFormat.OGG))).single()
    }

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

        val history = history(store)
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

        val history = history(store)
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

        settingsClear(store).clear()
        advanceUntilIdle()

        restartAndRun()
        assertGoneForGood(note)
    }

    /** Storage still full: deleting the row alone would let the note come back, so nothing goes. */
    @Test
    fun `when the queue still cannot be written the row stays and the deletion reports a failure`() = runTest(dispatcher) {
        val (store, note) = noteSavedWhoseQueueWriteFailed()

        val history = history(store)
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

    /**
     * Review of #562, blocking 1: the deletion lands after the processor's "still queued?" check,
     * while the recorder is reading History. Without the shared lock the recorder finds no row,
     * saves a new one, and the keyboard gets the note.
     */
    @Test
    fun `a row deleted while the processor is saving it again does not come back`() = runTest(dispatcher) {
        val (store, note) = noteSavedWhoseQueueWriteFailed()
        val history = history(store)
        advanceUntilIdle()

        val inSave = CompletableDeferred<Unit>()
        val resumeSave = CompletableDeferred<Unit>()
        val run = processor(store, save = { n, text, millis, readWith ->
            inSave.complete(Unit)
            resumeSave.await()
            recorder.save(n, text, millis, readWith)
        }).kick()
        advanceUntilIdle()
        assertTrue("the processor is past its check, inside the save", inSave.isCompleted)

        history.requestDelete(repository.rows.value.single().id)
        history.confirmDelete()
        advanceUntilIdle()
        resumeSave.complete(Unit)
        run.join()
        advanceUntilIdle()

        assertEquals(null, history.uiState.value.failure)
        assertGoneForGood(note)
        restartAndRun()
        assertGoneForGood(note)
    }

    /**
     * Review of #562, blocking 2: a voice note saved while a clear is in progress, between the
     * clear's read of the rows and its delete, and whose queue write then fails. Without the lock
     * the clear deletes that row without taking the note out of the queue, and the next run brings
     * it back. Both clear actions: History's « Tout supprimer » and Settings' row.
     */
    @Test
    fun `a voice note saved while History is being cleared is never deleted then brought back`() = runTest(dispatcher) {
        clearRacingASave { store -> history(store).also { advanceUntilIdle(); it.requestClear(); it.confirmClear() } }
    }

    @Test
    fun `a voice note saved while Settings clears History is never deleted then brought back`() = runTest(dispatcher) {
        clearRacingASave { store -> settingsClear(store).clear() }
    }

    private suspend fun TestScope.clearRacingASave(startClear: (VoiceNoteQueueStore) -> Unit) {
        // A dictation, so the clear is offered; then a shared note waiting in the queue.
        repository.insert(
            TranscriptionHistoryEntry(text = "dictée", requestedLanguage = "fr", durationMillis = 1_000, modelKey = "tiny", provider = "WHISPER", createdAtEpochMillis = 1),
        )
        val store = VoiceNoteQueueStore(queueFolder.root)
        val note = admitOne(store)

        repository.clearGate = CompletableDeferred()
        startClear(store)
        advanceUntilIdle()
        assertTrue("the clear is in progress", repository.clearStarted)

        // The note is transcribed and saved meanwhile, then its queue write fails (storage full).
        val run = processor(store, save = { n, text, millis, readWith ->
            recorder.save(n, text, millis, readWith).also { queueFolder.root.setWritable(false) }
        }).kick()
        try {
            advanceUntilIdle()
            repository.clearGate!!.complete(Unit)
            run.join()
            advanceUntilIdle()
        } finally {
            queueFolder.root.setWritable(true)
        }

        restartAndRun()
        val rows = repository.rows.value.mapNotNull { it.voiceNoteId }
        assertTrue(
            "a note the clear deleted came back: cleared=${repository.clearedVoiceNoteIds} rows=$rows",
            repository.clearedVoiceNoteIds.none { it in rows },
        )
        assertTrue("at most one row per note", rows.count { it == note.id.toString() } <= 1)
    }

    /** Review of #562, minor: Settings tells the user, and keeps History and the debug log. */
    @Test
    fun `when Settings cannot clear because the queue cannot be written it keeps everything and reports the error`() = runTest(dispatcher) {
        val (store, note) = noteSavedWhoseQueueWriteFailed()
        debugStore.append(debugEntry())
        val settings = settingsClear(store)
        advanceUntilIdle()

        queueFolder.root.setWritable(false)
        try {
            settings.clear()
            advanceUntilIdle()
        } finally {
            queueFolder.root.setWritable(true)
        }

        assertEquals(HistoryFailure.DELETE, settings.failure.value)
        assertEquals(listOf(note.id.toString()), repository.rows.value.map { it.voiceNoteId })
        assertTrue("the debug log was emptied", debugStore.hasStoredText())
        settings.consumeFailure()
        assertNull(settings.failure.value)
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

    private fun debugEntry() = TranscriptionDebugEntry(
        id = "d1",
        timestampMs = System.currentTimeMillis() / 1_000 * 1_000,
        raw = "dictée",
        writer = "<KBD>",
        metrics = TranscriptionDebugMetrics(
            detectedLanguage = null,
            languageResolution = LanguageResolution("followKeyboard", "fr", "fr", sttLanguageIsEffective = true),
            rawCharCount = 6,
            polishedCharCount = 6,
            latencyMs = 120,
            sttEngine = "WK",
            sttModelID = "tiny",
            timings = Timings(preprocessMs = 20, engineMs = 90, postprocessMs = 10),
        ),
    )

    /** History with Room's contract for what these tests touch: ids from 1, newest last. */
    private class InMemoryHistory : TranscriptionHistoryRepository {
        val rows = MutableStateFlow<List<TranscriptionHistoryEntry>>(emptyList())
        /** When set, [clear] waits for it: a clear caught in progress. */
        var clearGate: CompletableDeferred<Unit>? = null
        var clearStarted = false
        val clearedVoiceNoteIds = mutableListOf<String>()
        private var nextId = 1L
        override suspend fun insert(entry: TranscriptionHistoryEntry): Long =
            nextId++.also { id -> rows.value = rows.value + entry.copy(id = id) }
        override fun observeAll(): Flow<List<TranscriptionHistoryEntry>> = rows
        override suspend fun deleteById(id: Long): Boolean {
            val before = rows.value
            rows.value = before.filter { it.id != id }
            return rows.value.size != before.size
        }
        override suspend fun clear() {
            clearStarted = true
            clearGate?.await()
            clearedVoiceNoteIds += rows.value.mapNotNull { it.voiceNoteId }
            rows.value = emptyList()
        }
        override suspend fun markOpened(id: Long, atMillis: Long): Boolean = false
    }
}
